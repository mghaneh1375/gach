package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Controllers.Finance.PayPing.goToPayment;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.Utility.*;

import irysc.gachesefid.Controllers.Badge.BadgeController;
import irysc.gachesefid.Controllers.Point.PointController;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.Access;
import irysc.gachesefid.Models.Action;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Models.OffCodeTypes;
import irysc.gachesefid.Utility.Authorization;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

public class GroupQuizPurchaseController {

    public static List<ObjectId> ids(JSONArray values) {
        Set<ObjectId> unique = new LinkedHashSet<>();
        for (int i = 0; i < values.length(); i++) {
            String id = values.getString(i);
            if (!ObjectId.isValid(id)) throw new IllegalArgumentException("شناسه نامعتبر است");
            unique.add(new ObjectId(id));
        }
        if (unique.isEmpty()) throw new IllegalArgumentException("آزمون و دانش آموز را انتخاب کنید");
        return new ArrayList<>(unique);
    }

    public static List<ObjectId> missing(Set<ObjectId> enrolled, List<ObjectId> selected) {
        List<ObjectId> result = new ArrayList<>();
        selected.forEach(id -> {
            if (!enrolled.contains(id)) result.add(id);
        });
        return result;
    }

    static int discountedTotal(int totalPrice, int packagePercent, int groupPercent, Document off) {
        double payable = (totalPrice * (100.0 - packagePercent)) / 100;
        payable *= (100.0 - groupPercent) / 100;
        if (off != null) payable -= OffCodeTypes.PERCENT.getName().equalsIgnoreCase(off.getString("type"))
                ? (payable * off.getInteger("amount")) / 100.0
                : off.getInteger("amount");
        return (int) Math.max(0, payable);
    }

    private static Document prepare(Document user, JSONObject input) {
        ObjectId buyer = user.getObjectId("_id");
        List<String> access = user.getList("accesses", String.class);
        if (!Authorization.isSchool(access) && !Authorization.isAgent(access))
            throw new IllegalArgumentException("دسترسی غیرمجاز");

        List<ObjectId> students = ids(input.getJSONArray("studentIds"));
        List<ObjectId> schools = new ArrayList<>();
        if (Authorization.isSchool(access)) schools.addAll(schoolRepository.findJustIds(eq("user_id", buyer)));
        if (access.contains(Access.AGENT.getName())) {
            List<ObjectId> schoolUsers = userRepository.findJustIds(eq("agent_id", buyer));
            schools.addAll(schoolRepository.findJustIds(in("user_id", schoolUsers)));
        }

        List<Document> ownedStudents = userRepository.find(
                and(in("_id", students), in("school._id", schools)),
                new Document("first_name", 1).append("last_name", 1)
        );
        if (ownedStudents.size() != students.size()) {
            throw new IllegalArgumentException(
                    "دانش آموز خارج از مدارس شما انتخاب شده است"
            );
        }

        long now = System.currentTimeMillis();
        Document pack = input.has("packageId")
                ? packageRepository.findById(new ObjectId(input.getString("packageId")))
                : null;

        if (
                input.has("packageId") &&
                        (pack == null || (pack.containsKey("expire_at") && pack.getLong("expire_at") < now))
        ) throw new IllegalArgumentException("بسته نامعتبر است");

        List<Document> entries = new ArrayList<>();
        long totalPrice = 0;
        for (ObjectId id : ids(input.getJSONArray("ids"))) {
            if (
                    pack != null && !pack.getList("quizzes", ObjectId.class).contains(id)
            ) throw new IllegalArgumentException("آزمون در بسته موجود نیست");

            ImmutableExamMetadata quiz = iryscQuizRepository.immutableMetadata(id);
            boolean open = quiz == null;
            if (open) quiz = openQuizRepository.immutableMetadata(id);

            if (
                    quiz == null ||
                            !Boolean.TRUE.equals(quiz.getVisibility()) ||
                            (!open &&
                                    (quiz.getStartRegistry() > now ||
                                            (quiz.getEndRegistry() != null && quiz.getEndRegistry() < now)))
            ) throw new IllegalArgumentException("ثبت نام این آزمون فعال نیست");

            if (
                    !open && quiz.getMode() == KindQuiz.TASHRIHI
            ) throw new IllegalArgumentException("ثبت نام گروهی آزمون تشریحی فعال نیست");

            List<ObjectId> pending = missing((open ? openQuizRepository : iryscQuizRepository).enrolledUsers(id), students);
            if (
                    !open && pending.size() > (quiz.getCapacity() == null ? 1000000 : quiz.getCapacity()) - (quiz.getRegistered() == null ? 0 : quiz.getRegistered())
            ) throw new IllegalArgumentException("ظرفیت آزمون کافی نیست");

            totalPrice += (long) quiz.getPrice() * pending.size();
            entries.add(
                    new Document("quiz_id", id)
                            .append("kind", open ? AllKindQuiz.OPEN.getName() : AllKindQuiz.IRYSC.getName())
                            .append("quiz_title", quiz.getTitle())
                            .append(
                                    "student_details",
                                    ownedStudents
                                            .stream()
                                            .filter(student -> pending.contains(student.getObjectId("_id")))
                                            .map(student ->
                                                    new Document("_id", student.getObjectId("_id")).append(
                                                            "name",
                                                            (student.getString("first_name") == null ? "" : student.getString("first_name")) +
                                                                    " " +
                                                                    (student.getString("last_name") == null ? "" : student.getString("last_name"))
                                                    )
                                            )
                                            .collect(Collectors.toList())
                            )
                            .append("student_ids", pending)
                            .append("skipped", students.size() - pending.size())
                            .append("price", quiz.getPrice())
            );
        }

        if (
                entries.stream().allMatch(e -> e.getList("student_ids", ObjectId.class).isEmpty())
        ) throw new IllegalArgumentException("دانش آموزان انتخاب شده قبلا ثبت نام شده اند");

        if (totalPrice > Integer.MAX_VALUE) throw new IllegalArgumentException("مبلغ بیش از حد مجاز است");

        int packagePercent =
                pack != null &&
                        entries
                                .stream()
                                .filter(e -> !e.getList("student_ids", ObjectId.class).isEmpty())
                                .count() >= pack.getInteger("min_select")
                        ? pack.getInteger("off_percent")
                        : 0;

        String section = entries
                .stream()
                .allMatch(entry -> AllKindQuiz.OPEN.getName().equalsIgnoreCase(entry.getString("kind")))
                ? OffCodeSections.OPEN_EXAM.getName()
                : OffCodeSections.GACH_EXAM.getName();
        Document off = input.has("code")
                ? validateOffCode(input.getString("code"), buyer, now, section)
                : findAccountOff(buyer, now, section);

        if (input.has("code") && off == null) throw new IllegalArgumentException("کد تخفیف معتبر نیست");

        int total = discountedTotal(
                (int) totalPrice,
                packagePercent,
                getConfig().getInteger("school_off_percent"),
                off
        );

        Document result = new Document("group_entries", entries)
                .append("section", section)
                .append("student_ids", students)
                .append("totalPrice", (int) totalPrice)
                .append("total", total)
                .append("wallet", Math.min(total, ((Number) user.get("money")).doubleValue()))
                .append("off_amount", totalPrice - total)
                .append("package_percent", packagePercent);

        if (pack != null && packagePercent > 0) result.append("package_id", pack.getObjectId("_id"));
        if (off != null) result.append("off_code", off.getObjectId("_id"));

        return result;
    }

    private static JSONObject buildPurchasePreview(Document plan) {
        JSONArray quizzes = new JSONArray();
        for (Document entry : plan.getList("group_entries", Document.class)) {
            quizzes.put(
                    new JSONObject()
                            .put("id", entry.getObjectId("quiz_id").toString())
                            .put("newCount", entry.getList("student_ids", ObjectId.class).size())
                            .put("skippedCount", entry.getInteger("skipped"))
            );
        }

        return new JSONObject()
                .put("quizzes", quizzes)
                .put("section", plan.getString("section"))
                .put("totalPrice", plan.getInteger("totalPrice"))
                .put("discount", plan.get("off_amount"))
                .put("total", plan.getInteger("total"))
                .put("wallet", plan.getDouble("wallet"))
                .put("payable", Math.max(0, plan.getInteger("total") - plan.getDouble("wallet")));
    }

    public static String previewGroupPurchase(Document user, JSONObject input) {
        try {
            return generateSuccessMsg(buildPurchasePreview(prepare(user, input)));
        } catch (Exception e) {
            return generateErr(e.getMessage());
        }
    }

    static boolean matchesPurchasePreview(JSONObject actual, JSONObject expected) {
        try {
            if (!actual.getString("section").equalsIgnoreCase(expected.getString("section"))) return false;
            for (String key : List.of("totalPrice", "discount", "total", "wallet", "payable")) {
                if (!samePreviewNumber(actual.get(key), expected.get(key))) return false;
            }
            JSONArray actualQuizzes = actual.getJSONArray("quizzes");
            JSONArray expectedQuizzes = expected.getJSONArray("quizzes");
            if (actualQuizzes.length() != expectedQuizzes.length()) return false;
            for (int i = 0; i < actualQuizzes.length(); i++) {
                JSONObject actualQuiz = actualQuizzes.getJSONObject(i);
                JSONObject expectedQuiz = expectedQuizzes.getJSONObject(i);
                if (!actualQuiz.getString("id").equals(expectedQuiz.getString("id"))) return false;
                for (String key : List.of("newCount", "skippedCount")) {
                    if (!samePreviewNumber(actualQuiz.get(key), expectedQuiz.get(key))) return false;
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean samePreviewNumber(Object actual, Object expected) {
        return (
                actual instanceof Number &&
                        expected instanceof Number &&
                        new BigDecimal(actual.toString()).compareTo(new BigDecimal(expected.toString())) == 0
        );
    }

    public static String buy(Document user, JSONObject input) {
        try {
            Document plan = prepare(user, input);
            if (
                    input.has("expectedPreview") &&
                            !matchesPurchasePreview(buildPurchasePreview(plan), input.getJSONObject("expectedPreview"))
            ) {
                return generateErr("اطلاعات ثبت نام تغییر کرده است؛ مبلغ جدید را بررسی کنید");
            }

            int total = plan.getInteger("total");
            double wallet = plan.getDouble("wallet");

            Document tx = new Document(plan)
                    .append("user_id", user.getObjectId("_id"))
                    .append("account_money", wallet)
                    .append("amount", (int) Math.ceil(total - wallet))
                    .append("created_at", System.currentTimeMillis())
                    .append(
                            "products",
                            plan
                                    .getList("group_entries", Document.class)
                                    .stream()
                                    .map(e -> e.getObjectId("quiz_id"))
                                    .collect(Collectors.toList())
                    )
                    .append("status", "init");

            if (total > wallet) {
                long order;
                do {
                    order = new Random().nextLong() & Long.MAX_VALUE;
                } while (transactionRepository.exist(eq("order_id", order)));
                tx.append("order_id", order);
                return goToPayment(tx.getInteger("amount"), tx);
            }

            double remaining = ((Number) user.get("money")).doubleValue();
            if (total > 0) remaining = QuizController.payFromWallet(total, remaining, user.getObjectId("_id"));

            tx.append("status", "success");
            transactionRepository.insertOne(tx);

            complete(tx);
            consumeOff(tx);

            if (tx.containsKey("package_id")) {
                packageRepository.updateOne(
                        tx.getObjectId("package_id"),
                        new Document("$inc", new Document("buyers", 1))
                );
                packageRepository.clearFromCache(tx.getObjectId("package_id"));
            }
            return generateSuccessMsg("action", "success", new PairValue("refId", remaining));
        } catch (Exception e) {
            return generateErr(e.getMessage());
        }
    }

    public static void complete(Document transaction) {
        for (Document entry : transaction.getList("group_entries", Document.class)) {
            SeparatedQuizRepository repo = AllKindQuiz.OPEN.getName().equalsIgnoreCase(entry.getString("kind"))
                    ? openQuizRepository
                    : iryscQuizRepository;

            List<ObjectId> selected = entry.getList("student_ids", ObjectId.class);
            for (ObjectId id : selected) {
                int amount = transaction.getInteger("totalPrice") == 0 ? 0 :
                        (int) (((long) transaction.getInteger("total") * entry.getInteger("price")) / transaction.getInteger("totalPrice"));
                if (repo.register(entry.getObjectId("quiz_id"), id, amount, transaction.getLong("created_at"))) {
                    new Thread(() -> {
                        PointController.addPointForAction(id, Action.BUY_EXAM, entry.getObjectId("quiz_id"), null);
                        BadgeController.checkForUpgrade(id, Action.BUY_EXAM);
                    }).start();
                }
            }
        }
    }
}
