package irysc.gachesefid.DB;

import irysc.gachesefid.DB.ExamCacheFixture;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import irysc.gachesefid.Controllers.Finance.PayPing;
import irysc.gachesefid.Controllers.Finance.TransactionController;
import irysc.gachesefid.Controllers.Quiz.GroupQuizPurchaseController;
import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Utility.Utility;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.util.FileSystemUtils;

class GroupRegistrationPersistenceTest {

    @Test
    void repeatedAndConcurrentRegistrationsOnlyIncrementOnceInBothRepositories() throws Exception {
        Path dir = Files.createTempDirectory("group-registration-mongo-");
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        Process server = new ProcessBuilder(
            "mongod",
            "--dbpath",
            dir.toString(),
            "--port",
            String.valueOf(port),
            "--bind_ip",
            "127.0.0.1",
            "--nounixsocket"
        )
            .redirectErrorStream(true)
            .redirectOutput(dir.resolve("server.log").toFile())
            .start();
        try (
            MongoClient client = MongoClients.create("mongodb://127.0.0.1:" + port + "/?serverSelectionTimeoutMS=10000")
        ) {
            GachesefidApplication.mongoDatabase = client.getDatabase("group_registration_test");
            GachesefidApplication.mongoDatabase.runCommand(new Document("ping", 1));
            ExamMigrationFixture.initialize("mongodb://127.0.0.1:" + port + "/group_registration_test");
            for (Common repo : List.of(new OpenQuizRepository(ExamCacheFixture.cache()), new IRYSCQuizRepository(ExamCacheFixture.cache()))) {
                ObjectId quiz = new ObjectId();
                ObjectId student = new ObjectId();
                repo.insertOne(new Document("_id", quiz).append("registered", 0).append("students", new ArrayList<>()));
                repo.findById(quiz); // Prime the cache before the conditional writes.
                var pool = Executors.newFixedThreadPool(4);
                try {
                    List<Callable<Boolean>> attempts = new ArrayList<>();
                    for (int i = 0; i < 12; i++) attempts.add(() ->
                        repo.registerStudentIfAbsent(quiz, new Document("_id", student).append("answers", new byte[0]))
                    );
                    long inserted = 0;
                    for (var result : pool.invokeAll(attempts)) if (result.get()) inserted++;
                    assertEquals(1, inserted);
                } finally {
                    pool.shutdownNow();
                }
                Document saved = repo.findById(quiz);
                assertEquals(1, saved.getInteger("registered"));
                assertEquals(1, saved.getList("students", Document.class).size());
                assertFalse(repo.registerStudentIfAbsent(quiz, new Document("_id", student)));
            }
            verifyPurchasePreviews();
            verifyFinanceHistoryDetails();
        } finally {
            server.destroy();
            server.waitFor();
            FileSystemUtils.deleteRecursively(dir);
        }
    }

    private void verifyPurchasePreviews() throws Exception {
        userRepository = new UserRepository();
        schoolRepository = new SchoolRepository();
        configRepository = new ConfigRepository();
        offcodeRepository = new OffcodeRepository();
        openQuizRepository = new OpenQuizRepository(ExamCacheFixture.cache());
        iryscQuizRepository = new IRYSCQuizRepository(ExamCacheFixture.cache());
        configRepository.insertOne(new Document("first_row", true).append("school_off_percent", 20));
        ObjectId schoolUser = new ObjectId(),
            school = new ObjectId(),
            agent = new ObjectId();
        ObjectId first = new ObjectId(),
            second = new ObjectId(),
            open = new ObjectId(),
            regular = new ObjectId();
        userRepository.insertOne(new Document("_id", schoolUser).append("agent_id", agent));
        schoolRepository.insertOne(new Document("_id", school).append("user_id", schoolUser));
        for (ObjectId student : List.of(first, second))
            userRepository.insertOne(new Document("_id", student).append("school", new Document("_id", school)));
        openQuizRepository.insertOne(
            new Document("_id", open)
                .append("visibility", true)
                .append("price", 100)
                .append("students", List.of(new Document("_id", first)))
        );
        iryscQuizRepository.insertOne(
            new Document("_id", regular)
                .append("visibility", true)
                .append("price", 200)
                .append("start_registry", 0L)
                .append("students", new ArrayList<>())
        );
        JSONObject input = new JSONObject()
            .put("ids", new JSONArray(List.of(open.toHexString(), regular.toHexString())))
            .put("studentIds", new JSONArray(List.of(first.toHexString(), second.toHexString())));
        Document buyer = new Document("_id", schoolUser).append("accesses", List.of("school")).append("money", 50.0);
        JSONObject purchasePreview = new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input));
        assertEquals("ok", purchasePreview.getString("status"), purchasePreview.toString());
        assertEquals(500, purchasePreview.getJSONObject("data").getInt("totalPrice"));
        assertEquals(400, purchasePreview.getJSONObject("data").getInt("total"));
        assertEquals(350, purchasePreview.getJSONObject("data").getInt("payable"));
        assertEquals("gach_exam", purchasePreview.getJSONObject("data").getString("section"));
        JSONObject openInput = new JSONObject()
            .put("ids", new JSONArray(List.of(open.toHexString())))
            .put("studentIds", new JSONArray(List.of(second.toHexString())));
        JSONObject openPreview = new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, openInput));
        assertEquals("open_exam", openPreview.getJSONObject("data").getString("section"));
        assertEquals(80, openPreview.getJSONObject("data").getInt("total"));
        JSONObject regularInput = new JSONObject()
            .put("ids", new JSONArray(List.of(regular.toHexString())))
            .put("studentIds", new JSONArray(List.of(second.toHexString())));
        assertEquals(
            "gach_exam",
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, regularInput))
                .getJSONObject("data")
                .getString("section")
        );
        for (String section : List.of("open_exam", "gach_exam", "all")) {
            offcodeRepository.insertOne(
                new Document("code", section)
                    .append("section", section)
                    .append("user_id", schoolUser)
                    .append("used", false)
                    .append("expire_at", System.currentTimeMillis() + 60000)
                    .append("type", "percent")
                    .append("amount", 50)
            );
        }
        openInput.put("code", "open_exam");
        assertEquals(
            40,
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, openInput))
                .getJSONObject("data")
                .getInt("total")
        );
        openInput.put("code", "gach_exam");
        assertNotEquals(
            "ok",
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, openInput)).getString("status")
        );
        input.put("code", "open_exam");
        assertNotEquals(
            "ok",
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input)).getString("status")
        );
        input.put("code", "gach_exam");
        assertEquals(
            200,
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input))
                .getJSONObject("data")
                .getInt("total")
        );
        for (JSONObject request : List.of(openInput, input)) {
            request.put("code", "all");
            assertEquals(
                "ok",
                new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, request)).getString("status")
            );
            request.remove("code");
        }
        offcodeRepository.insertOne(
            new Document("section", "open_exam")
                .append("user_id", schoolUser)
                .append("used", false)
                .append("expire_at", System.currentTimeMillis() + 60000)
                .append("type", "percent")
                .append("amount", 50)
        );
        assertEquals(
            40,
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, openInput))
                .getJSONObject("data")
                .getInt("total")
        );
        assertEquals(
            400,
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input))
                .getJSONObject("data")
                .getInt("total")
        );
        verifyPaymentSections(schoolUser, first, open);
        buyer.put("_id", agent);
        buyer.put("accesses", List.of("agent"));
        assertEquals(
            "ok",
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input)).getString("status")
        );
        buyer.put("_id", new ObjectId());
        assertNotEquals(
            "ok",
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input)).getString("status")
        );
        buyer.put("_id", schoolUser);
        buyer.put("accesses", List.of("student"));
        assertNotEquals(
            "ok",
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input)).getString("status")
        );
        buyer.put("accesses", List.of("school"));
        input
            .put("ids", new JSONArray(List.of(open.toHexString())))
            .put("studentIds", new JSONArray(List.of(first.toHexString())));
        assertNotEquals(
            "ok",
            new JSONObject(GroupQuizPurchaseController.previewGroupPurchase(buyer, input)).getString("status")
        );
    }

    private void verifyPaymentSections(ObjectId buyer, ObjectId student, ObjectId quiz) throws Exception {
        userRepository.updateOne(buyer, new Document("$set", new Document("money", 500.0)));
        Method callback = PayPing.class.getDeclaredMethod("completePay", Document.class);
        callback.setAccessible(true);
        for (OffCodeSections sectionEnum : List.of(OffCodeSections.OPEN_EXAM, OffCodeSections.GACH_EXAM)) {
            for (boolean uppercase : List.of(false, true)) {
                String section = uppercase ? sectionEnum.name() : sectionEnum.getName();
                Document off = offcodeRepository.findOne(new Document("code", sectionEnum.getName()), null);
                Document tx = new Document("user_id", buyer)
                    .append("section", section)
                    .append("products", List.of(quiz))
                    .append("account_money", 20.0)
                    .append("amount", 60)
                    .append("totalPrice", 100)
                    .append("total", 80)
                    .append("created_at", System.currentTimeMillis())
                    .append("off_code", off.getObjectId("_id"))
                    .append(
                        "group_entries",
                        List.of(
                            new Document("quiz_id", quiz)
                                .append("kind", uppercase ? AllKindQuiz.OPEN.name() : AllKindQuiz.OPEN.getName())
                                .append("price", 100)
                                .append("student_ids", List.of(student))
                        )
                    );
                callback.invoke(null, tx);
                Document savedQuiz = openQuizRepository.findById(quiz);
                assertEquals(1, savedQuiz.getList("students", Document.class).size());
                assertEquals(student, savedQuiz.getList("students", Document.class).get(0).getObjectId("_id"));
                assertEquals(
                    section,
                    offcodeRepository
                        .findOne(new Document("_id", off.getObjectId("_id")), null)
                        .getString("used_section")
                );
                offcodeRepository.updateOne(
                    off.getObjectId("_id"),
                    new Document("$unset", new Document("used_section", ""))
                );
                Utility.consumeOff(tx);
                assertEquals(
                    section,
                    offcodeRepository
                        .findOne(new Document("_id", off.getObjectId("_id")), null)
                        .getString("used_section")
                );
            }
        }
        Utility.consumeOff(new Document());
        Utility.consumeOff(new Document("off_code", null));
        Utility.consumeOff(new Document("off_code", new ObjectId()));
        ObjectId otherUser = new ObjectId();
        ObjectId publicOff = offcodeRepository.insertOneWithReturnId(
            new Document("is_public", true).append("students", List.of(otherUser))
        );
        Document publicTransaction = new Document("off_code", publicOff)
            .append("user_id", buyer)
            .append("section", OffCodeSections.OPEN_EXAM.getName())
            .append("products", List.of(quiz));
        Utility.consumeOff(publicTransaction);
        Utility.consumeOff(publicTransaction);
        Document saved = offcodeRepository.findById(publicOff);
        assertEquals(List.of(otherUser, buyer), saved.getList("students", ObjectId.class));
        assertFalse(saved.containsKey("used"));
        ObjectId scalarOff = offcodeRepository.insertOneWithReturnId(new Document("used", false));
        Utility.consumeOff(
            new Document("off_code", scalarOff)
                .append("user_id", buyer)
                .append("section", OffCodeSections.SCHOOL_QUIZ.getName())
                .append("products", quiz)
        );
        Document scalarUsage = offcodeRepository.findById(scalarOff);
        assertTrue(scalarUsage.getBoolean("used"));
        assertEquals(quiz, scalarUsage.getObjectId("used_for"));
        assertEquals(OffCodeSections.SCHOOL_QUIZ.getName(), scalarUsage.getString("used_section"));
        assertEquals(420.0, ((Number) userRepository.findById(buyer).get("money")).doubleValue());
    }

    private void verifyFinanceHistoryDetails() throws Exception {
        transactionRepository = new TransactionRepository();
        ObjectId buyer = new ObjectId(),
            first = new ObjectId(),
            second = new ObjectId();
        ObjectId open = new ObjectId(),
            regular = new ObjectId();
        userRepository.insertOne(new Document("_id", first).append("first_name", "لیلا").append("last_name", "احمدی"));
        userRepository.insertOne(new Document("_id", second).append("first_name", "علی").append("last_name", "رضایی"));
        openQuizRepository.insertOne(new Document("_id", open).append("title", "ریاضی باز"));
        iryscQuizRepository.insertOne(new Document("_id", regular).append("title", "علوم"));
        Document openEntry = new Document("quiz_id", open)
            .append("kind", AllKindQuiz.OPEN.getName())
            .append("student_ids", List.of(first, second));
        Document regularEntry = new Document("quiz_id", regular)
            .append("kind", AllKindQuiz.IRYSC.getName())
            .append("student_ids", List.of(second));
        Document tx = new Document("user_id", buyer)
            .append("section", OffCodeSections.GACH_EXAM.getName())
            .append("status", "success")
            .append("created_at", 1000L)
            .append("amount", 100)
            .append("products", List.of(open, regular))
            .append("group_entries", List.of(openEntry, regularEntry));
        transactionRepository.insertOne(tx);
        JSONObject row = new JSONObject(PayPing.myTransactions(buyer, 1))
            .getJSONObject("data")
            .getJSONArray("rows")
            .getJSONObject(0);
        assertTrue(row.getString("for").contains("ریاضی باز"));
        assertTrue(row.getString("for").contains("علوم"));
        assertTrue(row.getString("for").contains("2 دانش آموز"));
        JSONArray details = row.getJSONArray("groupRegistrations");
        assertEquals(2, details.length());
        assertEquals(
            "لیلا احمدی",
            details.getJSONObject(0).getJSONArray("students").getJSONObject(0).getString("name")
        );
        assertEquals(
            second.toHexString(),
            details.getJSONObject(1).getJSONArray("students").getJSONObject(0).getString("id")
        );
        JSONObject receipt = new JSONObject(
            TransactionController.fetchInvoice(buyer, tx.getObjectId("_id"))
        ).getJSONObject("data");
        assertEquals(2, receipt.getJSONArray("groupRegistrations").length());
        assertEquals(
            "nok",
            new JSONObject(TransactionController.fetchInvoice(new ObjectId(), tx.getObjectId("_id"))).getString(
                "status"
            )
        );
        Document openTx = new Document(tx)
            .append("_id", new ObjectId())
            .append("section", OffCodeSections.OPEN_EXAM.getName())
            .append("group_entries", List.of(openEntry))
            .append("products", List.of(open));
        transactionRepository.insertOne(openTx);
        JSONObject openReceipt = new JSONObject(
            TransactionController.fetchInvoice(buyer, openTx.getObjectId("_id"))
        ).getJSONObject("data");
        assertFalse(openReceipt.getString("for").contains("همه"));
        assertTrue(openReceipt.getString("for").contains("ریاضی باز"));
        Document snapshot = new Document("quiz_id", new ObjectId())
            .append("quiz_title", "عنوان زمان پرداخت")
            .append("student_ids", List.of(new ObjectId()));
        ObjectId removedStudent = snapshot.getList("student_ids", ObjectId.class).get(0);
        snapshot.append(
            "student_details",
            List.of(new Document("_id", removedStudent).append("name", "نام زمان پرداخت"))
        );
        JSONObject preserved = TransactionController.getGroupRegistrations(
            new Document("group_entries", List.of(snapshot))
        ).getJSONObject(0);
        assertEquals("عنوان زمان پرداخت", preserved.getString("quizTitle"));
        assertEquals("نام زمان پرداخت", preserved.getJSONArray("students").getJSONObject(0).getString("name"));
        snapshot.remove("quiz_title");
        snapshot.remove("student_details");
        JSONObject removed = TransactionController.getGroupRegistrations(
            new Document("group_entries", List.of(snapshot))
        ).getJSONObject(0);
        assertEquals("آزمون حذف شده", removed.getString("quizTitle"));
        assertFalse(removed.getJSONArray("students").getJSONObject(0).getString("name").isEmpty());
    }
}
