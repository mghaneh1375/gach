package irysc.gachesefid.Controllers.Finance;

import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import static com.mongodb.client.model.Aggregates.match;
import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_VALID_ID;
import static irysc.gachesefid.Utility.Utility.*;

import com.mongodb.client.AggregateIterable;
import irysc.gachesefid.Controllers.Config.GiftController;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Utility.Utility;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

public class TransactionController {

    public static String get(
            ObjectId userId,
            Long start,
            Long end,
            Boolean useOffCode,
            String section,
            Integer pageIndex
    ) {
        ArrayList<Bson> filters = new ArrayList<>();
        filters.add(eq("status", "success"));

        if (userId != null) filters.add(eq("user_id", userId));

        if (section != null) filters.add(eq("section", section));

        if (useOffCode != null) filters.add(exists("off_code", useOffCode));

        if (start != null) filters.add(gte("created_at", start));

        if (end != null) filters.add(lte("created_at", end));

        AggregateIterable<Document> docs = transactionRepository.all(
                match(and(filters)), pageIndex
        );

        JSONArray data = new JSONArray();
        double sum = 0;
        double accountMoneySum = 0;
        HashMap<ObjectId, String> advisors = new HashMap<>();

        for (Document doc : docs) {
            if (!doc.containsKey("user") || doc.get("user") == null) continue;

            Document user = doc.get("user", Document.class);
            double accountMoney = Math.max(0, ((Number) doc.getOrDefault("account_money", 0)).doubleValue());

            JSONObject jsonObject = new JSONObject()
                    .put("createdAt", Utility.getSolarDate(doc.getLong("created_at")))
                    .put("createdAtTs", doc.getLong("created_at"))
                    .put("refId", doc.get("ref_id"))
                    .put(
                            "refTitle",
                            doc.getList("openQuizRef", Document.class).size() > 0
                                    ? doc.get("openQuizRef")
                                    : doc.getList("iryscQuizRef", Document.class).size() > 0
                                    ? doc.get("iryscQuizRef")
                                    : doc.getList("contentRef", Document.class).size() > 0
                                    ? doc.get("contentRef")
                                    : null
                    )
                    .put("useOff", doc.containsKey("off_code"))
                    .put("section", GiftController.translateUseFor(doc.getString("section")))
                    .put("amount", doc.get("amount"))
                    .put("accountMoney", formatPrice((int) accountMoney))
                    .put("user", user.getString("first_name") + " " + user.getString("last_name"))
                    .put("userNID", user.getString("NID"))
                    .put("userPhone", user.getString("phone"));

            sum += jsonObject.getNumber("amount").doubleValue();
            accountMoneySum += accountMoney;

            if (
                    doc.containsKey("advisorReqRef") &&
                            doc.get("advisorReqRef") != null &&
                            doc.getList("advisorReqRef", Document.class).size() > 0
            ) {
                ObjectId advisorId = doc.getList("advisorReqRef", Document.class).get(0).getObjectId("advisor_id");

                if (!advisors.containsKey(advisorId)) {
                    Document advisor = userRepository.findById(advisorId);
                    if (advisor != null) advisors.put(
                            advisorId,
                            advisor.getString("first_name") + " " + advisor.getString("last_name")
                    );
                }
                jsonObject.put("refTitle", new Document("title", advisors.get(advisorId)));
            }

            data.put(jsonObject);
        }

        return generateSuccessMsg(
                "data",
                data,
                new PairValue("sum", formatPrice((int) sum)),
                new PairValue("accountMoneySum", formatPrice((int) accountMoneySum))
        );
    }

    public static void fetchSchoolQuizInvoice(StringBuilder section, Document transaction) {
        Object products = transaction.get("products");

        Document quiz = schoolQuizRepository.findById((ObjectId) products);
        if (quiz != null) {
            section.append(" - ").append(quiz.getString("title")).append(" ( تعداد دانش آموزان: ");
            section.append(quiz.getList("students", Document.class).size()).append(" - تعداد سوالات: ");
            section.append(
                    quiz.getBoolean("pdf_quiz", false)
                            ? quiz.getInteger("q_no")
                            : quiz.get("questions", Document.class).getList("_ids", ObjectId.class).size()
            );

            if ((boolean) quiz.getOrDefault("database", true)) {
                section.append(
                        " - استفاده شده از مجموعه سوالات آیریسک "
                );
            } else section.append(" - استفاده شده از مجموعه سوالات مدرسه ");

            section.append(" )");
        }
    }

    public static void fetchSchoolHWInvoice(StringBuilder section, Document transaction) {
        Object products = transaction.get("products");

        Document quiz = hwRepository.findById((ObjectId) products);
        if (quiz != null) {
            section.append(" - ").append(quiz.getString("title")).append(" ( تعداد دانش آموزان: ");
            section.append(quiz.getList("students", Document.class).size());
            section.append(" )");
        }
    }

    private static void fetchAbstractQuizName(ObjectId quizId, StringBuilder section) {
        ImmutableExamMetadata exam = iryscQuizRepository.immutableMetadata(quizId);
        if (exam == null) exam = openQuizRepository.immutableMetadata(quizId);
        if (exam != null) {
            section.append(" - ").append(exam.getTitle());
            return;
        }
        Document quiz = schoolQuizRepository.findById(quizId);
        if (quiz == null) quiz = onlineStandQuizRepository.findById(quizId);
        if (quiz == null) quiz = escapeQuizRepository.findById(quizId);
        if (quiz != null) section.append(" - ").append(quiz.getString("title"));
    }

    public static void fetchQuizInvoice(StringBuilder section, Document transaction) {
        boolean checkAllItems = true;

        if (transaction.containsKey("package_id")) {
            Document wantedPackage = packageRepository.findById(transaction.getObjectId("package_id"));
            if (wantedPackage != null) {
                section.append(" - ").append("بسته آزمونی ").append(wantedPackage.getString("title"));
                checkAllItems = false;
            }
        }

        if (checkAllItems) {
            Object products = transaction.get("products");
            if (products instanceof ObjectId) {
                fetchAbstractQuizName((ObjectId) products, section);
            } else if (products instanceof List) {
                for (ObjectId quizId : (List<ObjectId>) products) {
                    fetchAbstractQuizName(quizId, section);
                }
            }
        }
    }

    public static JSONArray getGroupRegistrations(Document transaction) {
        List<Document> entries = transaction.getList("group_entries", Document.class);
        if (entries == null && transaction.containsKey("student_ids") && transaction.get("products") instanceof List) {
            entries = new ArrayList<>();
            for (ObjectId quizId : transaction.getList("products", ObjectId.class))
                entries.add(new Document("quiz_id", quizId).append("student_ids", transaction.get("student_ids")));
        }
        JSONArray result = new JSONArray();
        if (entries == null) return result;
        Set<ObjectId> studentIds = new LinkedHashSet<>();
        for (Document entry : entries) studentIds.addAll(entry.getList("student_ids", ObjectId.class));
        Map<ObjectId, String> names = new HashMap<>();
        if (!studentIds.isEmpty()) {
            for (Document student : userRepository.find(
                    in("_id", studentIds),
                    new Document("first_name", 1).append("last_name", 1)
            )) {
                String firstName = student.getString("first_name");
                String lastName = student.getString("last_name");
                names.put(
                        student.getObjectId("_id"),
                        ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim()
                );
            }
        }
        for (Document entry : entries) {
            List<ObjectId> registered = entry.getList("student_ids", ObjectId.class);
            if (registered.isEmpty()) continue;
            ObjectId quizId = entry.getObjectId("quiz_id");
            String title = entry.getString("quiz_title");
            if (title == null || title.trim().isEmpty()) {
                ImmutableExamMetadata quiz = AllKindQuiz.OPEN.getName().equalsIgnoreCase(entry.getString("kind"))
                        ? openQuizRepository.immutableMetadata(quizId)
                        : iryscQuizRepository.immutableMetadata(quizId);
                if (quiz == null) quiz = openQuizRepository.immutableMetadata(quizId);
                title = quiz == null ? "آزمون حذف شده" : quiz.getTitle();
            }
            Map<ObjectId, String> snapshots = new HashMap<>();
            for (Document student : entry.getList("student_details", Document.class, new ArrayList<>()))
                snapshots.put(student.getObjectId("_id"), student.getString("name"));
            JSONArray students = new JSONArray();
            for (ObjectId studentId : registered) {
                String name = snapshots.get(studentId);
                if (name == null || name.trim().isEmpty()) name = names.get(studentId);
                if (name == null || name.trim().isEmpty()) name = "دانش آموز حذف شده یا بدون نام";
                students.put(new JSONObject().put("id", studentId.toHexString()).put("name", name.trim()));
            }
            if (title == null || title.trim().isEmpty()) title = "آزمون بدون عنوان";
            result.put(
                    new JSONObject().put("quizId", quizId.toHexString()).put("quizTitle", title).put("students", students)
            );
        }
        return result;
    }

    static String getTransactionTitle(Document transaction, JSONArray groupRegistrations) {
        if (groupRegistrations.length() > 0) {
            List<String> titles = new ArrayList<>();
            Set<String> students = new LinkedHashSet<>();
            for (int i = 0; i < groupRegistrations.length(); i++) {
                JSONObject registration = groupRegistrations.getJSONObject(i);
                titles.add(registration.getString("quizTitle"));
                JSONArray registered = registration.getJSONArray("students");
                for (int j = 0; j < registered.length(); j++) students.add(registered.getJSONObject(j).getString("id"));
            }
            return (
                    "ثبت نام گروهی - " +
                            GiftController.translateUseFor(transaction.getString("section")) +
                            " - " +
                            String.join("، ", titles) +
                            " (" +
                            students.size() +
                            " دانش آموز)"
            );
        }

        StringBuilder section = new StringBuilder(GiftController.translateUseFor(transaction.getString("section")));

        if (
                OffCodeSections.GACH_EXAM.getName().equalsIgnoreCase(transaction.getString("section")) ||
                        OffCodeSections.OPEN_EXAM.getName().equalsIgnoreCase(transaction.getString("section"))
        ) fetchQuizInvoice(section, transaction);
        else if (
                transaction.getString("section").equalsIgnoreCase(OffCodeSections.SCHOOL_QUIZ.getName()) ||
                        transaction.getString("section").equalsIgnoreCase(OffCodeSections.COUNSELING_QUIZ.getName())
        ) fetchSchoolQuizInvoice(section, transaction);
        else if (
                transaction.getString("section").equalsIgnoreCase(OffCodeSections.SCHOOL_HW.getName())
        ) fetchSchoolHWInvoice(section, transaction);
        else if (transaction.getString("section").equalsIgnoreCase(OffCodeSections.BANK_EXAM.getName())) {
            Document quiz = customQuizRepository.findById(transaction.getObjectId("products"));

            if (quiz != null) section
                    .append(" - ")
                    .append("خرید ")
                    .append(quiz.getList("questions", ObjectId.class).size())
                    .append(" سوال ");
        } else if (transaction.getString("section").equalsIgnoreCase(OffCodeSections.CONTENT.getName())) {
            Document content = contentRepository.findById(transaction.getObjectId("products"));

            if (content != null) section.append(" - ").append(content.getString("title"));
        }

        if (transaction.getString("section").equalsIgnoreCase(OffCodeSections.RAVAN_EXAM.getName())) {
            Document exam = psychologyExamRepository.findByCode(transaction.getString("exam_code"));
            if (exam != null) section.append(" - ").append(exam.getString("title"));
        }
        return section.toString();
    }

    public static String fetchInvoice(ObjectId userId, ObjectId refId) {
        Document transaction = transactionRepository.findOne(
                and(eq("_id", refId), eq("user_id", userId), eq("status", "success")),
                null
        );

        if (transaction == null) return JSON_NOT_VALID_ID;

        JSONArray registrations = getGroupRegistrations(transaction);
        return generateSuccessMsg(
                new JSONObject()
                        .put("for", getTransactionTitle(transaction, registrations))
                        .put("groupRegistrations", registrations)
                        .put("account", transaction.getOrDefault("account_money", 0))
                        .put("offAmount", transaction.getOrDefault("off_amount", 0))
                        .put("paid", transaction.getInteger("amount"))
                        .put("refId", transaction.getOrDefault("ref_id", ""))
                        .put("createdAt", getSolarDate(transaction.getLong("created_at")))
        );
    }
}
