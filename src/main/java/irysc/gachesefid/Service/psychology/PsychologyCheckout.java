package irysc.gachesefid.Service.psychology;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Updates.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.Utility.*;

import com.mongodb.MongoWriteException;
import irysc.gachesefid.Controllers.Badge.BadgeController;
import irysc.gachesefid.Controllers.Finance.PayPing;
import irysc.gachesefid.Controllers.Point.PointController;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.Action;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Models.OffCodeTypes;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONObject;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PsychologyCheckout {

    private final PsychologyService psychologyService;

    private Document calculation(String id, ObjectId userId, JSONObject data) {
        Document setting = psychologyService.setting(id);
        int price = setting.getInteger("price", 0);
        long now = System.currentTimeMillis();

        Document off = null;
        if (price > 0 && data.has("off") && !data.optString("off").isEmpty()) {
            off = validateOffCode(data.getString("off"), userId, now, OffCodeSections.RAVAN_EXAM.getName());
            if (off == null) throw psychologyService.error(HttpStatus.BAD_REQUEST, "کد تخفیف معتبر نیست");
        } else if (price > 0) off = findAccountOff(userId, now, OffCodeSections.RAVAN_EXAM.getName());

        int discount =
            off == null
                ? 0
                : Math.min(
                      price,
                      OffCodeTypes.PERCENT.getName().equalsIgnoreCase(off.getString("type"))
                          ? (int) (((long) price * off.getInteger("amount")) / 100)
                          : off.getInteger("amount")
                  );

        int due = Math.max(0, price - discount);
        Document user = userRepository.findById(userId);
        if (user == null) throw psychologyService.error(HttpStatus.NOT_FOUND, "کاربر پیدا نشد");

        int wallet = data.optBoolean("useWallet", true)
            ? Math.min(due, Math.max(0, ((Number) user.getOrDefault("money", 0)).intValue()))
            : 0;

        return new Document("price", price)
            .append("discount", discount)
            .append("due", due)
            .append("wallet", wallet)
            .append("off", off);
    }

    public synchronized String buy(String code, ObjectId userId, JSONObject data) {
        Document existing = psychologyAttemptRepository.find(and(eq("exam_code", code), eq("user_id", userId))).first();

        if (
            existing != null &&
            existing.getString("status").equalsIgnoreCase("pending") &&
            existing.containsKey("refId")
        ) {
            return generateSuccessMsg("refId", existing.getString("refId"), new PairValue("action", "pay"));
        }

        if (existing != null && !existing.getString("status").equalsIgnoreCase("failed")) {
            if (
                !existing.containsKey("completion_effects_at") &&
                existing.getObjectId("transaction_id") != null &&
                ("active".equals(existing.getString("status")) || "complete".equals(existing.getString("status")))
            ) {
                Document transaction = transactionRepository.findById(existing.getObjectId("transaction_id"));
                if (transaction != null) complete(transaction);
            }
            return generateSuccessMsg(
                "complete".equalsIgnoreCase(existing.getString("status"))
                    ? psychologyService.resultView(existing)
                    : psychologyService.attemptView(existing)
            );
        }

        Document exam = psychologyService.findExamByCode(code),
            setting = psychologyService.setting(code);

        if (!setting.getBoolean("visibility", true)) {
            throw psychologyService.error(HttpStatus.CONFLICT, "شرکت در این آزمون فعلا امکان‌پذیر نیست");
        }

        Integer age = psychologyService.assessmentAge(new JSONObject(exam.toJson()), data);
        Document calculation = calculation(code, userId, data);

        int price = calculation.getInteger("price"),
            discount = calculation.getInteger("discount"),
            due = calculation.getInteger("due"),
            wallet = calculation.getInteger("wallet");

        Document off = calculation.get("off", Document.class);
        long now = System.currentTimeMillis(),
            order = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);

        Document attempt = new Document("_id", existing == null ? new ObjectId() : existing.getObjectId("_id"))
            .append("exam_code", code)
            .append("user_id", userId)
            .append("answers", new Document())
            .append("snapshot", Document.parse(exam.toJson()))
            .append("created_at", now)
            .append("order_id", order);

        attempt.put("status", "pending");
        attempt.put("updated_at", now);
        attempt.put("price", price);
        attempt.put("discount", discount);
        attempt.put("paid", due);
        attempt.put("wallet", wallet);
        if (age != null) attempt.put("age", age);

        if (existing == null) {
            try {
                psychologyAttemptRepository.insertOne(attempt);
            } catch (MongoWriteException e) {
                if (e.getError().getCode() != 11000) throw e;
                throw psychologyService.error(HttpStatus.CONFLICT, "خرید در حال پردازش است؛ صفحه را تازه کنید");
            }
        } else if (
            psychologyAttemptRepository
                .replaceOne(and(eq("_id", existing.getObjectId("_id")), eq("status", "failed")), attempt)
                .getModifiedCount() == 0
        ) {
            throw psychologyService.error(HttpStatus.CONFLICT, "خرید در حال پردازش است");
        }

        if (wallet > 0) {
            Document changed = userRepository.findOneAndUpdate(
                and(eq("_id", userId), gte("money", wallet)),
                inc("money", -wallet)
            );
            if (changed == null) {
                psychologyAttemptRepository.updateOne(
                    and(eq("_id", attempt.getObjectId("_id")), eq("order_id", order), eq("status", "pending")),
                    set("status", "failed")
                );
                throw psychologyService.error(HttpStatus.CONFLICT, "موجودی کیف پول تغییر کرده است");
            }
            userRepository.checkCache(userId);
        }

        Document tx = new Document("user_id", userId)
            .append("amount", due - wallet)
            .append("account_money", wallet)
            .append("created_at", now)
            .append("status", due == wallet ? "success" : "init")
            .append("section", OffCodeSections.RAVAN_EXAM.getName())
            .append("products", code)
            .append("exam_code", code)
            .append("psychology_attempt", attempt.getObjectId("_id"))
            .append("order_id", order);

        if (off != null) tx.append("off_code", off.getObjectId("_id")).append("off_amount", discount);
        if (due == wallet) {
            try {
                transactionRepository.insertOne(tx);
            } catch (RuntimeException e) {
                refund(attempt.getObjectId("_id"), order);
                throw e;
            }
            complete(tx);
            return generateSuccessMsg(
                psychologyService.attemptView(psychologyService.owned(attempt.getObjectId("_id"), userId))
            );
        }

        String response;
        try {
            response = PayPing.goToPayment(due - wallet, tx);
        } catch (RuntimeException e) {
            refund(attempt.getObjectId("_id"), order);
            throw e;
        }
        JSONObject parsed = new JSONObject(response);
        if (!parsed.optString("status").equals("ok")) {
            refund(attempt.getObjectId("_id"), order);
            return response;
        }

        psychologyAttemptRepository.updateOne(
            and(eq("_id", attempt.getObjectId("_id")), eq("order_id", order), eq("status", "pending")),
            new Document(
                "$set",
                new Document("refId", parsed.optString("refId")).append("transaction_id", tx.get("_id"))
            )
        );
        return response;
    }

    public static void complete(Document tx) {
        if (!"success".equalsIgnoreCase(tx.getString("status"))) return;
        ObjectId key = tx.getObjectId("psychology_attempt");
        Document attempt = psychologyAttemptRepository.activate(key, tx.get("order_id"), tx.getObjectId("_id"));
        if (attempt == null) {
            attempt = psychologyAttemptRepository
                .find(
                    and(
                        eq("_id", key),
                        eq("order_id", tx.get("order_id")),
                        eq("transaction_id", tx.getObjectId("_id")),
                        eq("payment_status", "success"),
                        in("status", "active", "complete"),
                        exists("completion_effects_at", false)
                    )
                )
                .first();
        }
        if (attempt == null) return;
        consumeOff(tx);
        ObjectId userId = attempt.getObjectId("user_id");
        PointController.addPointForAction(userId, Action.BUY_EXAM, attempt.getString("exam_code"), null);
        BadgeController.checkForUpgrade(userId, Action.BUY_EXAM);
        psychologyAttemptRepository.updateOne(
            and(eq("_id", key), eq("order_id", tx.get("order_id")), eq("transaction_id", tx.getObjectId("_id"))),
            set("completion_effects_at", System.currentTimeMillis())
        );
    }

    public static void refund(ObjectId id, Long order) {
        Document d = psychologyAttemptRepository.findOneAndUpdate(
            and(eq("_id", id), eq("order_id", order), eq("status", "pending")),
            set("status", "failed")
        );
        if (d != null && d.getInteger("wallet", 0) > 0) {
            userRepository.updateOne(eq("_id", d.getObjectId("user_id")), inc("money", d.getInteger("wallet")));
            userRepository.checkCache(d.getObjectId("user_id"));
        }
    }
}
