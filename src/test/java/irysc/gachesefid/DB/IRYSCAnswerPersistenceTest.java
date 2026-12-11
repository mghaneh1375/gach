package irysc.gachesefid.DB;

import irysc.gachesefid.entity.quiz.separated.ExamReportStatus;
import irysc.gachesefid.Controllers.Finance.TransactionController;
import irysc.gachesefid.entity.quiz.separated.ExamCorrector;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import irysc.gachesefid.Controllers.Quiz.ExamController;
import irysc.gachesefid.entity.quiz.separated.ExamQuestions;
import irysc.gachesefid.Controllers.Quiz.ExamPdfController;
import irysc.gachesefid.Controllers.Quiz.ExamAnswerSheetController;
import irysc.gachesefid.DB.ExamCacheFixture;
import irysc.gachesefid.Dto.Quiz.ExamPurchase;
import irysc.gachesefid.Controllers.Quiz.ExamAttemptController;
import static org.junit.jupiter.api.Assertions.*;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.ne;
import static org.mockito.Mockito.*;

import com.mongodb.client.*;
import com.mongodb.MongoException;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.IndexOptions;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import irysc.gachesefid.Controllers.CommentController;
import irysc.gachesefid.Controllers.Finance.PayPing;
import irysc.gachesefid.Controllers.Quiz.StudentQuizController;
import irysc.gachesefid.Controllers.Quiz.QuizController;
import irysc.gachesefid.Controllers.Quiz.AdminReportController;
import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Dto.Deserializer.ObjectIdDeserializer;
import irysc.gachesefid.Dto.Report.BuyReport.OpenQuizBuyerInfoDto;
import irysc.gachesefid.entity.quiz.separated.ExamReportData;
import irysc.gachesefid.entity.quiz.separated.ExamMetadata;
import irysc.gachesefid.entity.quiz.separated.ExamRecord;
import irysc.gachesefid.entity.quiz.separated.ExamAttemptData;
import irysc.gachesefid.entity.quiz.separated.ExamStudentResultData;
import irysc.gachesefid.entity.quiz.separated.ExamRanking;
import irysc.gachesefid.entity.quiz.separated.StorageModel;
import irysc.gachesefid.entity.quiz.separated.ExamAnswers;
import irysc.gachesefid.Service.psychology.PsychologyMedia;
import irysc.gachesefid.Service.psychology.PsychologyService;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.bson.types.Binary;
import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.jupiter.api.*;
import org.mockito.Mockito;
import org.springframework.util.FileSystemUtils;

class IRYSCAnswerPersistenceTest {

    static Process server;
    static Path directory;
    static MongoClient client;
    static int mongoPort;
    IRYSCQuizRepository repo;
    ObjectId id, a, b;

    @BeforeAll
    static void start() throws Exception {
        directory = Files.createTempDirectory("irysc-mongo-test-");
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        server = new ProcessBuilder(
            "mongod",
            "--dbpath",
            directory.toString(),
            "--port",
            "" + port,
            "--bind_ip",
            "127.0.0.1",
            "--nounixsocket"
        )
            .redirectErrorStream(true)
            .redirectOutput(directory.resolve("server.log").toFile())
            .start();
        client = MongoClients.create("mongodb://127.0.0.1:" + port + "/?serverSelectionTimeoutMS=10000");
        GachesefidApplication.mongoDatabase = client.getDatabase("exam_regression");
        GachesefidApplication.mongoDatabase.runCommand(new Document("ping", 1));
        mongoPort = port;
        ExamMigrationFixture.initialize("mongodb://127.0.0.1:" + port + "/exam_regression");
    }

    @AfterAll
    static void stop() throws Exception {
        if (client != null) client.close();
        if (server != null) {
            server.destroy();
            server.waitFor();
        }
        if (directory != null) FileSystemUtils.deleteRecursively(directory);
    }

    @BeforeEach
    void setup() {
        ExamCacheFixture.metadataCache().clear();
        repo = new IRYSCQuizRepository(ExamCacheFixture.cache());
        id = new ObjectId();
        a = new ObjectId();
        b = new ObjectId();
        repo.insertOne(
            new Document("_id", id)
                .append("title", "exam")
                .append(
                    "students",
                    new ArrayList<>(
                        Arrays.asList(
                            new Document("_id", a).append("answers", answerBytes("oldA")),
                            new Document("_id", b).append("answers", answerBytes("oldB"))
                        )
                    )
                )
        );
    }

    private static Binary answerBytes(String value) {
        return new Binary(value.getBytes(StandardCharsets.UTF_8));
    }

    Document student(Document quiz, int i) {
        return quiz.getList("students", Document.class).get(i);
    }

    private Document assertIndex(MongoDatabase database, String collection, Document keys, boolean unique) {
        Document index = database.getCollection(collection).listIndexes().into(new ArrayList<>()).stream()
            .filter(spec -> spec.get("key", Document.class).toJson().equals(keys.toJson())).findFirst().orElse(null);
        assertNotNull(index, collection + " index " + keys.toJson());
        assertEquals(unique, index.getBoolean("unique", false));
        return index;
    }

    @Test
    void migrationCreatesQueryIndexesAfterVerificationAndRepairsThemWithoutRecopying() throws Exception {
        var database = client.getDatabase("migration_indexes"); database.drop();
        String uri = "mongodb://127.0.0.1:" + mongoPort + "/migration_indexes";
        ObjectId quiz = new ObjectId();
        database.getCollection("irysc_quiz").insertOne(new Document("_id", quiz)
            .append("students", List.of(new Document("_id", a))));
        Document identity = new Document("exam_type", 1).append("exam_id", 1).append("user_id", 1);
        Document dates = new Document("exam_type", 1).append("register_at", 1);
        try {
            assertTrue(ExamMigrationFixture.run(uri, false, false).contains("dry_run"));
            assertFalse(database.listCollectionNames().into(new ArrayList<>()).contains("exam_registrations"));
            // Deliberately block the second query-index build, after data verification.
            database.getCollection("exam_registrations").createIndex(new Document("unexpected", 1),
                new IndexOptions().name("exam_type_1_register_at_1"));
            AssertionError failure = assertThrows(AssertionError.class, () -> ExamMigrationFixture.run(uri, true, false));
            assertTrue(failure.getMessage().contains("exam_type_1_register_at_1"));
            assertEquals("running", database.getCollection("exam_migration").find().first().getString("status"));
            assertFalse(database.getCollection("irysc_quiz").find().first().containsKey("students"));
            assertTrue(ExamMigrationFixture.run(uri, false, true).contains("verified"));
            database.getCollection("exam_registrations").dropIndex("exam_type_1_register_at_1");
            assertTrue(ExamMigrationFixture.run(uri, true, false).contains("complete"));
            for (String collection : List.of("exam_registrations", "exam_attempts")) {
                assertIndex(database, collection, identity, true);
                assertIndex(database, collection, new Document("user_id", 1).append("exam_type", 1).append("exam_id", 1), false);
            }
            assertIndex(database, "exam_registrations", new Document("exam_type", 1).append("exam_id", 1).append("_id", 1), false);
            assertIndex(database, "exam_registrations", dates, false);
            assertIndex(database, "exam_student_results", new Document(identity).append("version", 1), true);
            assertIndex(database, "exam_student_results", new Document("exam_type", 1).append("exam_id", 1).append("version", 1), false);
            assertIndex(database, "exam_reports", new Document("exam_type", 1).append("exam_id", 1).append("version", 1), true);
            Document ratingIndex = assertIndex(database, "exam_feedback", new Document(identity).append("kind", 1), true);
            assertEquals(new Document("kind", "rating"), ratingIndex.get("partialFilterExpression"));
            assertIndex(database, "exam_feedback", identity, false);
            assertThrows(MongoWriteException.class, () -> database.getCollection("exam_attempts").insertOne(
                new Document("exam_type", "irysc").append("exam_id", quiz).append("user_id", a)));
            // Index-only repair of a completed migration must not replay old snapshots over later saves.
            database.getCollection("exam_registrations").dropIndex(dates);
            database.getCollection("exam_attempts").updateOne(ExamStorage.key(AllKindQuiz.IRYSC, quiz, a),
                new Document("$set", new Document("answers_revision", 19L)));
            Document marker = database.getCollection("exam_migration").find().first();
            assertTrue(ExamMigrationFixture.run(uri, false, false).contains("already_complete"));
            assertTrue(database.getCollection("exam_registrations").listIndexes().into(new ArrayList<>()).stream()
                .noneMatch(spec -> spec.get("key").equals(dates)));
            assertTrue(ExamMigrationFixture.run(uri, true, false).contains("already_complete"));
            assertIndex(database, "exam_registrations", dates, false);
            assertEquals(19L, database.getCollection("exam_attempts").find().first().getLong("answers_revision"));
            assertEquals(marker, database.getCollection("exam_migration").find().first());
        } finally { database.drop(); }
    }

    @Test
    void populatedMigrationPreservesDataAndCanResume() throws Exception {
        var originalDb = GachesefidApplication.mongoDatabase;
        ExamStorage originalStorage = GachesefidApplication.examStorage;
        var database = client.getDatabase("migration_populated");
        database.drop();
        String uri = "mongodb://127.0.0.1:" + mongoPort + "/migration_populated";
        try {
            ObjectId quiz = new ObjectId(), user = new ObjectId(), lesson = new ObjectId(), subject = new ObjectId();
            Document enrollment = new Document("_id", user).append("paid", 120).append("register_at", 10L)
                .append("answers", new Binary(new byte[] {0, 65, -1}))
                .append("answers_revision", 7L).append("last_answer_request", "accepted")
                .append("last_answer_hash", "obsolete").append("rate", 4).append("rate_at", 15L)
                .append("lessons", List.of(new Document("score", 42)));
            Document legacy = new Document("_id", quiz).append("title", "legacy")
                .append("students", List.of(enrollment)).append("report_status", "ready")
                .append("general_stat", new Document("lessons", List.of(new Document("_id", lesson).append("avg", 50.0).append("min", 10.0).append("max", 90.0)))
                    .append("subjects", List.of(new Document("_id", subject).append("avg", 45.0).append("min", 5.0).append("max", 80.0))))
                .append("ranking_list", List.of(new Document("_id", user).append("stat", new Binary(new byte[] {1, 2, 3}))))
                .append("question_stat", List.of(new Document("correct", 1)));
            database.getCollection("irysc_quiz").insertOne(legacy);
            Document open = Document.parse(legacy.toJson()); open.put("_id", "string-exam");
            open.getList("students", Document.class).get(0).put("_id", "string-student");
            open.getList("ranking_list", Document.class).get(0).put("_id", "string-student");
            database.getCollection("open_quiz").insertOne(open);
            Document historical = new Document("_id", new ObjectId()).append("quiz_id", quiz)
                .append("user_id", user).append("student_answers", enrollment.get("answers"))
                .append("subjects", List.of(new Document("score", 55)));
            database.getCollection("regular_quiz_result").insertOne(historical);
            Document duplicate = new Document("_id", new ObjectId()).append("quiz_id", quiz).append("user_id", user)
                .append("subjects", historical.get("subjects"));
            database.getCollection("regular_quiz_result").insertOne(duplicate);
            ObjectId historicalUser = new ObjectId();
            database.getCollection("regular_quiz_result").insertOne(new Document("quiz_id", quiz).append("user_id", historicalUser)
                .append("lessons", List.of(new Document("score", 30))));
            assertTrue(ExamMigrationFixture.run(uri, false, false).contains("dry_run"));
            assertEquals(0, database.getCollection("exam_attempts").countDocuments());
            assertTrue(database.getCollection("irysc_quiz").find().first().containsKey("students"));
            GachesefidApplication.mongoDatabase = database;
            ExamMigrationFixture.initialize(uri);
            Document metadata = database.getCollection("irysc_quiz").find().first();
            assertFalse(metadata.containsKey("students"));
            assertFalse(metadata.containsKey("question_stat"));
            assertEquals(1, metadata.getInteger("registered"));
            assertEquals(4.0, metadata.getDouble("rate"));
            Document storedReport = database.getCollection("exam_reports").find(eq("exam_id", quiz)).first();
            assertFalse(storedReport.containsKey("data"));
            assertEquals("ready", storedReport.getString("report_status"));
            Document general = storedReport.get("general_stat", Document.class);
            assertEquals(lesson, general.getList("lessons", Document.class).get(0).getObjectId("_id"));
            assertEquals(subject, general.getList("subjects", Document.class).get(0).getObjectId("_id"));
            assertEquals(50.0, general.getList("lessons", Document.class).get(0).getDouble("avg"));
            Document storedAttempt = database.getCollection("exam_attempts").find(and(eq("exam_id", quiz), eq("user_id", user))).first();
            assertFalse(storedAttempt.containsKey("data"));
            assertEquals(enrollment.get("answers"), storedAttempt.get("answers"));
            assertEquals(7L, storedAttempt.getLong("answers_revision"));
            Document storedRanking = database.getCollection("exam_reports").find(eq("exam_id", quiz)).first()
                .getList("ranking_list", Document.class).get(0);
            assertEquals(user, storedRanking.getObjectId("user_id"));
            assertFalse(storedRanking.containsKey("_id"));
            assertEquals("string-student", database.getCollection("exam_reports").find(eq("exam_id", "string-exam")).first()
                .getList("ranking_list", Document.class).get(0).getString("user_id"));
            assertFalse(database.getCollection("exam_reports").find(eq("exam_id", quiz)).first().containsKey("source_revisions"));
            Document registration = database.getCollection("exam_registrations")
                .find(and(eq("exam_id", quiz), eq("user_id", user))).first();
            assertFalse(registration.containsKey("data"));
            assertEquals(120, registration.getInteger("paid"));
            assertEquals(10L, registration.getLong("register_at"));
            Document rating = database.getCollection("exam_feedback")
                .find(and(eq("exam_id", quiz), eq("user_id", user))).first();
            assertFalse(rating.containsKey("data"));
            assertEquals(4, rating.getInteger("rate"));
            assertEquals(15L, rating.getLong("rate_at"));
            assertEquals(2, database.getCollection("exam_attempts").countDocuments());
            Document restored = new IRYSCQuizRepository(ExamCacheFixture.cache()).findById(quiz);
            Document restoredStudent = student(restored, 0);
            assertArrayEquals(new byte[] {0, 65, -1}, restoredStudent.get("answers", Binary.class).getData());
            assertEquals(7L, restoredStudent.get("answers_revision"));
            assertFalse(restoredStudent.containsKey("last_answer_hash"));
            assertEquals(4, restoredStudent.get("rate"));
            assertEquals(enrollment.get("lessons"), restoredStudent.get("lessons"));
            assertEquals("ready", restored.get("report_status"));
            assertEquals(legacy.get("general_stat"), restored.get("general_stat"));
            assertFalse(restored.containsKey("version"));
            assertEquals(user, restored.getList("ranking_list", Document.class).get(0).getObjectId("user_id"));
            assertEquals(historical.get("subjects"), restoredStudent.get("subjects"));
            Document result = database.getCollection("exam_student_results").find(and(eq("exam_id", quiz), eq("user_id", user))).first();
            assertFalse(result.containsKey("kind"));
            assertFalse(result.get("data", Document.class).containsKey("student_answers"));
            assertEquals(List.of(historical.get("_id"), duplicate.get("_id")), result.get("source_ids"));
            assertEquals(historical, database.getCollection("exam_backup_results_v1").find(eq("_id", historical.get("_id"))).first());
            assertEquals(2, database.getCollection("exam_student_results").countDocuments(eq("exam_id", quiz)));
            assertEquals(0, database.getCollection("exam_registrations").countDocuments(eq("user_id", historicalUser)));
            assertEquals(List.of(new Document("score", 30)), database.getCollection("exam_student_results")
                .find(eq("user_id", historicalUser)).first().get("data", Document.class).get("lessons"));
            assertEquals("string-student", new OpenQuizRepository(ExamCacheFixture.cache()).findOne(eq("_id", "string-exam"), null)
                .getList("students", Document.class).get(0).get("_id"));
            assertTrue(database.listCollectionNames().into(new ArrayList<>()).stream().noneMatch(name -> name.startsWith("exam_read_")));
            assertTrue(ExamMigrationFixture.run(uri, false, true).contains("verified"));
            assertTrue(ExamMigrationFixture.run(uri, true, false).contains("already_complete"));
            // Simulate interruption after extraction but before the completion marker.
            database.getCollection("exam_migration").updateOne(eq("_id", "separation_v1"),
                new Document("$set", new Document("status", "running")));
            ExamMigrationFixture.initialize(uri);
            assertEquals(2, database.getCollection("exam_attempts").countDocuments());
            assertEquals(legacy, database.getCollection("exam_backup_irysc_v1").find().first());
        } finally {
            database.drop();
            GachesefidApplication.mongoDatabase = originalDb;
            GachesefidApplication.examStorage = originalStorage;
        }
    }

    @Test
    void openSavesUseRevisionsAndStorageIsSeparated() throws Exception {
        OpenQuizRepository open = new OpenQuizRepository(ExamCacheFixture.cache());
        Document exam = new Document("_id", new ObjectId()).append("visibility", true).append("duration", 60)
            .append("questions", new Document("answers", new Binary(new byte[] {0, 65, 66, -1})))
            .append("students", List.of(new Document("_id", a).append("answers", new Binary(new byte[0]))));
        open.insertOne(exam);
        ObjectId quiz = exam.getObjectId("_id");
        JSONObject response = new JSONObject(ExamAttemptController.storeAnswers(open, quiz, a,
            new JSONArray("[1,2]"), new JSONObject().put("baseRevision", 0).put("requestId", "open-save")));
        assertTrue(response.getBoolean("saved"));
        assertEquals(1L, response.getLong("revision"));
        Document metadata = GachesefidApplication.mongoDatabase.getCollection("open_quiz").find(eq("_id", quiz)).first();
        assertFalse(metadata.containsKey("students"));
        assertFalse(metadata.containsKey("last_finished_at"));
        Document attempt = GachesefidApplication.examStorage.attempts.find(ExamStorage.key(AllKindQuiz.OPEN, quiz, a)).first();
        assertFalse(attempt.containsKey("data"));
        assertEquals(1L, attempt.get("answers_revision"));
        assertEquals("open-save", attempt.getString("last_answer_request"));
        assertTrue(open.findForStudent(quiz, a).containsKey("last_finished_at"));
        assertFalse(open.findForStudent(quiz, a).containsKey("version"));
        Document stale = open.findById(quiz);
        Document latest = open.findById(quiz);
        student(latest, 0).put("answers_revision", 2L);
        open.replaceOne(quiz, latest);
        student(stale, 0).put("answers_revision", 2L);
        assertThrows(ConcurrentModificationException.class, () -> open.replaceOne(quiz, stale));
    }

    @Test
    void feedbackAndPublishedResultsDoNotOverwriteAttempts() {
        Document graded = repo.findById(id);
        student(graded, 0).put("lessons", List.of(new Document("score", 80)));
        graded.put("ranking_list", List.of(new Document("user_id", a).append("stat", new Binary(new byte[] {1, 2, 3}))));
        graded.put("report_status", "ready");
        repo.replaceOne(id, graded);
        Object published = repo.findById(id).get("report_version");
        assertFalse(GachesefidApplication.examStorage.reports.find(and(eq("exam_id", id), eq("version", published)))
            .first().containsKey("data"));
        assertFalse(GachesefidApplication.examStorage.reports.find(and(eq("exam_id", id), eq("version", published)))
            .first().containsKey("source_revisions"));
        Document storedRanking = GachesefidApplication.examStorage.reports.find(and(eq("exam_id", id), eq("version", published)))
            .first().getList("ranking_list", Document.class).get(0);
        assertEquals(a, storedRanking.getObjectId("user_id"));
        assertFalse(storedRanking.containsKey("_id"));
        for (Document loaded : List.of(repo.findById(id), repo.findForStudent(id, a), repo.findOne(eq("_id", id), null))) {
            Document rank = loaded.getList("ranking_list", Document.class).get(0);
            assertEquals(a, rank.getObjectId("user_id"));
            assertFalse(rank.containsKey("_id"));
            assertFalse(loaded.containsKey("version"));
        }
        // A partially written new generation must remain invisible.
        GachesefidApplication.examStorage.results.insertOne(ExamStorage.row(AllKindQuiz.IRYSC, id, a,
            new Document("lessons", List.of(new Document("score", 0))))
            .append("version", "unpublished"));
        assertEquals(List.of(new Document("score", 80)), student(repo.findById(id), 0).get("lessons"));
        Document rating = repo.findForStudent(id, a), answer = repo.findForStudent(id, a);
        student(answer, 0).put("answers", answerBytes("new-answer"));
        repo.replaceOne(id, answer);
        student(rating, 0).put("rate", 5);
        repo.replaceOne(id, rating);
        Document saved = repo.findForStudent(id, a);
        assertEquals(answerBytes("new-answer"), student(saved, 0).get("answers"));
        assertEquals(5.0, saved.getDouble("rate"));
        assertEquals(1, saved.getInteger("rate_count"));
        assertEquals(published, saved.get("report_version"));
        assertFalse(GachesefidApplication.examStorage.registrations.find(ExamStorage.key(AllKindQuiz.IRYSC, id, a)).first()
            .containsKey("answers"));
        assertFalse(GachesefidApplication.mongoDatabase.getCollection("irysc_quiz").find(eq("_id", id)).first()
            .containsKey("ranking_list"));
    }

    @Test
    void savingAnswersDoesNotCreateEmptyRatingsOrOverwriteRealFeedback() {
        ExamStorage storage = GachesefidApplication.examStorage;
        assertEquals(0, storage.feedback.countDocuments(eq("exam_id", id)));
        storage.feedback.insertOne(new Document("exam_type", "irysc").append("exam_id", id).append("user_id", b)
            .append("kind", "rating").append("rate", 4));
        storage.feedback.insertOne(ExamStorage.row(AllKindQuiz.IRYSC, id, a, new Document()).append("kind", "comment"));
        Document exam = repo.findForStudent(id, a);
        student(exam, 0).put("answers", answerBytes("saved"));
        repo.replaceOne(id, exam);
        assertNull(storage.feedback.find(and(ExamStorage.key(AllKindQuiz.IRYSC, id, a), eq("kind", "rating"))).first());
        assertEquals(4, storage.feedback.find(and(ExamStorage.key(AllKindQuiz.IRYSC, id, b), eq("kind", "rating")))
            .first().getInteger("rate"));
        assertEquals(1, storage.feedback.countDocuments(and(eq("exam_id", id), eq("kind", "comment"))));
        exam = repo.findForStudent(id, a);
        student(exam, 0).put("rate", 5);
        repo.replaceOne(id, exam);
        assertEquals(5, storage.feedback.find(and(ExamStorage.key(AllKindQuiz.IRYSC, id, a), eq("kind", "rating")))
            .first().getInteger("rate"));
    }

    @Test
    void flatRegistrationAndFeedbackPreserveStudentIdentityAndExtraFields() {
        Document exam = repo.findForStudent(id, a);
        student(exam, 0).put("paid", 150);
        student(exam, 0).put("register_at", 123L);
        student(exam, 0).put("kind", "custom-registration");
        student(exam, 0).put("custom_registration", new Document("nullable", null));
        student(exam, 0).put("rate", 5);
        student(exam, 0).put("rate_at", 234L);
        repo.replaceOne(id, exam);
        ExamStorage storage = GachesefidApplication.examStorage;
        Document registration = storage.registrations.find(ExamStorage.key(AllKindQuiz.IRYSC, id, a)).first();
        assertFalse(registration.containsKey("data"));
        assertEquals(150, registration.getInteger("paid"));
        assertEquals(123L, registration.getLong("register_at"));
        Document rating = storage.feedback.find(and(ExamStorage.key(AllKindQuiz.IRYSC, id, a), eq("kind", "rating"))).first();
        assertFalse(rating.containsKey("data"));
        assertEquals(5, rating.getInteger("rate"));
        assertEquals(234L, rating.getLong("rate_at"));
        for (Document loaded : List.of(student(repo.findForStudent(id, a), 0), student(repo.findById(id), 0))) {
            assertEquals(a, loaded.getObjectId("_id"));
            assertEquals(150, loaded.getInteger("paid"));
            assertEquals(5, loaded.getInteger("rate"));
            assertEquals("custom-registration", loaded.getString("kind"));
            assertEquals(new Document("nullable", null), loaded.get("custom_registration"));
            assertFalse(loaded.containsKey("user_id"));
            assertFalse(loaded.containsKey("exam_id"));
            assertFalse(loaded.containsKey("exam_type"));
            assertFalse(loaded.containsKey("_registration"));
        }
    }

    @Test
    void mainMigrationCleansEmptyFeedbackWithoutChangingRealRatings() throws Exception {
        var database = client.getDatabase("empty_feedback_cleanup"); database.drop();
        String uri = "mongodb://127.0.0.1:" + mongoPort + "/empty_feedback_cleanup";
        try {
            List<Document> rows = List.of(
                new Document("exam_type", "open").append("kind", "rating").append("data", new Document()),
                new Document("exam_type", "irysc").append("kind", "rating").append("data", new Document()),
                new Document("exam_type", "open").append("kind", "rating").append("data", new Document("rate", 0)),
                new Document("exam_type", "open").append("kind", "rating").append("data", new Document("rate_at", 123L)),
                new Document("exam_type", "open").append("kind", "comment").append("data", new Document()),
                new Document("exam_type", "school").append("kind", "rating").append("data", new Document()),
                new Document("exam_type", "open").append("kind", "rating").append("data", null),
                new Document("exam_type", "open").append("kind", "rating"),
                new Document("exam_type", "open").append("kind", "rating").append("data", List.of(new Document())),
                new Document("exam_type", "open").append("kind", "rating").append("rate", 5).append("data", new Document()),
                new Document("exam_type", "irysc").append("kind", "rating").append("rate_at", 123L).append("data", new Document())
            );
            for (Document row : rows) row.append("exam_id", new ObjectId()).append("user_id", new ObjectId());
            database.getCollection("exam_feedback").insertMany(rows);
            List<Document> before = database.getCollection("exam_feedback").find().into(new ArrayList<>());
            assertTrue(ExamMigrationFixture.run(uri, false, false).contains("dry_run"));
            assertEquals(before, database.getCollection("exam_feedback").find().into(new ArrayList<>()));
            assertEquals(0, database.getCollection("exam_migration").countDocuments());
            assertTrue(ExamMigrationFixture.run(uri, true, false).contains("complete"));
            assertEquals(9, database.getCollection("exam_feedback").countDocuments());
            assertEquals(1, database.getCollection("exam_feedback").countDocuments(eq("rate", 5)));
            assertEquals(1, database.getCollection("exam_feedback").countDocuments(eq("rate_at", 123L)));
            assertTrue(ExamMigrationFixture.run(uri, true, false).contains("already_complete"));
            assertTrue(ExamMigrationFixture.run(uri, false, true).contains("verified"));
            assertEquals(9, database.getCollection("exam_feedback").countDocuments());
        } finally { database.drop(); }
    }

    @Test
    void migrationSkipsUnratedStudentsAndAcceptsOlderEmptyPlaceholders() throws Exception {
        var database = client.getDatabase("migration_optional_ratings"); database.drop();
        String uri = "mongodb://127.0.0.1:" + mongoPort + "/migration_optional_ratings";
        try {
            for (String type : List.of("open", "irysc")) {
                database.getCollection(type.equals("open") ? "open_quiz" : "irysc_quiz").insertOne(
                    new Document("_id", type).append("students", List.of(
                        new Document("_id", "unrated"), new Document("_id", "rated").append("rate", 4),
                        new Document("_id", "timestamp-only").append("rate_at", 123L))));
            }
            ExamMigrationFixture.run(uri, true, false);
            assertEquals(4, database.getCollection("exam_feedback").countDocuments());
            assertEquals(0, database.getCollection("exam_feedback").countDocuments(eq("user_id", "unrated")));
            database.getCollection("exam_feedback").insertOne(new Document("exam_type", "open").append("exam_id", "open")
                .append("user_id", "unrated").append("kind", "rating").append("data", new Document()));
            assertTrue(ExamMigrationFixture.run(uri, false, true).contains("verified"));
            database.getCollection("exam_migration").updateOne(eq("_id", "separation_v1"),
                new Document("$set", new Document("status", "running")));
            ExamMigrationFixture.run(uri, true, false);
            assertEquals(4, database.getCollection("exam_feedback").countDocuments());
            assertTrue(ExamMigrationFixture.run(uri, false, true).contains("verified"));
        } finally { database.drop(); }
    }

    @Test
    void publishingResultsPrunesOnlyObsoleteGenerationsOfThatExam() {
        ExamStorage storage = GachesefidApplication.examStorage;
        Document another = new Document("_id", new ObjectId()).append("title", "another");
        repo.insertOne(another);
        ObjectId otherId = another.getObjectId("_id");
        Document graded = repo.findById(id);
        Object previous = graded.get("report_version");
        student(graded, 0).put("lessons", List.of(new Document("score", 80)));
        graded.put("report_status", "ready");
        repo.replaceOne(id, graded);
        String current = repo.findById(id).getString("report_version");
        assertNotEquals(previous, current);
        assertEquals(2, storage.results.countDocuments(and(eq("exam_id", id), eq("version", current))));
        assertEquals(0, storage.results.countDocuments(and(eq("exam_id", id), ne("version", current))));
        assertEquals(1, storage.reports.countDocuments(and(eq("exam_id", id), eq("version", current))));
        assertEquals(0, storage.reports.countDocuments(and(eq("exam_id", id), ne("version", current))));
        assertEquals(1, storage.reports.countDocuments(eq("exam_id", otherId)));
        assertEquals(2, storage.registrations.countDocuments(eq("exam_id", id)));
        assertEquals(2, storage.attempts.countDocuments(eq("exam_id", id)));
        assertEquals(answerBytes("oldA"), student(repo.findForStudent(id, a), 0).get("answers"));
    }

    @Test
    void failedGradingKeepsThePublishedResultsAndSweepRemovesAbandonedWrites() {
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage failing = spy(original);
        Document graded = repo.findById(id);
        String previous = graded.getString("report_version");
        student(graded, 0).put("lessons", List.of(new Document("score", 80)));
        doThrow(new MongoException("simulated report write failure")).when(failing)
            .publishReport(Mockito.eq(AllKindQuiz.IRYSC), Mockito.eq(id), anyString(), any(ExamReportData.class));
        GachesefidApplication.examStorage = failing;
        try {
            assertThrows(MongoException.class, () -> repo.replaceOne(id, graded));
            Document published = repo.findById(id);
            assertEquals(previous, published.getString("report_version"));
            assertFalse(student(published, 0).containsKey("lessons"));
            assertTrue(original.results.countDocuments(and(eq("exam_id", id), ne("version", previous))) > 0);
            failing.cleanupObsoleteVersions();
            assertEquals(0, original.results.countDocuments(and(eq("exam_id", id), ne("version", previous))));
            assertEquals(2, original.results.countDocuments(and(eq("exam_id", id), eq("version", previous))));
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void cleanupFailureDoesNotFailPublicationAndCanBeRetried() throws Exception {
        ExamStorage storage = GachesefidApplication.examStorage;
        MongoCollection<Document> original = storage.results;
        MongoCollection<Document> failing = spy(original);
        doThrow(new MongoException("simulated cleanup failure")).doCallRealMethod().when(failing).deleteMany(any(Bson.class));
        Field field = ExamStorage.class.getDeclaredField("results");
        field.setAccessible(true);
        field.set(storage, failing);
        try {
            Document graded = repo.findById(id);
            student(graded, 0).put("lessons", List.of(new Document("score", 80)));
            assertDoesNotThrow(() -> repo.replaceOne(id, graded));
            String current = repo.findById(id).getString("report_version");
            assertEquals(List.of(new Document("score", 80)), student(repo.findById(id), 0).get("lessons"));
            assertTrue(original.countDocuments(and(eq("exam_id", id), ne("version", current))) > 0);
            storage.cleanupObsoleteVersions();
            assertEquals(0, original.countDocuments(and(eq("exam_id", id), ne("version", current))));
            assertEquals(0, storage.reports.countDocuments(and(eq("exam_id", id), ne("version", current))));
        } finally { field.set(storage, original); }
    }

    @Test
    @SuppressWarnings("unchecked")
    void publicationWaitsForAnInFlightRepositoryQueryBeforeCleaningItsVersion() throws Exception {
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        Document graded = repo.findById(id);
        String previous = graded.getString("report_version");
        student(graded, 0).put("lessons", List.of(new Document("score", 80)));
        CountDownLatch reading = new CountDownLatch(1), release = new CountDownLatch(1), publishing = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true);
        MongoCollection<Document> metadata = spy(original.metadataCollection(AllKindQuiz.IRYSC));
        doReturn(metadata).when(storage).metadataCollection(AllKindQuiz.IRYSC);
        doAnswer(invocation -> {
            AggregateIterable<Document> cursor = spy((AggregateIterable<Document>) invocation.callRealMethod());
            doAnswer(fetch -> {
                if (first.compareAndSet(true, false)) {
                    reading.countDown();
                    assertTrue(release.await(10, TimeUnit.SECONDS));
                }
                return fetch.callRealMethod();
            }).when(cursor).into(any(ArrayList.class));
            return cursor;
        }).when(metadata).aggregate(anyList());
        doAnswer(invocation -> {
            publishing.countDown();
            return invocation.callRealMethod();
        }).when(storage).publishMetadata(Mockito.eq(AllKindQuiz.IRYSC), any(ExamMetadata.class));
        ExecutorService workers = Executors.newFixedThreadPool(2);
        GachesefidApplication.examStorage = storage;
        try {
            Future<ArrayList<Document>> reader = workers.submit(() -> repo.find(eq("_id", id), null));
            assertTrue(reading.await(10, TimeUnit.SECONDS));
            Future<?> writer = workers.submit(() -> repo.replaceOne(id, graded));
            assertTrue(publishing.await(10, TimeUnit.SECONDS));
            assertFalse(writer.isDone());
            assertEquals(2, original.results.countDocuments(and(eq("exam_id", id), eq("version", previous))));
            release.countDown();
            Document beforePublication = reader.get(10, TimeUnit.SECONDS).get(0);
            assertEquals(previous, beforePublication.getString("report_version"));
            assertFalse(student(beforePublication, 0).containsKey("lessons"));
            writer.get(10, TimeUnit.SECONDS);
            assertEquals(0, original.results.countDocuments(and(eq("exam_id", id), eq("version", previous))));
            assertEquals(List.of(new Document("score", 80)), student(repo.findById(id), 0).get("lessons"));
        } finally {
            release.countDown();
            workers.shutdownNow();
            workers.awaitTermination(10, TimeUnit.SECONDS);
            GachesefidApplication.examStorage = original;
        }
    }

    @Test
    void repositoryQueriesFilterSortAndProjectSeparatedFieldsWithoutViews() {
        Document graded = repo.findById(id);
        student(graded, 0).put("lessons", List.of(new Document("score", 80)));
        graded.put("report_status", "ready");
        repo.replaceOne(id, graded);
        assertEquals(1, repo.count(and(eq("_id", id), eq("students._id", a))));
        assertEquals(1, repo.count(and(eq("_id", id), eq("report_status", "ready"))));
        Document list = repo.findOne(eq("_id", id), new Document("title", 1).append("students._id", 1));
        assertEquals("exam", list.getString("title"));
        assertEquals(2, list.getList("students", Document.class).size());
        assertFalse(student(list, 0).containsKey("answers"));
        Document results = repo.findOne(eq("_id", id), new Document("students.lessons", 1));
        assertEquals(List.of(new Document("score", 80)), student(results, 0).get("lessons"));
        assertFalse(student(results, 0).containsKey("answers"));
        assertEquals("ready", repo.findOne(eq("_id", id), new Document("report_status", 1)).getString("report_status"));
        assertTrue(repo.findLimited(eq("_id", id), null, new Document("report_status", -1), 1, 1).isEmpty());
        assertNotNull(repo.findOne(and(eq("_id", id), eq("students.lessons.score", 80)), null));
    }

    @Test
    void callersCannotSelectAnUnpublishedResultVersion() {
        Document exam = repo.findById(id);
        String published = exam.getString("report_version");
        exam.put("report_version", "unpublished");
        assertThrows(IllegalArgumentException.class, () -> repo.replaceOne(id, exam));
        assertEquals(published, repo.findForStudent(id, a).getString("report_version"));
    }

    @Test
    void singleStudentSnapshotsCannotPublishIncompleteGradingGenerations() {
        Document partial = repo.findForStudent(id, a);
        String published = partial.getString("report_version");
        student(partial, 0).put("lessons", List.of(new Document("score", 80)));
        assertThrows(IllegalStateException.class, () -> repo.replaceOne(id, partial));
        Document full = repo.findById(id);
        assertEquals(published, full.getString("report_version"));
        assertEquals(2, full.getList("students", Document.class).size());
        assertEquals(2, GachesefidApplication.examStorage.results.countDocuments(and(eq("exam_id", id), eq("version", published))));
    }

    @Test
    void uncertainPublicationAcknowledgementInvalidatesTheCachedVersion() {
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        repo.findForStudent(id, a);
        Document graded = repo.findById(id);
        String previous = graded.getString("report_version");
        student(graded, 0).put("lessons", List.of(new Document("score", 80)));
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new MongoException("simulated acknowledgement failure after publication");
        }).when(storage).publishMetadata(Mockito.eq(AllKindQuiz.IRYSC), any(ExamMetadata.class));
        GachesefidApplication.examStorage = storage;
        try {
            assertThrows(MongoException.class, () -> repo.replaceOne(id, graded));
            Document latest = repo.findForStudent(id, a);
            assertNotEquals(previous, latest.getString("report_version"));
            assertEquals(List.of(new Document("score", 80)), student(latest, 0).get("lessons"));
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void registrationCountsAndPurchaseReportsUseSeparatedEnrollmentData() {
        ObjectMapper originalMapper = GachesefidApplication.objectMapper;
        GachesefidApplication.objectMapper = new ObjectMapper().registerModule(
            new SimpleModule().addDeserializer(ObjectId.class, new ObjectIdDeserializer()));
        try {
            long now = System.currentTimeMillis();
            OpenQuizRepository open = new OpenQuizRepository(ExamCacheFixture.cache());
            Document exam = new Document("_id", new ObjectId()).append("title", "open purchases")
                .append("students", List.of(
                    new Document("_id", a).append("register_at", now - 1000).append("paid", 100),
                    new Document("_id", b).append("register_at", now - TimeUnit.DAYS.toMillis(60)).append("paid", 200)));
            open.insertOne(exam);
            GachesefidApplication.mongoDatabase.getCollection("user").insertOne(new Document("_id", a).append("first_name", "Ali"));
            assertEquals(1, open.countIndividualRegistrationsLastMonth());
            List<OpenQuizBuyerInfoDto> purchases = open.individualRegistrations(now - 2000, now, "students", OpenQuizBuyerInfoDto.class);
            assertEquals(1, purchases.size());
            assertEquals(exam.getObjectId("_id"), purchases.get(0).getRefId());
            assertEquals("open purchases", purchases.get(0).getTitle());
            assertEquals(100, purchases.get(0).getPaid());
            assertEquals(now - 1000, purchases.get(0).getRegisteredAt());
        } finally { GachesefidApplication.objectMapper = originalMapper; }
    }

    @Test
    @SuppressWarnings("unchecked")
    void conditionalWritesRecheckTheFilterAfterAcquiringTheExamLock() {
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        AtomicBoolean selected = new AtomicBoolean();
        doAnswer(invocation -> {
            List<Document> candidates = (List<Document>) invocation.callRealMethod();
            if (selected.compareAndSet(false, true)) {
                synchronized (storage.lock(id)) {
                    original.metadataCollection(AllKindQuiz.IRYSC).updateOne(eq("_id", id),
                        new Document("$set", new Document("visibility", true)));
                }
            }
            return candidates;
        }).when(storage).query(Mockito.eq(AllKindQuiz.IRYSC), any(Bson.class), any(Bson.class), isNull(), Mockito.eq(0), Mockito.eq(0));
        GachesefidApplication.examStorage = storage;
        try {
            for (int operation = 0; operation < 3; operation++) {
                selected.set(false);
                original.metadataCollection(AllKindQuiz.IRYSC).updateOne(eq("_id", id),
                    new Document("$set", new Document("visibility", false)));
                Bson filter = and(eq("_id", id), eq("visibility", false));
                Bson change = new Document("$set", new Document("title", "must not change"));
                if (operation == 0) repo.updateOne(filter, change);
                else if (operation == 1) assertNull(repo.findOneAndUpdate(filter, change));
                else assertNull(repo.findOneAndDelete(filter));
                Document exam = repo.findById(id);
                assertNotNull(exam);
                assertEquals("exam", exam.getString("title"));
                assertTrue(exam.getBoolean("visibility"));
            }
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void conflictingHistoricalResultsFailBeforeMigrationWrites() throws Exception {
        var database = client.getDatabase("migration_historical_conflicts"); database.drop();
        ObjectId quiz = new ObjectId();
        database.getCollection("open_quiz").insertOne(new Document("_id", quiz)
            .append("students", List.of(new Document("_id", a).append("lessons", List.of(new Document("score", 80))))));
        database.getCollection("regular_quiz_result").insertOne(new Document("quiz_id", quiz).append("user_id", a)
            .append("lessons", List.of(new Document("score", 90))));
        try {
            String uri = "mongodb://127.0.0.1:" + mongoPort + "/migration_historical_conflicts";
            AssertionError error = assertThrows(AssertionError.class, () -> ExamMigrationFixture.run(uri, true, false));
            assertTrue(error.getMessage().contains("Conflicting historical result field"));
            assertTrue(database.getCollection("open_quiz").find().first().containsKey("students"));
            assertEquals(0, database.getCollection("exam_student_results").countDocuments());
            assertEquals(0, database.getCollection("exam_migration").countDocuments());
        } finally { database.drop(); }
    }

    @Test
    void incompatibleMigrationSchemaIsRejectedBeforeExtraction() throws Exception {
        var originalDatabase = GachesefidApplication.mongoDatabase;
        var database = client.getDatabase("migration_incompatible"); database.drop();
        database.getCollection("exam_migration").insertOne(new Document("_id", "separation_v1").append("status", "complete"));
        try {
            GachesefidApplication.mongoDatabase = database;
            String uri = "mongodb://127.0.0.1:" + mongoPort + "/migration_incompatible";
            AssertionError error = assertThrows(AssertionError.class, () -> ExamMigrationFixture.run(uri, true, false));
            assertTrue(error.getMessage().contains("Incompatible exam migration schema"));
            assertEquals("complete", database.getCollection("exam_migration").find().first().getString("status"));
            assertEquals(0, database.getCollection("exam_student_results").countDocuments());
        } finally {
            GachesefidApplication.mongoDatabase = originalDatabase;
            database.drop();
        }
    }

    @Test
    void metadataEditsInvalidateCacheAndRejectStaleAnswerValidation() {
        Document launch = repo.findForStudent(id, a);
        repo.updateOne(id, new Document("$set", new Document("duration", 20)));
        student(launch, 0).put("answers_revision", 1L);
        assertThrows(ConcurrentModificationException.class, () -> repo.replaceOne(id, launch));
        assertEquals(20, repo.findForStudent(id, a).getInteger("duration"));
        assertEquals(answerBytes("oldA"), student(repo.findById(id), 0).get("answers"));
    }

    @Test
    void studentReadsStaySmallAsTheRosterGrows() {
        ExamStorage storage = GachesefidApplication.examStorage;
        for (int i = 0; i < 30; i++) {
            ObjectId user = new ObjectId();
            storage.registrations.insertOne(new Document("exam_type", "irysc").append("exam_id", id).append("user_id", user).append("paid", 1));
            storage.attempts.insertOne(new Document("exam_type", "irysc").append("exam_id", id).append("user_id", user)
                .append("answers", new Binary(new byte[2048])));
        }
        GachesefidApplication.mongoDatabase.getCollection("irysc_quiz").updateOne(eq("_id", id),
            new Document("$set", new Document("registered", 32)));
        Document metadata = GachesefidApplication.mongoDatabase.getCollection("irysc_quiz").find(eq("_id", id)).first();
        Document onlyStudent = repo.findForStudent(id, a);
        int fullSize = repo.findById(id).toJson().length(), studentSize = onlyStudent.toJson().length();
        assertEquals(1, onlyStudent.getList("students", Document.class).size());
        assertTrue(fullSize > studentSize * 10);
        student(onlyStudent, 0).put("answers", answerBytes("saved-without-metadata-write"));
        repo.replaceOne(id, onlyStudent);
        assertEquals(metadata, GachesefidApplication.mongoDatabase.getCollection("irysc_quiz").find(eq("_id", id)).first());
        System.out.println("Exam read sizes (JSON characters): full=" + fullSize + ", single-student=" + studentSize);
    }

    @Test
    void duplicateMigrationIdentitiesFailBeforeExtraction() throws Exception {
        var database = client.getDatabase("migration_duplicates"); database.drop();
        ObjectId quiz = new ObjectId();
        database.getCollection("open_quiz").insertOne(new Document("_id", quiz)
            .append("students", List.of(new Document("_id", a), new Document("_id", a))));
        try {
            String uri = "mongodb://127.0.0.1:" + mongoPort + "/migration_duplicates";
            assertThrows(AssertionError.class, () -> ExamMigrationFixture.run(uri, true, false));
            assertTrue(database.getCollection("open_quiz").find().first().containsKey("students"));
            assertEquals(0, database.getCollection("exam_attempts").countDocuments());
            assertEquals(0, database.getCollection("exam_migration").countDocuments());
        } finally { database.drop(); }
    }

    @Test
    void independentStudentSavesBothSurvive() {
        Document x = repo.findById(id),
            y = repo.findById(id);
        student(x, 0).put("answers", answerBytes("newA"));
        student(y, 1).put("answers", answerBytes("newB"));
        repo.replaceOne(id, x);
        repo.replaceOne(id, y);
        assertEquals(answerBytes("newA"), student(repo.findById(id), 0).get("answers"));
        assertEquals(answerBytes("newB"), student(repo.findById(id), 1).get("answers"));
    }

    @Test
    void attemptReadsAndSavesDoNotLoadOrOverwritePublishedResultsOrRatings() {
        ExamStorage original = GachesefidApplication.examStorage;
        Document grade = repo.findById(id);
        student(grade, 0).put("lessons", List.of(new Document("score", 80)));
        student(grade, 0).put("rate", 4);
        grade.put("report_status", "ready");
        repo.replaceOne(id, grade);
        Document report = original.reports.find(eq("exam_id", id)).first();
        List<Document> results = original.results.find(eq("exam_id", id)).into(new ArrayList<>());
        Document rating = original.feedback.find(ExamStorage.key(AllKindQuiz.IRYSC, id, a)).first();
        ExamStorage storage = spy(original);
        doThrow(new AssertionError("attempt read loaded a report")).when(storage).readReport(any(), any(), any());
        doThrow(new AssertionError("attempt read loaded results/feedback")).when(storage).readStudent(any(), any(), any(), any());
        GachesefidApplication.examStorage = storage;
        try {
            Document attempt = repo.findAttemptForStudent(id, a);
            assertFalse(attempt.containsKey("report_status"));
            assertFalse(student(attempt, 0).containsKey("lessons"));
            assertFalse(student(attempt, 0).containsKey("rate"));
            student(attempt, 0).put("answers", answerBytes("scoped-save"));
            repo.replaceOne(id, attempt);
            assertEquals(answerBytes("scoped-save"), student(repo.findAttemptForStudent(id, a), 0).get("answers"));
            assertEquals(report, original.reports.find(eq("exam_id", id)).first());
            assertEquals(results, original.results.find(eq("exam_id", id)).into(new ArrayList<>()));
            assertEquals(rating, original.feedback.find(ExamStorage.key(AllKindQuiz.IRYSC, id, a)).first());
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void nativeGradingPublishesCanonicalRankingsAndRejectsStaleInputs() {
        ExamRecord before = repo.attempts(id);
        ExamReportData report = new ExamReportData();
        report.setReportStatus(ExamReportStatus.READY);
        ExamRanking ranking = new ExamRanking();
        ranking.setUserId(a);
        ranking.setStat(new Binary(new byte[] {1, 2}));
        report.setRankingList(List.of(ranking));
        Map<Object, ExamStudentResultData> results = new LinkedHashMap<>();
        results.put(a, new ExamStudentResultData());
        results.put(b, new ExamStudentResultData());
        repo.publishGrading(before, report, results);
        Document stored = GachesefidApplication.examStorage.reports.find(eq("exam_id", id)).first();
        assertEquals(1, GachesefidApplication.examStorage.reports.countDocuments(eq("exam_id", id)));
        assertEquals(2, GachesefidApplication.examStorage.results.countDocuments(eq("exam_id", id)));
        Document row = stored.getList("ranking_list", Document.class).get(0);
        assertEquals(a, row.get("user_id"));
        assertFalse(row.containsKey("_id"));
        assertEquals(a, repo.report(id, new Document("ranking_list", 1)).getRankingList().get(0).getUserId());
        assertThrows(ConcurrentModificationException.class, () -> repo.publishGrading(before, report, results));
        ExamRecord stale = repo.attempts(id);
        ExamRecord attempt = repo.attempt(id, a);
        ExamAttemptData changed = StorageModel.copy(attempt.getStudents().get(0).getAttempt());
        changed.setAnswers(ExamAnswers.encoded(new byte[] {42}));
        repo.saveAttempt(attempt, changed);
        assertThrows(ConcurrentModificationException.class, () -> repo.publishGrading(stale, report, results));
        assertEquals(stored.getString("version"), repo.metadata(id).getReportVersion());
    }

    @Test
    void nativeAttemptWritesMergeIndependentStudentsAndProtectAnswerRevisions() {
        ExamRecord first = repo.attempt(id, a), second = repo.attempt(id, b), stale = repo.attempt(id, a);
        ExamAttemptData firstAnswers = StorageModel.copy(first.getStudents().get(0).getAttempt());
        firstAnswers.setAnswers(ExamAnswers.encoded(new byte[] {1}));
        firstAnswers.setAnswersRevision(1L);
        repo.saveAttempt(first, firstAnswers);
        ExamAttemptData secondAnswers = StorageModel.copy(second.getStudents().get(0).getAttempt());
        secondAnswers.setAnswers(ExamAnswers.encoded(new byte[] {2}));
        secondAnswers.setAnswersRevision(1L);
        repo.saveAttempt(second, secondAnswers);
        assertArrayEquals(new byte[] {1}, repo.attempt(id, a).getStudents().get(0).getAttempt().getAnswers().getEncodedAnswers().getData());
        assertArrayEquals(new byte[] {2}, repo.attempt(id, b).getStudents().get(0).getAttempt().getAnswers().getEncodedAnswers().getData());
        assertThrows(ConcurrentModificationException.class, () -> repo.saveAttempt(stale, firstAnswers));
    }

    @Test
    void explicitSettingsWritesUseOneUpdateWithoutReadingOrReplacingMetadata() {
        ImmutableExamMetadata cached = repo.immutableMetadata(id);
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        MongoCollection<Document> collection = spy(original.metadataCollection(AllKindQuiz.IRYSC));
        doReturn(collection).when(storage).metadataCollection(AllKindQuiz.IRYSC);
        doThrow(new AssertionError("settings update reread the document")).when(collection).find(any(Bson.class));
        doThrow(new AssertionError("settings update replaced the document")).when(collection).replaceOne(any(Bson.class), any(Document.class));
        GachesefidApplication.examStorage = storage;
        try {
            repo.updateSettings(id, new Document("title", "updated directly"));
            verify(collection, times(1)).updateOne(any(Bson.class), any(Bson.class));
        } finally { GachesefidApplication.examStorage = original; }
        assertEquals("exam", cached.getTitle());
        assertEquals("updated directly", repo.immutableMetadata(id).getTitle());
    }

    @Test
    void settingsUpdatesPreserveStudentSummariesAndThePublishedReport() {
        ImmutableExamMetadata old = repo.immutableMetadata(id);
        ObjectId added = new ObjectId();
        assertTrue(repo.register(id, added, 0, System.currentTimeMillis()));
        assertTrue(repo.rate(id, a, 4));
        ExamRecord input = repo.attempts(id);
        Map<Object, ExamStudentResultData> results = new LinkedHashMap<>();
        input.getStudents().forEach(student -> results.put(student.getId(), new ExamStudentResultData()));
        ExamReportData report = new ExamReportData();
        report.setReportStatus(ExamReportStatus.READY);
        repo.publishGrading(input, report, results);
        String version = repo.immutableMetadata(id).getReportVersion();
        assertNotEquals(old.getReportVersion(), version);
        List<Document> storedResults = GachesefidApplication.examStorage.results.find(eq("exam_id", id)).into(new ArrayList<>());
        repo.updateSettings(id, new Document("title", "first edit"));
        repo.updateSettings(id, new Document("title", "latest edit"));
        ImmutableExamMetadata saved = repo.immutableMetadata(id);
        assertEquals("latest edit", saved.getTitle());
        assertEquals(3, saved.getRegistered());
        assertEquals(4.0, saved.getRate().doubleValue());
        assertEquals(1, saved.getRateCount());
        assertEquals(version, saved.getReportVersion());
        assertEquals(storedResults, GachesefidApplication.examStorage.results.find(eq("exam_id", id)).into(new ArrayList<>()));
    }

    @Test
    void protectedAndUnknownMetadataFieldsCannotBeChangedOrUnsetBySettings() {
        ImmutableExamMetadata cached = repo.immutableMetadata(id);
        for (String field : List.of("_id", "report_version", "registered", "rate", "rate_count", "created_by", "created_at",
                "students", "registered.value", "unknown_setting")) {
            assertThrows(IllegalArgumentException.class, () -> repo.updateSettings(id, Collections.singletonMap(field, 1)));
            assertThrows(IllegalArgumentException.class, () -> repo.updateSettings(id, Collections.emptyMap(), field));
        }
        assertSame(cached, repo.immutableMetadata(id));
        assertEquals(2, cached.getRegistered());
    }

    @Test
    void explicitUnsetsAndNullValuesKeepTheirMeaningAndMissingExamsAreNotCreated() {
        repo.updateSettings(id, new Document("title", "kept title").append("desc", null).append("duration_sum", 120));
        assertTrue(repo.immutableMetadata(id).hasField("desc"));
        assertNull(repo.immutableMetadata(id).getDescriptionBefore());
        repo.updateSettings(id, new Document("price", 300), "duration_sum");
        ImmutableExamMetadata saved = repo.immutableMetadata(id);
        assertEquals("kept title", saved.getTitle());
        assertEquals(300, saved.getPrice());
        assertFalse(saved.hasField("duration_sum"));
        assertTrue(saved.hasField("desc"));
        ObjectId missing = new ObjectId();
        assertThrows(IllegalArgumentException.class, () -> repo.updateSettings(missing, new Document("title", "must not insert")));
        assertNull(repo.immutableMetadata(missing));
        OpenQuizRepository open = new OpenQuizRepository(ExamCacheFixture.cache());
        ExamMetadata stringExam = new ExamMetadata();
        stringExam.setId(id.toHexString());
        stringExam.setTitle("string id");
        open.create(stringExam);
        open.updateSettings(id.toHexString(), new Document("title", "updated string id"));
        assertEquals("updated string id", open.immutableMetadata(id.toHexString()).getTitle());
        assertEquals("kept title", repo.immutableMetadata(id).getTitle());
    }

    @Test
    void settingsEndpointOnlyWritesSubmittedFieldsAndPreservesItsResponseEnvelope() throws Exception {
        repo.updateSettings(id, new Document("tags", List.of("keep-tag")).append("price", 100));
        String version = repo.immutableMetadata(id).getReportVersion();
        JSONObject response = new JSONObject(ExamController.update(repo, null, id, new JSONObject().put("title", "edited title").put("price", "250").put("topStudentsGiftCoin", 3).put("topStudentsGiftMoney", 500)));
        assertEquals("ok", response.getString("status"));
        assertEquals("edited title", response.getJSONObject("quiz").getString("title"));
        ImmutableExamMetadata saved = repo.immutableMetadata(id);
        assertEquals(250, saved.getPrice());
        assertEquals(3, ((Number) saved.toMap().get("top_students_gift_coin")).intValue());
        assertEquals(500, ((Number) saved.toMap().get("top_students_gift_money")).intValue());
        assertEquals(List.of("keep-tag"), saved.getTags());
        assertEquals(2, saved.getRegistered());
        assertEquals(version, saved.getReportVersion());
    }

    @Test
    void enrollmentExistenceIsScopedByTypeExamAndOriginalBsonIdentities() {
        OpenQuizRepository open = new OpenQuizRepository(ExamCacheFixture.cache());
        assertTrue(repo.isEnrolled(id, a));
        assertTrue(repo.hasEnrollments(a));
        assertFalse(repo.isEnrolled(new ObjectId(), a));
        assertFalse(repo.isEnrolled(id, new ObjectId()));
        assertFalse(repo.hasEnrollments(new ObjectId()));
        assertFalse(open.isEnrolled(id, a));
        assertFalse(open.hasEnrollments(a));
        assertFalse(repo.isEnrolled(id.toHexString(), a.toHexString()));
        assertFalse(repo.hasEnrollments(a.toHexString()));
        GachesefidApplication.examStorage.registrations.insertOne(new Document("exam_type", "open")
                .append("exam_id", id.toHexString()).append("user_id", a.toHexString()));
        assertTrue(open.isEnrolled(id.toHexString(), a.toHexString()));
        assertTrue(open.hasEnrollments(a.toHexString()));
        assertFalse(open.isEnrolled(id, a));
        assertFalse(repo.isEnrolled(id.toHexString(), a.toHexString()));
    }

    @Test
    void existenceChecksAndMembershipWritesAvoidHydrationAndObserveChangesImmediately() {
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        doThrow(new AssertionError("existence check hydrated an enrollment")).when(storage).readEnrollment(any(), any(), any());
        GachesefidApplication.examStorage = storage;
        try {
            assertTrue(repo.isEnrolled(id, a));
            assertTrue(repo.hasEnrollments(a));
            assertFalse(repo.register(id, a, 0, System.currentTimeMillis()));
            assertTrue(repo.rate(id, a, 4));
            assertTrue(repo.removeStudent(id, a));
            assertFalse(repo.isEnrolled(id, a));
            assertFalse(repo.hasEnrollments(a));
            assertFalse(repo.rate(id, a, 4));
            assertFalse(repo.removeStudent(id, a));
            assertTrue(repo.register(id, a, 0, System.currentTimeMillis()));
            assertTrue(repo.isEnrolled(id, a));
            assertTrue(repo.hasEnrollments(a));
            verify(storage, never()).readEnrollment(any(), any(), any());
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void batchMetadataReadsShareSingleIdEntriesAndQueryAllMissesOnce() {
        ObjectId second = new ObjectId();
        ExamMetadata created = new ExamMetadata();
        created.setId(second);
        created.setTitle("second exam");
        created.setDuration(17);
        repo.create(created);
        ImmutableExamMetadata warm = repo.immutableMetadata(id);
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        MongoCollection<Document> collection = spy(original.metadataCollection(AllKindQuiz.IRYSC));
        doReturn(collection).when(storage).metadataCollection(AllKindQuiz.IRYSC);
        GachesefidApplication.examStorage = storage;
        try {
            List<ImmutableExamMetadata> first = repo.immutableMetadataByIds(Arrays.asList(second, id, second));
            assertEquals(2, first.size());
            assertEquals(second, first.get(0).getId());
            assertEquals(17, first.get(0).getDuration());
            assertSame(warm, first.get(1));
            assertSame(first.get(0), repo.immutableMetadata(second));
            assertSame(first.get(0), repo.immutableMetadataByIds(List.of(second)).get(0));
            verify(storage).findExamMetadataByIds(Mockito.eq(AllKindQuiz.IRYSC), Mockito.eq(new LinkedHashSet<>(List.of(second))));
            verify(collection, times(1)).find(any(Bson.class));
            verify(storage, never()).findExamMetadata(any(), any());
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void coldBatchReadsLoadCompleteMetadataInOneQueryAndProtectTheSharedCache() {
        ExamQuestions questions = new ExamQuestions();
        questions.setIds(List.of(a));
        questions.setAnswers(new Binary(new byte[] {1, 2}));
        repo.updateSettings(id, new Document("questions", questions.toMap()).append("price", 1500));
        ObjectId missing = new ObjectId();
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        GachesefidApplication.examStorage = storage;
        try {
            List<ImmutableExamMetadata> values = repo.immutableMetadataByIds(Arrays.asList(id, missing, id));
            assertEquals(1, values.size());
            ImmutableExamMetadata cached = values.get(0);
            assertEquals(1500, cached.getPrice());
            assertArrayEquals(new byte[] {1, 2}, ((Binary) cached.getQuestions().getAnswers()).getData());
            assertThrows(UnsupportedOperationException.class, () -> cached.getQuestions().getIds().clear());
            assertSame(cached, repo.immutableMetadata(id));
            assertNull(repo.immutableMetadata(missing));
            assertTrue(repo.immutableMetadataByIds(List.of(missing)).isEmpty());
            assertTrue(repo.immutableMetadataByIds(Collections.emptyList()).isEmpty());
            verify(storage, times(1)).findExamMetadataByIds(any(), any());
            verify(storage, never()).findExamMetadata(any(), any());
            ExamMetadata inserted = new ExamMetadata();
            inserted.setId(missing);
            inserted.setTitle("created after a cached miss");
            repo.create(inserted);
            assertEquals("created after a cached miss", repo.immutableMetadataByIds(List.of(missing)).get(0).getTitle());
            verify(storage, times(2)).findExamMetadataByIds(any(), any());
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void batchMetadataKeepsExamTypesAndStringBsonIdentitiesSeparate() {
        OpenQuizRepository open = new OpenQuizRepository(ExamCacheFixture.cache());
        ExamMetadata bson = new ExamMetadata();
        bson.setId(id);
        bson.setTitle("open BSON id");
        open.create(bson);
        ExamMetadata string = new ExamMetadata();
        string.setId(id.toHexString());
        string.setTitle("open string id");
        open.create(string);
        List<ImmutableExamMetadata> values = open.immutableMetadataByIds(Arrays.asList(id.toHexString(), id));
        assertEquals(id.toHexString(), values.get(0).getId());
        assertEquals("open string id", values.get(0).getTitle());
        assertEquals(id, values.get(1).getId());
        assertEquals("open BSON id", values.get(1).getTitle());
        assertEquals("exam", repo.immutableMetadataByIds(List.of(id)).get(0).getTitle());
        assertSame(values.get(0), open.immutableMetadata(id.toHexString()));
        assertSame(values.get(1), open.immutableMetadata(id));
    }

    @Test
    void editDuringABatchLoadCannotRestoreStaleMetadataAfterEviction() throws Exception {
        repo.clearFromCache(id);
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        CountDownLatch loaded = new CountDownLatch(1), finish = new CountDownLatch(1);
        doAnswer(invocation -> {
            Object values = invocation.callRealMethod();
            loaded.countDown();
            if (!finish.await(5, TimeUnit.SECONDS)) throw new AssertionError("batch was not released");
            return values;
        }).when(storage).findExamMetadataByIds(any(), any());
        GachesefidApplication.examStorage = storage;
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try {
            Future<List<ImmutableExamMetadata>> pending = reader.submit(() -> repo.immutableMetadataByIds(List.of(id)));
            assertTrue(loaded.await(5, TimeUnit.SECONDS));
            repo.updateSettings(id, new Document("title", "edited during batch"));
            finish.countDown();
            assertEquals("exam", pending.get(5, TimeUnit.SECONDS).get(0).getTitle());
            assertEquals("edited during batch", repo.immutableMetadata(id).getTitle());
            assertEquals("edited during batch", repo.immutableMetadataByIds(List.of(id)).get(0).getTitle());
        } finally {
            finish.countDown();
            reader.shutdownNow();
            GachesefidApplication.examStorage = original;
        }
    }

    @Test
    void aBatchLargerThanTheCacheStillReturnsAllResultsAndKeepsMemoryBounded() {
        List<Object> ids = new ArrayList<>();
        List<Document> rows = new ArrayList<>();
        for (int i = 0; i < 520; i++) {
            ObjectId exam = new ObjectId();
            ids.add(exam);
            rows.add(new Document("_id", exam).append("title", "batch " + i));
        }
        GachesefidApplication.examStorage.metadataCollection(AllKindQuiz.IRYSC).insertMany(rows);
        List<ImmutableExamMetadata> result = repo.immutableMetadataByIds(ids);
        assertEquals(520, result.size());
        for (int i = 0; i < ids.size(); i++) assertEquals(ids.get(i), result.get(i).getId());
        assertTrue(ExamCacheFixture.metadataCache().getNativeCache().size() <= 512);
        assertSame(result.get(result.size() - 1), repo.immutableMetadata(ids.get(ids.size() - 1)));
    }

    @Test
    void batchMetadataDoesNotAcquireExamLocksAndPreservesFieldPresence() throws Exception {
        repo.updateSettings(id, Collections.singletonMap("start", null));
        repo.clearFromCache(id);
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try {
            synchronized (GachesefidApplication.examStorage.lock(id)) {
                ImmutableExamMetadata first = reader.submit(() -> repo.immutableMetadataByIds(List.of(id))).get(3, TimeUnit.SECONDS).get(0);
                assertTrue(first.hasField("start"));
                assertNull(first.getStart());
                assertFalse(first.hasField("duration"));
                assertSame(first, reader.submit(() -> repo.immutableMetadata(id)).get(3, TimeUnit.SECONDS));
            }
        } finally { reader.shutdownNow(); }
    }

    @Test
    void immutableMetadataReusesTheCachedInstanceWithoutAcquiringAnExamLock() throws Exception {
        repo.clearFromCache(id);
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try {
            synchronized (GachesefidApplication.examStorage.lock(id)) {
                // Exercise both the cache miss and the hit while another thread owns the exam lock.
                ImmutableExamMetadata first = reader.submit(() -> repo.immutableMetadata(id)).get(3, TimeUnit.SECONDS);
                ImmutableExamMetadata second = reader.submit(() -> repo.immutableMetadata(id)).get(3, TimeUnit.SECONDS);
                assertSame(first, second);
                assertEquals("exam", first.getTitle());
            }
        } finally { reader.shutdownNow(); }
    }

    @Test
    @SuppressWarnings("unchecked")
    void immutableMetadataProtectsNestedCollectionsBinaryValuesAndEditCopies() {
        ExamQuestions questions = new ExamQuestions();
        questions.setIds(new ArrayList<>(List.of(a)));
        questions.setSubjects(new ArrayList<>(List.of(b)));
        questions.setMarks(new ArrayList<>(List.of(3)));
        questions.setAnswers(new Binary(new byte[] {1, 2}));
        ExamCorrector corrector = new ExamCorrector();
        corrector.setId(new ObjectId());
        corrector.setUserId(a);
        corrector.setStudents(new ArrayList<>(List.of(b)));
        corrector.setQuestions(new ArrayList<>(List.of(a)));
        repo.updateSettings(id, new Document("tags", List.of("tag")).append("questions", questions.toMap())
                .append("correctors", List.of(corrector.toMap())).append("logs", new Document("files", List.of(new Binary(new byte[] {3})))));
        ImmutableExamMetadata cached = repo.immutableMetadata(id);
        assertSame(cached, repo.immutableMetadata(id));
        assertThrows(UnsupportedOperationException.class, () -> cached.getTags().add("local"));
        assertThrows(UnsupportedOperationException.class, () -> cached.getQuestions().getIds().clear());
        assertThrows(UnsupportedOperationException.class, () -> cached.getQuestions().getSubjects().clear());
        assertThrows(UnsupportedOperationException.class, () -> cached.getQuestions().getMarks().set(0, 9));
        assertThrows(UnsupportedOperationException.class, () -> cached.getCorrectors().clear());
        assertThrows(UnsupportedOperationException.class, () -> cached.getCorrectors().get(0).getStudents().clear());
        assertThrows(UnsupportedOperationException.class, () -> cached.getCorrectors().get(0).getQuestions().clear());
        ((Binary) cached.getQuestions().getAnswers()).getData()[0] = 9;
        assertArrayEquals(new byte[] {1, 2}, ((Binary) cached.getQuestions().getAnswers()).getData());
        Map<String, Object> logs = (Map<String, Object>) cached.getLogs();
        ((Binary) ((List<?>) logs.get("files")).get(0)).getData()[0] = 9;
        Map<String, Object> unchanged = (Map<String, Object>) cached.getLogs();
        assertArrayEquals(new byte[] {3}, ((Binary) ((List<?>) unchanged.get("files")).get(0)).getData());
        ExamMetadata edit = cached.mutableCopy();
        edit.getTags().clear();
        edit.getCorrectors().get(0).getStudents().clear();
        ((Binary) edit.getQuestions().getAnswers()).getData()[0] = 9;
        assertEquals(List.of("tag"), cached.getTags());
        assertEquals(List.of(b), cached.getCorrectors().get(0).getStudents());
        assertArrayEquals(new byte[] {1, 2}, ((Binary) cached.getQuestions().getAnswers()).getData());
    }

    @Test
    void examSettingEditsInvalidateTheSharedMetadataAndInvoiceReadsUseTheImmutableApi() throws Exception {
        ImmutableExamMetadata old = repo.immutableMetadata(id);
        JSONObject response = new JSONObject(ExamController.toggleVisibility(repo, null, id));
        assertEquals("ok", response.getString("status"));
        ImmutableExamMetadata edited = repo.immutableMetadata(id);
        assertNotSame(old, edited);
        assertEquals("exam", old.getTitle());
        assertNull(old.getVisibility());
        assertTrue(edited.getVisibility());
        IRYSCQuizRepository original = GachesefidApplication.iryscQuizRepository;
        IRYSCQuizRepository readOnly = spy(repo);
        doThrow(new AssertionError("invoice requested an editable metadata copy")).when(readOnly).metadata(id);
        GachesefidApplication.iryscQuizRepository = readOnly;
        try {
            StringBuilder description = new StringBuilder();
            TransactionController.fetchQuizInvoice(description, new Document("products", id));
            assertTrue(description.toString().contains("exam"));
            verify(readOnly).immutableMetadata(id);
        } finally { GachesefidApplication.iryscQuizRepository = original; }
    }

    @Test
    void immutableMetadataPreservesStringIdsAndDoesNotCollideWithObjectIds() {
        OpenQuizRepository open = new OpenQuizRepository(ExamCacheFixture.cache());
        ExamMetadata objectIdExam = new ExamMetadata();
        objectIdExam.setId(id);
        objectIdExam.setTitle("BSON identifier");
        open.create(objectIdExam);
        ExamMetadata stringIdExam = new ExamMetadata();
        stringIdExam.setId(id.toHexString());
        stringIdExam.setTitle("string identifier");
        open.create(stringIdExam);
        assertEquals(id, open.immutableMetadata(id).getId());
        assertEquals("BSON identifier", open.immutableMetadata(id).getTitle());
        assertEquals(id.toHexString(), open.immutableMetadata(id.toHexString()).getId());
        assertEquals("string identifier", open.immutableMetadata(id.toHexString()).getTitle());
        assertNotSame(open.immutableMetadata(id), open.immutableMetadata(id.toHexString()));
    }

    @Test
    void annotationCacheReturnsIndependentMetadataAndInvalidatesAfterWrites() {
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        GachesefidApplication.examStorage = storage;
        repo.clearFromCache(id);
        try {
            ExamMetadata first = repo.metadata(id);
            first.setTitle("local-only");
            assertEquals("exam", repo.metadata(id).getTitle());
            verify(storage, times(1)).findExamMetadata(AllKindQuiz.IRYSC, id);
            repo.updateSettings(id, new Document("title", "stored").append("tags", List.of("new-tag")));
            ExamMetadata read = repo.metadata(id);
            read.getTags().add("local-tag");
            assertEquals(List.of("new-tag"), repo.metadata(id).getTags());
            assertEquals("stored", repo.metadata(id).getTitle());
            assertTrue(repo.tags().contains("new-tag"));
            assertThrows(UnsupportedOperationException.class, () -> repo.tags().add("invalid"));
            repo.updateSettings(id, new Document("tags", List.of("replacement-tag")));
            assertTrue(repo.tags().contains("replacement-tag"));
            assertFalse(repo.tags().contains("new-tag"));
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void cachedBinaryAnswersAndListsCannotBeModifiedThroughARead() {
        ExamQuestions questions = new ExamQuestions();
        questions.setAnswers(new Binary(new byte[] {1, 2}));
        questions.setIds(new ArrayList<>(List.of(a)));
        repo.updateSettings(id, new Document("questions", questions.toMap()));
        ExamMetadata local = repo.metadata(id);
        ((Binary) local.getQuestions().getAnswers()).getData()[0] = 9;
        local.getQuestions().getIds().clear();
        assertArrayEquals(new byte[] {1, 2}, ((Binary) repo.metadata(id).getQuestions().getAnswers()).getData());
        assertEquals(List.of(a), repo.metadata(id).getQuestions().getIds());
    }

    @Test
    void metadataCachesAreScopedByExamTypeAndInvalidateCountsRatingsAndDeletion() {
        OpenQuizRepository open = new OpenQuizRepository(ExamCacheFixture.cache());
        ExamMetadata metadata = new ExamMetadata();
        metadata.setId(id);
        metadata.setTitle("open exam with the same id");
        open.create(metadata);
        assertEquals("exam", repo.metadata(id).getTitle());
        assertEquals("open exam with the same id", open.metadata(id).getTitle());
        assertEquals(2, repo.metadata(id).getRegistered());
        ObjectId newUser = new ObjectId();
        assertTrue(repo.register(id, newUser, 0, System.currentTimeMillis()));
        assertEquals(3, repo.metadata(id).getRegistered());
        assertTrue(repo.rate(id, newUser, 4));
        assertEquals(4.0, repo.metadata(id).getRate().doubleValue());
        assertTrue(repo.removeStudent(id, newUser));
        assertEquals(2, repo.metadata(id).getRegistered());
        assertEquals(0, repo.metadata(id).getRateCount());
        assertTrue(repo.delete(repo.metadata(id), false));
        assertNull(repo.metadata(id));
        assertEquals("open exam with the same id", open.metadata(id).getTitle());
    }

    @Test
    void metadataCacheIsInvalidatedWhenMongoWritesButAcknowledgementFails() {
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        repo.immutableMetadata(id);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new MongoException("write acknowledgement lost");
        }).when(storage).updateMetadataFields(Mockito.eq(AllKindQuiz.IRYSC), Mockito.eq(id), anyMap(), anyCollection());
        GachesefidApplication.examStorage = storage;
        try {
            assertThrows(MongoException.class, () -> repo.updateSettings(id, new Document("title", "written before timeout")));
            assertEquals("written before timeout", repo.metadata(id).getTitle());
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void pdfConfigurationUsesCachedMetadataWithoutLoadingAnyStudentAnswers() throws Exception {

        ExamQuestions questions = new ExamQuestions();
        questions.setChoicesCounts(List.of(4, 4));
        repo.updateSettings(id, new Document("pdf_quiz", true).append("q_no", 2).append("questions", questions.toMap()));
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        doThrow(new AssertionError("PDF configuration loaded student data")).when(storage).readExam(any(), any());
        doThrow(new AssertionError("PDF configuration loaded attempts")).when(storage).readAttempts(any(), any(), any());
        GachesefidApplication.examStorage = storage;
        try {
            assertEquals("ok", new JSONObject(ExamPdfController.getPDFQuizQuestions(repo, id, null)).getString("status"));
            assertEquals("ok", new JSONObject(ExamPdfController.setPDFQuizAnswerSheet(repo, id, null, new JSONArray(List.of(2, 3)))).getString("status"));
            JSONObject info = new JSONObject(ExamPdfController.getPDFQuizInfo(repo, id, null)).getJSONObject("data");
            assertEquals(2, info.getJSONArray("answers").getInt(0));
            assertEquals(3, info.getJSONArray("answers").getInt(1));
            assertEquals(2, new JSONObject(ExamPdfController.getPDFQuizAnswerSheet(repo, id)).getJSONArray("data").length());
            assertNull(repo.metadata(id).getQuestions().getMarks());
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void creationWithALostAcknowledgementAlsoInvalidatesTheCachedMiss() {
        ObjectId created = new ObjectId();
        assertNull(repo.metadata(created));
        ExamMetadata metadata = new ExamMetadata();
        metadata.setId(created);
        metadata.setTitle("created before timeout");
        ExamStorage original = GachesefidApplication.examStorage;
        ExamStorage storage = spy(original);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new MongoException("insert acknowledgement lost");
        }).when(storage).insertMetadata(Mockito.eq(AllKindQuiz.IRYSC), any(ExamMetadata.class));
        GachesefidApplication.examStorage = storage;
        try {
            assertThrows(MongoException.class, () -> repo.create(metadata));
            assertEquals("created before timeout", repo.metadata(created).getTitle());
        } finally { GachesefidApplication.examStorage = original; }
    }

    @Test
    void creationInvalidatesAnEarlierCachedMiss() {
        ObjectId created = new ObjectId();
        assertNull(repo.metadata(created));
        ExamMetadata metadata = new ExamMetadata();
        metadata.setId(created);
        metadata.setTitle("new exam");
        repo.create(metadata);
        assertEquals("new exam", repo.metadata(created).getTitle());
    }

    @Test
    void registeredSummariesContainOnlyTheRequestedStudentsAndCardFields() {
        Document exam = repo.findById(id);
        exam.put("questions", new Document("_ids", List.of(new ObjectId())).append("answers", new Binary(new byte[10000])));
        exam.put("question_stat", List.of(new Binary(new byte[10000])));
        exam.put("report_status", "ready");
        student(exam, 0).put("rate", 4);
        student(exam, 0).put("start_at", 123L);
        repo.replaceOne(id, exam);
        List<Document> summaries = repo.findRegisteredSummaries(List.of(a), new Document());
        assertEquals(1, summaries.size());
        Document summary = summaries.get(0);
        assertEquals(id, summary.get("_id"));
        assertEquals("ready", summary.getString("report_status"));
        assertFalse(summary.containsKey("question_stat"));
        assertFalse(summary.get("questions", Document.class).containsKey("answers"));
        assertEquals(1, summary.getList("students", Document.class).size());
        assertEquals(a, student(summary, 0).get("_id"));
        assertEquals(123L, student(summary, 0).getLong("start_at"));
        assertEquals(4, student(summary, 0).get("rate"));
        assertFalse(student(summary, 0).containsKey("answers"));
        assertTrue(repo.findRegisteredSummaries(List.of(a), eq("title", "another")).isEmpty());
    }

    @Test
    void reportAndAnswerSheetReadersSelectOneStudentAndThePublishedGeneration() {
        Document exam = repo.findById(id);
        exam.put("questions", new Document("answers", new Binary(new byte[10000])));
        exam.put("question_stat", List.of(new Binary(new byte[] {1})));
        exam.put("general_stat", new Document("lessons", List.of(new Document("avg", 80))));
        exam.put("ranking_list", List.of(new Document("user_id", a).append("stat", new Binary(new byte[] {1})),
            new Document("user_id", b).append("stat", new Binary(new byte[] {2}))));
        student(exam, 0).put("lessons", List.of(new Document("score", 80)));
        repo.replaceOne(id, exam);
        ExamRecord report = repo.studentReport(id, a);
        assertEquals(1, report.getStudents().size());
        assertEquals(80, report.getStudents().get(0).getResult().getLessons().get(0).getScore());
        assertNull(report.getStudents().get(0).getAttempt().getAnswers());
        assertNull(report.getReport().getQuestionStat());
        assertNull(report.getMetadata().getQuestions().getAnswers());
        assertEquals(1, report.getReport().getRankingList().size());
        assertEquals(a, report.getReport().getRankingList().get(0).getUserId());
        ExamRecord answerSheet = repo.answerSheet(id, a);
        assertEquals(1, answerSheet.getStudents().size());
        assertEquals(answerBytes("oldA"), answerSheet.getStudents().get(0).getAttempt().getAnswers().getEncodedAnswers());
        assertNull(answerSheet.getStudents().get(0).getResult().getLessons());
        assertNull(answerSheet.getReport().getRankingList());
        assertNotNull(answerSheet.getReport().getQuestionStat());
    }

    @Test
    void participantPagesAreBoundedStableFilteredAndDoNotContainAnswerPayloads() throws Exception {
        var users = GachesefidApplication.mongoDatabase.getCollection("user");
        users.insertOne(new Document("_id", a).append("first_name", "A").append("rank", 0));
        users.insertOne(new Document("_id", b).append("first_name", "B").append("rank", 0));
        for (int i = 0; i < 23; i++) {
            ObjectId user = new ObjectId();
            users.insertOne(new Document("_id", user).append("first_name", "student").append("rank", 0));
            GachesefidApplication.examStorage.registrations.insertOne(new Document("exam_type", "irysc").append("exam_id", id)
                .append("user_id", user).append("paid", i));
        }
        GachesefidApplication.examStorage.feedback.insertOne(new Document("exam_type", "irysc").append("exam_id", id)
            .append("user_id", a).append("kind", "rating").append("rate", 5));
        JSONObject first = new JSONObject(QuizController.getParticipantPage(repo, id, null, null, null, null, null, null, 1, 20)).getJSONObject("data");
        JSONObject second = new JSONObject(QuizController.getParticipantPage(repo, id, null, null, null, null, null, null, 2, 20)).getJSONObject("data");
        assertEquals(25, first.getLong("total"));
        assertEquals(25, first.getLong("registered"));
        assertEquals(20, first.getJSONArray("rows").length());
        assertEquals(5, second.getJSONArray("rows").length());
        assertTrue(first.getBoolean("hasNextPage"));
        assertFalse(second.getBoolean("hasNextPage"));
        Set<String> ids = new HashSet<>();
        for (JSONObject page : List.of(first, second))
            for (int i = 0; i < page.getJSONArray("rows").length(); i++) {
                JSONObject row = page.getJSONArray("rows").getJSONObject(i);
                assertTrue(ids.add(row.getString("id")));
                assertFalse(row.has("answers"));
            }
        JSONObject rated = new JSONObject(QuizController.getParticipantPage(repo, id, null, null, null, null, null, true, 1, 20)).getJSONObject("data");
        assertEquals(1, rated.getLong("total"));
        assertEquals(25, rated.getLong("registered"));
        assertEquals(a.toString(), rated.getJSONArray("rows").getJSONObject(0).getString("id"));
        assertEquals("nok", new JSONObject(QuizController.getParticipantPage(repo, id, null, null, null, null, null, null, 0, 20)).getString("status"));
        assertEquals("nok", new JSONObject(QuizController.getParticipantPage(repo, id, null, null, null, null, null, null, 1, 20)).getString("status"));
    }

    @Test
    void pdfAnswerSheetsUseListKeysAndKeepUnansweredQuestions() throws Exception {
        ExamQuestions questions = new ExamQuestions();
        questions.setAnswers(List.of(2, 3));
        questions.setMarks(List.of(1, 2));
        questions.setChoicesCounts(List.of(4, 4));
        repo.updateSettings(id, new Document("pdf_quiz", true).append("q_no", 2).append("questions", questions.toMap()));
        ExamRecord attempt = repo.attempt(id, a);
        ExamAttemptData changed = StorageModel.copy(attempt.getStudents().get(0).getAttempt());
        changed.setAnswers(ExamAnswers.encoded(new byte[0]));
        repo.saveAttempt(attempt, changed);
        UserRepository previous = GachesefidApplication.userRepository;
        UserRepository users = mock(UserRepository.class);
        when(users.findById(a)).thenReturn(new Document("_id", a).append("first_name", "A").append("rank", 0));
        GachesefidApplication.userRepository = users;
        try {
            JSONObject data = new JSONObject(ExamAnswerSheetController.getQuizAnswerSheets(repo, null, id, a)).getJSONObject("data");
            assertEquals(2, data.getJSONArray("answers").length());
            assertEquals(3, data.getJSONArray("answers").getJSONObject(1).getInt("answer"));
            JSONArray submitted = data.getJSONArray("students").getJSONObject(0).getJSONArray("answers");
            assertEquals(2, submitted.length());
            assertEquals("", submitted.getString(1));
            JSONArray own = new JSONObject(ExamAnswerSheetController.getStudentAnswerSheet(repo, null, id, a)).getJSONArray("data");
            assertEquals(2, own.length());
            assertEquals("", own.getJSONObject(1).getString("studentAns"));
        } finally { GachesefidApplication.userRepository = previous; }
    }

    @Test
    void individualAnswerSheetsAndRegularQuestionsAvoidFullExamReads() throws Exception {
        Document exam = repo.findById(id);
        exam.put("questions", new Document("_ids", Collections.emptyList()).append("marks", Collections.emptyList())
            .append("answers", new Binary(new byte[0])));
        student(exam, 0).put("answers", new Binary(new byte[0]));
        repo.replaceOne(id, exam);
        IRYSCQuizRepository scoped = spy(repo);
        doThrow(new AssertionError("endpoint rebuilt the full exam")).when(scoped).findById(id);
        UserRepository previous = GachesefidApplication.userRepository;
        UserRepository users = mock(UserRepository.class);
        when(users.findById(a)).thenReturn(new Document("_id", a).append("first_name", "A").append("rank", 0));
        GachesefidApplication.userRepository = users;
        try {
            JSONObject data = new JSONObject(ExamAnswerSheetController.getQuizAnswerSheets(scoped, null, id, a)).getJSONObject("data");
            assertEquals(1, data.getJSONArray("students").length());
            assertEquals(a.toString(), data.getJSONArray("students").getJSONObject(0).getJSONObject("student").getString("id"));
            assertEquals(0, new JSONObject(ExamController.fetchQuestions(scoped, null, id)).getJSONArray("data").length());
            verify(scoped).attempt(id, a);
        } finally { GachesefidApplication.userRepository = previous; }
    }

    @Test
    void purchaseChartsAndEssayParticipantFlagsDoNotNeedAnswerPayloads() throws Exception {
        Document exam = repo.findById(id);
        exam.put("mode", "tashrihi");
        for (int i = 0; i < 2; i++) {
            student(exam, i).put("register_at", 123L + i);
            student(exam, i).put("paid", 100 + i);
            student(exam, i).put("answers", i == 0 ? List.of(new Document("question_id", new ObjectId()).append("answer", "essay")) : Collections.emptyList());
        }
        repo.replaceOne(id, exam);
        var users = GachesefidApplication.mongoDatabase.getCollection("user");
        users.insertOne(new Document("_id", a).append("first_name", "A").append("rank", 0));
        users.insertOne(new Document("_id", b).append("first_name", "B").append("rank", 0));
        JSONObject page = new JSONObject(QuizController.getParticipantPage(repo, id, a, null, null, null, null, null, 1, 20)).getJSONObject("data");
        assertTrue(page.getJSONArray("rows").getJSONObject(0).getBoolean("hasAcceptedAnswerSheet"));
        assertFalse(page.getJSONArray("rows").getJSONObject(0).has("answers"));
        List<ExamPurchase> purchases = repo.purchases(id);
        assertEquals(2, purchases.size());
        assertNotNull(purchases.get(0).getPaid());
        assertNotNull(purchases.get(0).getRegisteredAt());
        JSONArray chart = new JSONObject(QuizController.getParticipantPurchases(repo, null, id)).getJSONArray("data");
        assertEquals(2, chart.length());
        assertEquals(2, chart.getJSONObject(0).length());
        assertTrue(chart.getJSONObject(0).has("paid"));
        assertTrue(chart.getJSONObject(0).has("registerAt"));
        assertEquals("nok", new JSONObject(QuizController.getParticipantPurchases(repo, new ObjectId(), id)).getString("status"));
    }

    @Test
    void staleLaunchDoesNotEraseAnswers() {
        Document launch = repo.findById(id),
            save = repo.findById(id);
        student(save, 0).put("answers", answerBytes("newA"));
        repo.replaceOne(id, save);
        student(launch, 1).put("start_at", 42L);
        repo.replaceOne(id, launch);
        assertEquals(answerBytes("newA"), student(repo.findById(id), 0).get("answers"));
    }

    @Test
    void staleSameStudentSaveConflicts() {
        Document x = repo.findById(id),
            y = repo.findById(id);
        student(x, 0).put("answers", answerBytes("newA"));
        student(y, 0).put("answers", answerBytes("staleA"));
        repo.replaceOne(id, x);
        assertThrows(ConcurrentModificationException.class, () -> repo.replaceOne(id, y));
    }

    @Test
    void registrationCannotEraseConcurrentSave() {
        Document register = repo.findById(id),
            save = repo.findById(id);
        register.getList("students", Document.class).add(new Document("_id", new ObjectId()));
        student(save, 0).put("answers", answerBytes("newA"));
        repo.replaceOne(id, save);
        repo.replaceOne(id, register);
        assertEquals(3, repo.findById(id).getList("students", Document.class).size());
        assertEquals(answerBytes("newA"), student(repo.findById(id), 0).get("answers"));
    }

    @Test
    void staleGradeCannotPublish() {
        Document grade = repo.findById(id),
            save = repo.findById(id);
        student(save, 0).put("answers", answerBytes("newA"));
        repo.replaceOne(id, save);
        grade.put("report_status", "ready");
        assertThrows(ConcurrentModificationException.class, () -> repo.replaceOne(id, grade));
    }

    @Test
    void snapshotsAreIndependentAndBinaryRoundTrips() {
        Document x = repo.findById(id);
        student(x, 0).put("answers", new byte[] { 0, 65, -1 });
        repo.replaceOne(id, x);
        Document y = repo.findById(id),
            z = repo.findById(id);
        student(y, 0).put("finish_at", 42L);
        repo.replaceOne(id, y);
        assertFalse(student(z, 0).containsKey("finish_at"));
        assertArrayEquals(
            new byte[] { 0, 65, -1 },
            student(repo.findById(id), 0).get("answers", Binary.class).getData()
        );
    }

    @Test
    void controllerRejectsStaleBatchAndAcknowledgesDuplicateAfterExpiry() throws Exception {
        Document exam = repo.findById(id);
        exam.put("visibility", true);
        exam.put("duration", 60);
        exam.put("start", System.currentTimeMillis() - 1000);
        exam.put("end", System.currentTimeMillis() + 3600000);
        exam.put("questions", new Document("answers", new Binary(new byte[] { 0, 65, 66, -1 })));
        student(exam, 0).put("answers", new Binary(new byte[0]));
        repo.replaceOne(id, exam);
        org.json.JSONArray answers = new org.json.JSONArray("[1,2]");
        JSONObject submission = new JSONObject().put("baseRevision", 0).put("requestId", "one");
        JSONObject saved = new JSONObject(
            ExamAttemptController.storeAnswers(repo, id, a, answers, submission)
        );
        assertTrue(saved.getBoolean("saved"));
        assertEquals(1, saved.getLong("revision"));
        Object committedAnswers = student(repo.findById(id), 0).get("answers");
        JSONObject reusedId = new JSONObject(
            ExamAttemptController.storeAnswers(
                repo, id, a, new JSONArray("[3,4]"), submission
            )
        );
        assertTrue(reusedId.getBoolean("saved"));
        assertEquals(1, reusedId.getLong("revision"));
        assertEquals(committedAnswers, student(repo.findById(id), 0).get("answers"));
        JSONObject stale = new JSONObject(
            ExamAttemptController.storeAnswers(
                repo,
                id,
                a,
                new org.json.JSONArray("[3,4]"),
                new JSONObject().put("baseRevision", 0).put("requestId", "two")
            )
        );
        assertEquals("CONFLICT", stale.getString("code"));
        repo.updateOne(id, new Document("$set", new Document("end", System.currentTimeMillis() - 600000)));
        JSONObject duplicate = new JSONObject(
            ExamAttemptController.storeAnswers(repo, id, a, answers, submission)
        );
        assertTrue(duplicate.getBoolean("saved"));
        assertEquals(1, duplicate.getLong("revision"));
    }

    @Test
    void transactionPagesAreBoundedStableAndOwned() throws Exception {
        GachesefidApplication.transactionRepository = new TransactionRepository();
        for (int n = 0; n < 23; n++) {
            Document tx = new Document("_id", new ObjectId())
                .append("user_id", a)
                .append("status", "success")
                .append("section", OffCodeSections.GACH_EXAM.getName())
                .append("products", new ArrayList<>())
                .append("created_at", 1000L)
                .append("amount", n);
            GachesefidApplication.transactionRepository.insertOne(tx);
        }
        GachesefidApplication.transactionRepository.insertOne(new Document("user_id", b).append("status", "success"));
        JSONObject first = new JSONObject(PayPing.myTransactions(a, 1)).getJSONObject("data");
        JSONObject second = new JSONObject(PayPing.myTransactions(a, 2)).getJSONObject("data");
        assertEquals(20, first.getJSONArray("rows").length());
        assertEquals(3, second.getJSONArray("rows").length());
        assertEquals(23, first.getLong("total"));
        assertTrue(first.getBoolean("hasNextPage"));
        assertFalse(second.getBoolean("hasNextPage"));
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < 20; n++) assertTrue(ids.add(first.getJSONArray("rows").getJSONObject(n).getString("id")));
        for (int n = 0; n < 3; n++) assertTrue(ids.add(second.getJSONArray("rows").getJSONObject(n).getString("id")));
        assertEquals("nok", new JSONObject(PayPing.myTransactions(a, 0)).getString("status"));
    }

    @Test
    void psychologyObjectIdsAndBatchedCommentReferences() throws Exception {
        GachesefidApplication.psychologyExamRepository = new PsychologyExamRepository();
        GachesefidApplication.psychologyExamRepository.insertOne(
            new Document("_id", new ObjectId()).append("code", "example").append("title", "Example")
        );
        List<Document> comments = new ArrayList<>();
        ObjectId ref = GachesefidApplication.psychologyExamRepository.findByCode("example").getObjectId("_id");
        for (int n = 0; n < 20; n++) comments.add(new Document("section", "psychology").append("ref_id", ref));
        Method method = CommentController.class.getDeclaredMethod("findRefs", List.class);
        method.setAccessible(true);
        Object refs = method.invoke(null, comments);
        Field field = refs.getClass().getDeclaredField("psychology");
        field.setAccessible(true);
        assertEquals("Example", ((Map<?, Document>) field.get(refs)).get(ref).getString("title"));
    }
}
