package irysc.gachesefid.Service.psychology;

import irysc.gachesefid.DB.ExamCacheFixture;
import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.mongodb.client.*;
import irysc.gachesefid.Controllers.Badge.BadgeController;
import irysc.gachesefid.Controllers.CommentController;
import irysc.gachesefid.Controllers.Finance.PayPing;
import irysc.gachesefid.DB.*;
import irysc.gachesefid.Models.Action;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Models.PsychologyExam;
import irysc.gachesefid.Routes.API.PsychologyRoutes;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.servlet.http.HttpServletRequest;
import org.bson.*;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.json.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

@EnabledIfSystemProperty(named = "psychology.integration", matches = "true")
class PsychologyIntegrationTest {

    AnnotationConfigApplicationContext context;
    PsychologyService psychologyService;
    PsychologyCheckout psychologyCheckout;
    CommentController comments;

    MongoClient client;
    ObjectId user;
    MongoDatabase oldDb;
    UserRepository oldUsers;
    TransactionRepository oldTransactions;
    OffcodeRepository oldOffs;
    PointRepository oldPoints;
    UserPointRepository oldUserPoints;
    LevelRepository oldLevels;
    UserLevelRepository oldUserLevels;
    BadgeRepository oldBadges;
    UserBadgeRepository oldUserBadges;

    @BeforeEach
    void setup() throws Exception {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(Paths.get("src/main/resources/application.properties"))) {
            p.load(in);
        }
        client = MongoClients.create(System.getProperty("psychology.test.uri", p.getProperty("custom.mongodb.url")));
        oldDb = mongoDatabase;
        oldUsers = userRepository;
        oldTransactions = transactionRepository;
        oldOffs = offcodeRepository;
        oldPoints = pointRepository;
        oldUserPoints = userPointRepository;
        oldLevels = levelRepository;
        oldUserLevels = userLevelRepository;
        oldBadges = badgeRepository;
        oldUserBadges = userBadgeRepository;
        mongoDatabase = client.getDatabase("psychology_test_" + UUID.randomUUID().toString().replace("-", ""));
        psychologyExamRepository = new PsychologyExamRepository();
        psychologySettingsRepository = new PsychologySettingsRepository();
        psychologyRatingRepository = new PsychologyRatingRepository();
        psychologyMediaRepository = new PsychologyMediaRepository();
        userRepository = new UserRepository();
        transactionRepository = new TransactionRepository();
        offcodeRepository = new OffcodeRepository();
        pointRepository = new PointRepository();
        userPointRepository = new UserPointRepository();
        levelRepository = new LevelRepository();
        userLevelRepository = new UserLevelRepository();
        badgeRepository = new BadgeRepository();
        userBadgeRepository = new UserBadgeRepository();
        Repository.clearCache("point");
        context = new AnnotationConfigApplicationContext(
            PsychologyCachingTestConfig.class,
            PsychologyCache.class,
            PsychologyMedia.class,
            PsychologyLookup.class,
            PsychologyService.class,
            PsychologyInterpretation.class,
            PsychologyCheckout.class,
            CommentController.class
        );
        psychologyService = context.getBean(PsychologyService.class);
        psychologyAttemptRepository = new PsychologyAttemptRepository(
            context.getBean(PsychologyCache.class)::evictPublicExams
        );
        psychologyCheckout = context.getBean(PsychologyCheckout.class);
        comments = context.getBean(CommentController.class);
        user = new ObjectId();
        mongoDatabase.getCollection("user").insertOne(new Document("_id", user).append("money", 1000));
        JSONArray exams = PsychologyFixtures.bundle().getJSONArray("exams");
        for (int i = 0; i < exams.length(); i++) {
            JSONObject e = exams.getJSONObject(i);
            Document d = Document.parse(e.toString());
            d.remove("id");
            d.put("code", e.getString("id"));
            d.put("_id", new ObjectId());
            psychologyExamRepository.insertOne(d);
        }
    }

    @AfterEach
    void cleanup() {
        if (context != null) context.close();
        if (client != null) {
            mongoDatabase.drop();
            client.close();
        }
        mongoDatabase = oldDb;
        userRepository = oldUsers;
        transactionRepository = oldTransactions;
        offcodeRepository = oldOffs;
        pointRepository = oldPoints;
        userPointRepository = oldUserPoints;
        levelRepository = oldLevels;
        userLevelRepository = oldUserLevels;
        badgeRepository = oldBadges;
        userBadgeRepository = oldUserBadges;
        Repository.clearCache("point");
    }

    @Test
    void freeAttemptResumeCompleteOwnershipAndNoRetake() throws Exception {
        JSONObject response = new JSONObject(
            psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject())
        );
        ObjectId key = new ObjectId(response.getJSONObject("data").getString("id"));
        assertEquals("active", psychologyService.owned(key, user).getString("status"));
        psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject());
        assertEquals(1, psychologyAttemptRepository.countDocuments());
        assertEquals(1, mongoDatabase.getCollection("transaction").countDocuments());
        assertThrows(Exception.class, () -> psychologyService.owned(key, new ObjectId()));
        JSONObject answers = new JSONObject();
        for (int i = 1; i <= 28; i++) answers.put(String.valueOf(i), 1);
        JSONObject finished = psychologyService.saveAnswers(key, user, answers, true);
        assertEquals("complete", finished.getString("status"));
        assertEquals(0, finished.getJSONObject("result").getInt("total"));
        psychologyService.saveAnswers(key, user, new JSONObject().put("1", 4), false);
        assertEquals(
            0,
            psychologyService.attemptView(psychologyService.owned(key, user)).getJSONObject("result").getInt("total")
        );
        assertEquals(
            1,
            psychologyService.reports(PsychologyExam.GHQ.getCode(), "complete", "", 0, null, null).getLong("total")
        );
    }

    @Test
    void failedCheckoutRetryUsesAFreshOrderSnapshotAndObjectIdRelations() throws Exception {
        String code = PsychologyExam.GHQ.getCode();
        ObjectId attemptId = new ObjectId();
        psychologyAttemptRepository.insertOne(
            new Document("_id", attemptId)
                .append("exam_code", code)
                .append("user_id", user)
                .append("status", "failed")
                .append("order_id", 7L)
                .append("refId", "stale-reference")
                .append("transaction_id", new ObjectId())
                .append("answers", new Document("1", 4))
                .append("snapshot", new Document("title", "stale"))
        );
        psychologyService.save(code, PsychologyFixtures.settings(new JSONObject().put("price", 500)));
        JSONObject response = new JSONObject(psychologyCheckout.buy(code, user, new JSONObject()));
        assertEquals("active", response.getJSONObject("data").getString("status"));
        Document attempt = psychologyService.owned(attemptId, user);
        assertNotEquals(7L, attempt.getLong("order_id"));
        assertFalse(attempt.containsKey("refId"));
        assertTrue(attempt.get("answers", Document.class).isEmpty());
        assertNotEquals("stale", attempt.get("snapshot", Document.class).getString("title"));
        Document tx = mongoDatabase.getCollection("transaction").find().first();
        assertEquals(attemptId, tx.getObjectId("psychology_attempt"));
        assertEquals(code, tx.getString("exam_code"));
        assertEquals(code, tx.getString("products"));
        assertFalse(tx.containsKey("exam_id"));
        PsychologyCheckout.refund(attemptId, 7L);
        PsychologyCheckout.complete(new Document("psychology_attempt", attemptId).append("order_id", 7L));
        assertEquals(500, userRepository.findById(user).getInteger("money"));
        assertEquals("active", psychologyService.owned(attemptId, user).getString("status"));
        assertEquals(1, psychologyService.mine(user).length());
        assertEquals(attemptId.toHexString(), psychologyService.mine(user).getJSONObject(0).getString("id"));
        assertEquals(0, psychologyService.mine(new ObjectId()).length());
    }

    @Test
    void lookupCachingAlsoCoversInternalCallsAndEvictsUpdatedSettings() throws Exception {
        String code = PsychologyExam.GHQ.getCode();
        psychologyExamRepository = spy(psychologyExamRepository);
        psychologySettingsRepository = spy(psychologySettingsRepository);
        psychologyService.metadata(code, true);
        Document before = psychologyService.setting(code);
        psychologyService.detail(code);
        psychologyService.setting(code);
        verify(psychologyExamRepository, times(1)).findByCode(code);
        verify(psychologySettingsRepository, times(1)).find(any(Bson.class));
        psychologyService.save(code, PsychologyFixtures.settings(new JSONObject().put("price", 321)));
        assertNotSame(before, psychologyService.setting(code));
        assertEquals(321, psychologyService.setting(code).getInteger("price"));
        assertEquals(321, psychologyService.publicExam(code).getInt("price"));
    }

    @Test
    void settingsSanitizeVisibilityDefaultsAndAliases() throws Exception {
        assertEquals(0, psychologyService.metadata(PsychologyExam.GHQ.getCode(), true).getInt("price"));
        assertEquals(18, psychologyService.list(false).length());
        JSONObject q = new JSONObject().put("question", "q").put("answer", "a").put("visibility", false);
        psychologyService.save(
            PsychologyExam.GHQ.getCode(),
            PsychologyFixtures.settings(
                new JSONObject()
                    .put("slug", "general-health")
                    .put("introduction", "<script>alert(1)</script><p>سلام</p>")
                    .put("faq", new JSONArray().put(q))
            )
        );
        assertFalse(
            psychologyService
                .metadata(PsychologyExam.GHQ.getCode(), true)
                .getString("introduction")
                .contains("<script>")
        );
        assertEquals(
            "general-health",
            psychologyService.publicExam(PsychologyExam.GHQ.getCode()).getString("redirect")
        );
        assertEquals(1, psychologyService.publicExam("general-health").getJSONArray("faq").length());
        assertFalse(
            psychologyService.publicExam("general-health").getJSONArray("faq").getJSONObject(0).has("visibility")
        );
        psychologyService.save(
            PsychologyExam.GHQ.getCode(),
            PsychologyFixtures.settings(new JSONObject().put("visibility", false))
        );
        assertEquals(17, psychologyService.list(false).length());
        assertThrows(Exception.class, () -> psychologyService.publicExam("general-health"));
        assertThrows(Exception.class, () ->
            psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject())
        );
    }

    @Test
    void walletAndDiscountAreChargedOnce() throws Exception {
        psychologyService.save(
            PsychologyExam.GHQ.getCode(),
            PsychologyFixtures.settings(new JSONObject().put("price", 500))
        );
        mongoDatabase.getCollection("offcode").insertOne(
            new Document("_id", new ObjectId())
                .append("code", "PSYCH")
                .append("is_public", true)
                .append("students", new ArrayList<>())
                .append("section", "ravan_exam")
                .append("expire_at", System.currentTimeMillis() + 86400000)
                .append("type", "percent")
                .append("amount", 20)
        );
        String out = psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject().put("off", "PSYCH"));
        assertEquals("ok", new JSONObject(out).getString("status"));
        assertEquals(
            600,
            ((Number) mongoDatabase.getCollection("user").find(eq("_id", user)).first().get("money")).intValue()
        );
        Document tx = mongoDatabase.getCollection("transaction").find().first();
        assertEquals(0, tx.getInteger("amount"));
        assertEquals(400, tx.getInteger("account_money"));
        Document attempt = psychologyService.owned(
            psychologyAttemptRepository
                .find(and(eq("exam_code", PsychologyExam.GHQ.getCode()), eq("user_id", user)))
                .first()
                .getObjectId("_id"),
            user
        );
        assertEquals(100, attempt.getInteger("discount"));
        assertEquals(400, attempt.getInteger("wallet"));
        PsychologyCheckout.complete(tx);
        PsychologyCheckout.complete(tx);
        assertEquals(
            600,
            ((Number) mongoDatabase.getCollection("user").find(eq("_id", user)).first().get("money")).intValue()
        );
        assertEquals(
            400,
            psychologyService
                .owned(
                    psychologyAttemptRepository
                        .find(and(eq("exam_code", PsychologyExam.GHQ.getCode()), eq("user_id", user)))
                        .first()
                        .getObjectId("_id"),
                    user
                )
                .getInteger("paid")
        );
    }

    @Test
    void missingRavenAgeAndInvalidAnswersNeverCreateResults() throws Exception {
        psychologyService.save(
            PsychologyExam.CHILD_RAVEN.getCode(),
            PsychologyFixtures.settings(new JSONObject().put("price", 500))
        );
        assertThrows(Exception.class, () ->
            psychologyCheckout.buy(PsychologyExam.CHILD_RAVEN.getCode(), user, new JSONObject())
        );
        assertEquals(0, psychologyAttemptRepository.countDocuments());
        assertEquals(0, mongoDatabase.getCollection("transaction").countDocuments());
        assertEquals(1000, userRepository.findById(user).getInteger("money"));
        ObjectId key = new ObjectId(
            new JSONObject(psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject()))
                .getJSONObject("data")
                .getString("id")
        );
        assertThrows(Exception.class, () ->
            psychologyService.saveAnswers(key, user, new JSONObject().put("1", 9), false)
        );
        assertEquals(0, psychologyService.owned(key, user).get("answers", Document.class).size());
        assertThrows(Exception.class, () ->
            psychologyService.save(
                PsychologyExam.GHQ.getCode(),
                PsychologyFixtures.settings(new JSONObject().put("slug", PsychologyExam.MBTI.getCode()))
            )
        );
    }

    @Test
    void staleCallbacksAndRepeatedRefundsAreHarmless() throws Exception {
        ObjectId key = new ObjectId();
        userRepository.updateOne(eq("_id", user), new Document("$set", new Document("money", 700)));
        psychologyAttemptRepository.insertOne(
            new Document("_id", key)
                .append("exam_code", PsychologyExam.GHQ.getCode())
                .append("user_id", user)
                .append("status", "pending")
                .append("order_id", 7L)
                .append("wallet", 300)
        );
        PsychologyCheckout.refund(key, 8L);
        assertEquals("pending", psychologyService.owned(key, user).getString("status"));
        PsychologyCheckout.refund(key, 7L);
        PsychologyCheckout.refund(key, 7L);
        assertEquals(
            1000,
            ((Number) mongoDatabase.getCollection("user").find(eq("_id", user)).first().get("money")).intValue()
        );
        psychologyAttemptRepository.updateOne(
            eq("_id", key),
            new Document("$set", new Document("status", "pending").append("order_id", 8L))
        );
        Document old = new Document("_id", new ObjectId())
            .append("psychology_attempt", key)
            .append("order_id", 7L)
            .append("status", "success");
        PsychologyCheckout.complete(old);
        assertEquals("pending", psychologyService.owned(key, user).getString("status"));
        old.put("order_id", 8L);
        PsychologyCheckout.complete(old);
        assertEquals("active", psychologyService.owned(key, user).getString("status"));
    }

    @Test
    void successfulGatewayCallbackConsumesDiscountAndRewardsWithoutChargingWalletAgain() throws Exception {
        String code = PsychologyExam.GHQ.getCode();
        ObjectId attemptId = new ObjectId(),
            couponId = new ObjectId();
        userRepository.updateOne(eq("_id", user), new Document("$set", new Document("money", 700)));
        psychologyAttemptRepository.insertOne(
            new Document("_id", attemptId)
                .append("user_id", user)
                .append("exam_code", code)
                .append("status", "pending")
                .append("order_id", 7L)
                .append("wallet", 300)
        );
        mongoDatabase
            .getCollection("offcode")
            .insertOne(new Document("_id", couponId).append("is_public", true).append("students", new ArrayList<>()));
        mongoDatabase
            .getCollection("point")
            .insertOne(new Document("action", Action.BUY_EXAM.getName()).append("point", 10));
        badgeRepository = spy(badgeRepository);
        Document tx = new Document("_id", new ObjectId())
            .append("user_id", user)
            .append("section", OffCodeSections.RAVAN_EXAM.getName())
            .append("products", code)
            .append("exam_code", code)
            .append("psychology_attempt", attemptId)
            .append("order_id", 7L)
            .append("amount", 200)
            .append("account_money", 300)
            .append("off_code", couponId)
            .append("status", "success")
            .append("ref_id", "psychology-success-test");
        transactionRepository.insertOne(tx);
        Document stale = new Document(tx).append("order_id", 6L);
        PsychologyCheckout.complete(stale);
        assertEquals("pending", psychologyService.owned(attemptId, user).getString("status"));
        assertEquals(0, mongoDatabase.getCollection("user_point").countDocuments());
        assertNotNull(PayPing.checkPay(tx.getString("ref_id"), "0", null, null));
        Document attempt = psychologyService.owned(attemptId, user);
        assertEquals("active", attempt.getString("status"));
        assertTrue(attempt.containsKey("completion_effects_at"));
        assertEquals(700, userRepository.findById(user).getInteger("money"));
        assertEquals(
            List.of(user),
            mongoDatabase.getCollection("offcode").find(eq("_id", couponId)).first().getList("students", ObjectId.class)
        );
        Document earned = mongoDatabase.getCollection("user_point").find().first();
        assertEquals(Action.BUY_EXAM.getName(), earned.getString("action"));
        assertEquals(code, earned.getString("ref"));
        assertEquals(10, earned.getInteger("point"));
        assertNotNull(PayPing.checkPay(tx.getString("ref_id"), "0", null, null));
        PsychologyCheckout.complete(tx);
        PsychologyCheckout.refund(attemptId, 7L);
        assertEquals(700, userRepository.findById(user).getInteger("money"));
        assertEquals(1, mongoDatabase.getCollection("user_point").countDocuments());
        assertEquals(10, mongoDatabase.getCollection("user_level").find().first().getInteger("point"));
        verify(badgeRepository, times(1)).find(any(Bson.class), isNull());
    }

    @Test
    void walletOnlyCheckoutCanResumeFailedSuccessEffectsWithoutRepeatingPaymentOrPoints() throws Exception {
        String code = PsychologyExam.GHQ.getCode();
        psychologyService.save(code, PsychologyFixtures.settings(new JSONObject().put("price", 500)));
        mongoDatabase
            .getCollection("point")
            .insertOne(new Document("action", Action.BUY_EXAM.getName()).append("point", 10));
        badgeRepository = spy(badgeRepository);
        doThrow(new IllegalStateException("temporary reward read failure"))
            .doCallRealMethod()
            .when(badgeRepository)
            .find(any(Bson.class), isNull());
        assertThrows(IllegalStateException.class, () -> psychologyCheckout.buy(code, user, new JSONObject()));
        Document pendingEffects = psychologyAttemptRepository.find(eq("user_id", user)).first();
        assertEquals("active", pendingEffects.getString("status"));
        assertFalse(pendingEffects.containsKey("completion_effects_at"));
        assertEquals(500, userRepository.findById(user).getInteger("money"));
        assertEquals(1, mongoDatabase.getCollection("user_point").countDocuments());
        assertEquals(
            "active",
            new JSONObject(psychologyCheckout.buy(code, user, new JSONObject()))
                .getJSONObject("data")
                .getString("status")
        );
        assertTrue(
            psychologyService.owned(pendingEffects.getObjectId("_id"), user).containsKey("completion_effects_at")
        );
        assertEquals(500, userRepository.findById(user).getInteger("money"));
        assertEquals(1, mongoDatabase.getCollection("transaction").countDocuments());
        assertEquals(1, mongoDatabase.getCollection("user_point").countDocuments());
        assertEquals(10, mongoDatabase.getCollection("user_level").find().first().getInteger("point"));
        verify(badgeRepository, times(2)).find(any(Bson.class), isNull());
    }

    @Test
    void examBadgeCountsIncludeOnlyActiveAndCompletedPsychologyEnrollments() throws Exception {
        IRYSCQuizRepository oldIrysc = iryscQuizRepository;
        OpenQuizRepository oldOpen = openQuizRepository;
        EscapeQuizRepository oldEscape = escapeQuizRepository;
        OnlineStandQuizRepository oldStanding = onlineStandQuizRepository;
        try {
            iryscQuizRepository = new IRYSCQuizRepository(ExamCacheFixture.cache());
            openQuizRepository = new OpenQuizRepository(ExamCacheFixture.cache());
            escapeQuizRepository = new EscapeQuizRepository();
            onlineStandQuizRepository = new OnlineStandQuizRepository();
            int n = 0;
            for (String status : List.of("active", "complete", "pending", "failed")) {
                psychologyAttemptRepository.insertOne(
                    new Document("_id", new ObjectId())
                        .append("user_id", user)
                        .append("exam_code", PsychologyExam.values()[n++].getCode())
                        .append("status", status)
                );
            }
            psychologyAttemptRepository.insertOne(
                new Document("_id", new ObjectId())
                    .append("user_id", new ObjectId())
                    .append("exam_code", PsychologyExam.GHQ.getCode())
                    .append("status", "active")
            );
            Method count = BadgeController.class.getDeclaredMethod("getCountOfAction", ObjectId.class, Action.class);
            count.setAccessible(true);
            assertEquals(2, count.invoke(null, user, Action.BUY_EXAM));
            iryscQuizRepository.insertOne(new Document("students", List.of(new Document("_id", user))));
            assertEquals(3, count.invoke(null, user, Action.BUY_EXAM));
        } finally {
            iryscQuizRepository = oldIrysc;
            openQuizRepository = oldOpen;
            escapeQuizRepository = oldEscape;
            onlineStandQuizRepository = oldStanding;
        }
    }

    @Test
    void ratingsRequireEnrollmentAndUpdatesDoNotInflateCounts() throws Exception {
        assertThrows(Exception.class, () -> psychologyService.rate(PsychologyExam.GHQ.getCode(), user, 5));
        psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject());
        psychologyService.rate(PsychologyExam.GHQ.getCode(), user, 5);
        JSONObject updated = psychologyService.rate(PsychologyExam.GHQ.getCode(), user, 3);
        assertEquals(1, updated.getInt("rateCount"));
        assertEquals(3, updated.getDouble("rate"));
        assertEquals(3, psychologyService.mine(PsychologyExam.GHQ.getCode(), user).getInt("myRate"));
        assertEquals(1, psychologyRatingRepository.countDocuments());
    }

    @Test
    void recentParticipantsAreLatestFourPaidOrFreeEnrolleesAndExposeOnlyPublicFields() throws Exception {
        List<ObjectId> ids = new ArrayList<>();
        for (int n = 1; n <= 6; n++) {
            ObjectId id = new ObjectId();
            ids.add(id);
            mongoDatabase.getCollection("user").insertOne(
                new Document("_id", id)
                    .append("first_name", "Person" + n)
                    .append("last_name", "Test")
                    .append("pic", "avatar.png")
                    .append("phone", "private")
            );
            psychologyAttemptRepository.insertOne(
                new Document("_id", new ObjectId())
                    .append("exam_code", PsychologyExam.GHQ.getCode())
                    .append("user_id", id)
                    .append("status", n % 2 == 0 ? "complete" : "active")
                    .append("created_at", (long) n)
                    .append("result", new Document("private", true))
            );
        }
        psychologyAttemptRepository.insertOne(
            new Document("_id", new ObjectId())
                .append("exam_code", PsychologyExam.GHQ.getCode())
                .append("user_id", user)
                .append("status", "pending")
                .append("created_at", 999L)
        );
        psychologyAttemptRepository.insertOne(
            new Document("_id", new ObjectId())
                .append("exam_code", PsychologyExam.GHQ.getCode())
                .append("user_id", new ObjectId())
                .append("status", "active")
                .append("created_at", 10000L)
        );
        JSONArray rows = psychologyService.publicExam(PsychologyExam.GHQ.getCode()).getJSONArray("lastParticipants");
        assertEquals(4, rows.length());
        assertEquals(ids.get(5).toHexString(), rows.getJSONObject(0).getString("id"));
        assertEquals(ids.get(2).toHexString(), rows.getJSONObject(3).getString("id"));
        assertEquals(3, rows.getJSONObject(0).length());
        assertFalse(rows.getJSONObject(0).has("phone"));
        assertFalse(rows.getJSONObject(0).has("result"));
    }

    @Test
    void psychologyCommentsUseExistingPendingModerationAndRequireEnrollment() throws Exception {
        CommentRepository previous = commentRepository;
        try {
            commentRepository = new CommentRepository();
            JSONObject exam = psychologyService.publicExam(PsychologyExam.GHQ.getCode());
            ObjectId ref = new ObjectId(exam.getString("_id"));
            assertEquals(psychologyExamRepository.findByCode(PsychologyExam.GHQ.getCode()).getObjectId("_id"), ref);
            assertEquals(PsychologyExam.GHQ.getCode(), exam.getString("id"));
            assertEquals(PsychologyExam.GHQ.getCode(), exam.getString("code"));
            String denied = comments.writeComment(user, ref, "psychology", "نظر آزمایشی");
            assertEquals(0, mongoDatabase.getCollection("comments").countDocuments());
            psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject());
            comments.writeComment(user, ref, "psychology", "نظر آزمایشی");
            Document comment = mongoDatabase.getCollection("comments").find().first();
            assertNotNull(comment);
            assertEquals("pending", comment.getString("status"));
            assertEquals(ref, comment.getObjectId("ref_id"));
        } finally {
            commentRepository = previous;
        }
    }

    @Test
    void completedHistoryIsPrivateAndResultResponsesExcludeQuestionsAndAnswers() throws Exception {
        psychologyExamRepository.updateOne(
            eq("code", PsychologyExam.GHQ.getCode()),
            new Document("$set", new Document("internal_metadata", true))
        );
        assertFalse(psychologyService.detail(PsychologyExam.GHQ.getCode()).has("internal_metadata"));
        assertFalse(psychologyService.publicExam(PsychologyExam.GHQ.getCode()).has("internal_metadata"));
        ObjectId key = new ObjectId(
            new JSONObject(psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject()))
                .getJSONObject("data")
                .getString("id")
        );
        assertFalse(psychologyService.attempt(key, user).getJSONObject("exam").has("internal_metadata"));
        assertTrue(psychologyService.owned(key, user).get("snapshot", Document.class).getBoolean("internal_metadata"));
        assertEquals(0, psychologyService.completedResults(user).length());
        assertThrows(Exception.class, () -> psychologyService.resultView(psychologyService.owned(key, user)));
        JSONObject answers = new JSONObject();
        for (int i = 1; i <= 28; i++) answers.put(String.valueOf(i), 1);
        JSONObject result = psychologyService.saveAnswers(key, user, answers, true);
        String originalTitle = result.getJSONObject("exam").getString("title");
        assertFalse(result.has("answers"));
        assertFalse(result.getJSONObject("exam").has("questions"));
        assertFalse(result.getJSONObject("exam").has("rules"));
        assertTrue(result.get("completedAt") instanceof Number);
        assertEquals(1, psychologyService.completedResults(user).length());
        assertEquals(0, psychologyService.completedResults(new ObjectId()).length());
        assertThrows(Exception.class, () -> psychologyService.owned(key, new ObjectId()));
        psychologyExamRepository.updateOne(
            eq("_id", psychologyExamRepository.findByCode(PsychologyExam.GHQ.getCode()).getObjectId("_id")),
            new Document("$set", new Document("title", "Changed title"))
        );
        assertEquals(originalTitle, psychologyService.completedResults(user).getJSONObject(0).getString("title"));
        JSONObject repeated = psychologyService.saveAnswers(key, user, new JSONObject(), false);
        assertFalse(repeated.has("answers"));
        assertFalse(repeated.getJSONObject("exam").has("questions"));
        JSONObject checkout = new JSONObject(
            psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject())
        ).getJSONObject("data");
        assertFalse(checkout.has("answers"));
        assertFalse(checkout.getJSONObject("exam").has("questions"));
    }

    @Test
    void adminReportsUseNumericDatesAndFilterByFullNameStatusAndRange() throws Exception {
        userRepository.updateOne(
            eq("_id", user),
            new Document("$set", new Document("first_name", "مریم").append("last_name", "احمدی"))
        );
        ObjectId key = new ObjectId(
            new JSONObject(psychologyCheckout.buy(PsychologyExam.GHQ.getCode(), user, new JSONObject()))
                .getJSONObject("data")
                .getString("id")
        );
        psychologyAttemptRepository.updateOne(
            eq("_id", key),
            new Document("$set", new Document("created_at", 1700000000000L))
        );
        JSONObject active = psychologyService.reports(
            PsychologyExam.GHQ.getCode(),
            "active",
            "مریم احمدی",
            0,
            1699999999999L,
            1700000000001L
        );
        assertEquals(1, active.getLong("total"));
        JSONObject row = active.getJSONArray("rows").getJSONObject(0);
        assertEquals(1700000000000L, row.getLong("createdAt"));
        assertTrue(row.get("createdAt") instanceof Number);
        assertTrue(row.isNull("completedAt"));
        assertFalse(row.has("user_id"));
        assertFalse(row.has("userId"));
        assertEquals(
            0,
            psychologyService.reports(PsychologyExam.GHQ.getCode(), "complete", "", 0, null, null).getLong("total")
        );
        assertEquals(
            0,
            psychologyService.reports(PsychologyExam.GHQ.getCode(), "", "شخص دیگر", 0, null, null).getLong("total")
        );
        assertEquals(
            0,
            psychologyService.reports(PsychologyExam.GHQ.getCode(), "", "", 0, 1700000000001L, null).getLong("total")
        );
        assertEquals(
            0,
            psychologyService.reports(PsychologyExam.GHQ.getCode(), "", "", 0, null, 1699999999999L).getLong("total")
        );
        JSONObject answers = new JSONObject();
        for (int i = 1; i <= 28; i++) answers.put(String.valueOf(i), 1);
        psychologyService.saveAnswers(key, user, answers, true);
        JSONObject completed = psychologyService
            .reports(PsychologyExam.GHQ.getCode(), "complete", "", 0, null, null)
            .getJSONArray("rows")
            .getJSONObject(0);
        assertTrue(completed.get("completedAt") instanceof Number);
        assertEquals(completed.getLong("completedAt"), completed.getLong("finishAt"));
        assertEquals(1, psychologyService.participantCount(PsychologyExam.GHQ.getCode()));
        assertEquals(1, psychologyService.metadata(PsychologyExam.GHQ.getCode(), true).getLong("participantCount"));
    }

    @Test
    void allFourCompletedExamsCanBePurchasedAndFinished() throws Exception {
        for (PsychologyExam type : List.of(
            PsychologyExam.BECK_DEPRESSION,
            PsychologyExam.STANDARD_RAVEN,
            PsychologyExam.CHILD_RAVEN,
            PsychologyExam.ADVANCED_RAVEN
        )) {
            Document definition = psychologyService.findExamByCode(type.getCode());
            JSONObject input = new JSONObject();
            if (definition.containsKey("ageRange")) input.put(
                "age",
                definition.get("ageRange", Document.class).getInteger("min")
            );
            ObjectId key = new ObjectId(
                new JSONObject(psychologyCheckout.buy(type.getCode(), user, input))
                    .getJSONObject("data")
                    .getString("id")
            );
            assertEquals("active", psychologyService.owned(key, user).getString("status"));
            JSONObject answers = new JSONObject();
            if (definition.containsKey("ageRange")) {
                for (List<?> row : definition.get("rules", Document.class).getList("keys", List.class))
                    answers.put(String.valueOf(row.get(0)), row.get(1));
                assertEquals(input.getInt("age"), psychologyService.owned(key, user).getInteger("age"));
                assertEquals(
                    input.getInt("age"),
                    psychologyService.attemptView(psychologyService.owned(key, user)).getInt("age")
                );
                assertTrue(routesFor(user).questionImage(null, key, "1").getBody().length > 0);
                assertNotNull(
                    context
                        .getBean(CacheManager.class)
                        .getCache(PsychologyCache.QUESTIONS)
                        .get(definition.getList("questions", Document.class).get(0).getString("image"))
                );
                assertThrows(ResponseStatusException.class, () ->
                    routesFor(new ObjectId()).questionImage(null, key, "1")
                );
            } else for (int q = 1; q <= 21; q++) answers.put(String.valueOf(q), 4);
            JSONObject completed = psychologyService.saveAnswers(key, user, answers, true);
            assertEquals("complete", completed.getString("status"));
            JSONObject result = completed.getJSONObject("result");
            assertEquals(
                type == PsychologyExam.BECK_DEPRESSION ? 63 : type == PsychologyExam.STANDARD_RAVEN ? 60 : 36,
                result.getInt("total")
            );
            if (input.has("age")) {
                assertEquals(input.getInt("age"), result.getInt("age"));
                assertThrows(ResponseStatusException.class, () -> routesFor(user).questionImage(null, key, "1"));
            }
        }
    }

    private ObjectId purchaseRavenAttempt() throws Exception {
        String code = PsychologyExam.STANDARD_RAVEN.getCode();
        int age = psychologyService.findExamByCode(code).get("ageRange", Document.class).getInteger("min");
        return new ObjectId(
            new JSONObject(psychologyCheckout.buy(code, user, new JSONObject().put("age", age)))
                .getJSONObject("data")
                .getString("id")
        );
    }

    @Test
    void allSixtyQuestionImagesShareOneAttemptLookupAndAnswerSavesKeepTheImageCache() throws Exception {
        ObjectId attemptId = purchaseRavenAttempt();
        psychologyAttemptRepository = spy(psychologyAttemptRepository);
        for (int question = 1; question <= 60; question++) {
            ResponseEntity<byte[]> response = routesFor(user).questionImage(null, attemptId, String.valueOf(question));
            assertEquals(200, response.getStatusCodeValue());
            assertTrue(response.getBody().length > 0);
            assertEquals("no-store", response.getHeaders().getCacheControl());
        }
        verify(psychologyAttemptRepository, times(1)).find(any(Bson.class));
        psychologyService.saveAnswers(attemptId, user, new JSONObject().put("1", 1), false);
        clearInvocations(psychologyAttemptRepository);
        assertEquals(200, routesFor(user).questionImage(null, attemptId, "2").getStatusCodeValue());
        verify(psychologyAttemptRepository, times(0)).find(any(Bson.class));
        assertEquals(
            404,
            assertThrows(ResponseStatusException.class, () -> routesFor(user).questionImage(null, attemptId, "unknown"))
                .getStatus()
                .value()
        );
        verify(psychologyAttemptRepository, times(0)).find(any(Bson.class));
    }

    @Test
    void imageAuthorizationCacheIsIsolatedByUserAndEvictedOnCompletion() throws Exception {
        ObjectId attemptId = purchaseRavenAttempt();
        psychologyAttemptRepository = spy(psychologyAttemptRepository);
        assertEquals(200, routesFor(user).questionImage(null, attemptId, "1").getStatusCodeValue());
        assertEquals(
            404,
            assertThrows(ResponseStatusException.class, () ->
                routesFor(new ObjectId()).questionImage(null, attemptId, "1")
            )
                .getStatus()
                .value()
        );
        assertEquals(200, routesFor(user).questionImage(null, attemptId, "2").getStatusCodeValue());
        verify(psychologyAttemptRepository, times(2)).find(any(Bson.class));
        JSONObject answers = new JSONObject();
        for (int question = 1; question <= 60; question++) answers.put(String.valueOf(question), 1);
        psychologyService.saveAnswers(attemptId, user, answers, true);
        clearInvocations(psychologyAttemptRepository);
        assertEquals(
            403,
            assertThrows(ResponseStatusException.class, () -> routesFor(user).questionImage(null, attemptId, "1"))
                .getStatus()
                .value()
        );
        verify(psychologyAttemptRepository, times(1)).find(any(Bson.class));
    }

    @Test
    void periodicImageCacheEvictionReloadsAttemptAccessAndDeniedAccessIsNotCached() throws Exception {
        ObjectId attemptId = purchaseRavenAttempt();
        assertEquals(200, routesFor(user).questionImage(null, attemptId, "1").getStatusCodeValue());
        psychologyAttemptRepository.updateOne(
            eq("_id", attemptId),
            new Document("$set", new Document("status", "pending"))
        );
        context.getBean(PsychologyCache.class).evictAttemptImages();
        assertEquals(
            403,
            assertThrows(ResponseStatusException.class, () -> routesFor(user).questionImage(null, attemptId, "1"))
                .getStatus()
                .value()
        );
        psychologyAttemptRepository.updateOne(
            eq("_id", attemptId),
            new Document("$set", new Document("status", "active"))
        );
        assertEquals(200, routesFor(user).questionImage(null, attemptId, "1").getStatusCodeValue());
    }

    private PsychologyRoutes routesFor(ObjectId actor) {
        return new PsychologyRoutes(psychologyService, psychologyCheckout) {
            @Override
            protected ObjectId getUserId(HttpServletRequest request) {
                return actor;
            }
        };
    }

    @Test
    void publicReadsAreCachedAndSettingsChangesEvictEverySlug() throws Exception {
        String id = PsychologyExam.GHQ.getCode();
        psychologyExamRepository = spy(psychologyExamRepository);
        JSONArray catalogue = psychologyService.list(false);
        assertSame(catalogue, psychologyService.list(false));
        verify(psychologyExamRepository, times(1)).find();
        JSONObject detail = psychologyService.publicExam(id);
        assertSame(detail, psychologyService.publicExam(id));
        assertTrue(psychologyService.list(true).getJSONObject(0).has("issues"));
        assertFalse(catalogue.getJSONObject(0).has("issues"));
        psychologyService.save(
            id,
            PsychologyFixtures.settings(new JSONObject().put("price", 500).put("slug", "fresh-health"))
        );
        assertNotSame(catalogue, psychologyService.list(false));
        assertEquals(500, psychologyService.publicExam("fresh-health").getInt("price"));
        assertEquals("fresh-health", psychologyService.publicExam(id).getString("redirect"));
        psychologyService.save(id, PsychologyFixtures.settings(new JSONObject().put("visibility", false)));
        assertThrows(ResponseStatusException.class, () -> psychologyService.publicExam("fresh-health"));
        assertThrows(ResponseStatusException.class, () -> psychologyService.publicExam(id));
        assertEquals(17, psychologyService.list(false).length());
    }

    @Test
    void staticGatewayActivationAndRatingsInvalidatePublicStats() throws Exception {
        String id = PsychologyExam.GHQ.getCode();
        ObjectId key = new ObjectId();
        Document definition = psychologyService.findExamByCode(id);
        psychologyAttemptRepository.insertOne(
            new Document("_id", key)
                .append("exam_code", id)
                .append("user_id", user)
                .append("status", "pending")
                .append("created_at", 1L)
                .append("order_id", 8L)
        );
        JSONObject before = psychologyService.publicExam(id);
        assertEquals(0, before.getInt("participantCount"));
        JSONArray adminBefore = psychologyService.list(true);
        for (int i = 0; i < adminBefore.length(); i++) {
            JSONObject card = adminBefore.getJSONObject(i);
            assertTrue(card.has("participantCount"));
            if (id.equals(card.getString("id"))) assertEquals(0, card.getLong("participantCount"));
        }
        psychologyService.list(false);
        Document transaction = new Document("_id", new ObjectId())
            .append("status", "success")
            .append("psychology_attempt", key)
            .append("order_id", 8L);
        PsychologyCheckout.complete(transaction);
        assertNull(context.getBean(CacheManager.class).getCache(PsychologyCache.LIST).get("public"));
        JSONObject after = psychologyService.publicExam(id);
        assertEquals(1, after.getInt("participantCount"));
        JSONArray adminAfter = psychologyService.list(true);
        for (int i = 0; i < adminAfter.length(); i++) {
            JSONObject card = adminAfter.getJSONObject(i);
            if (id.equals(card.getString("id"))) assertEquals(1, card.getLong("participantCount"));
        }
        PsychologyCheckout.complete(transaction);
        assertSame(after, psychologyService.publicExam(id));
        psychologyService.rate(id, user, 3);
        assertEquals(3, psychologyService.publicExam(id).getInt("rate"));
        psychologyService.rate(id, user, 5);
        assertEquals(5, psychologyService.publicExam(id).getInt("rate"));
        assertEquals(1, psychologyService.publicExam(id).getInt("rateCount"));
    }

    @Test
    void mediaCacheRefreshesOnUploadRemovalAndVisibilityChanges() throws Exception {
        String id = PsychologyExam.GHQ.getCode();
        ResponseEntity<byte[]> original = psychologyService.publicMedia(id, "cover");
        assertSame(original, psychologyService.publicMedia(id, "cover"));
        assertEquals(MediaType.IMAGE_JPEG, original.getHeaders().getContentType());
        psychologyService.list(false);
        psychologyService.publicExam(id);
        assertEquals(0, psychologySettingsRepository.countDocuments());
        assertEquals(id + ":cover", psychologyService.uploadMedia(id, "cover", imageFile(0xFF0000)));
        CacheManager manager = context.getBean(CacheManager.class);
        assertNull(manager.getCache(PsychologyCache.MEDIA).get(id + ":cover"));
        assertNull(manager.getCache(PsychologyCache.LIST).get("public"));
        assertNull(manager.getCache(PsychologyCache.DETAILS).get(id));
        assertTrue(psychologyService.publicExam(id).getBoolean("coverUploaded"));
        ResponseEntity<byte[]> uploaded = psychologyService.publicMedia(id, "cover");
        assertEquals(MediaType.IMAGE_PNG, uploaded.getHeaders().getContentType());
        assertEquals(0xFF0000, ImageIO.read(new ByteArrayInputStream(uploaded.getBody())).getRGB(0, 0) & 0xFFFFFF);
        psychologyService.save(id, PsychologyFixtures.settings(new JSONObject().put("price", 500)));
        psychologyService.uploadMedia(id, "cover", imageFile(0x0000FF));
        assertEquals(
            0x0000FF,
            ImageIO.read(new ByteArrayInputStream(psychologyService.publicMedia(id, "cover").getBody())).getRGB(0, 0) &
                0xFFFFFF
        );
        assertTrue(psychologyService.removeMedia(id, "cover"));
        assertArrayEquals(original.getBody(), psychologyService.publicMedia(id, "cover").getBody());
        assertFalse(psychologyService.publicExam(id).optBoolean("coverUploaded", false));
        assertEquals(500, psychologyService.publicExam(id).getInt("price"));
        assertThrows(ResponseStatusException.class, () ->
            psychologyService.uploadMedia(id, "cover", new MockMultipartFile("file", new byte[] { 1, 2 }))
        );
        assertThrows(ResponseStatusException.class, () -> psychologyService.removeMedia(id, "unknown"));
        psychologyService.save(id, PsychologyFixtures.settings(new JSONObject().put("visibility", false)));
        assertEquals(404, psychologyService.publicMedia(id, "cover").getStatusCodeValue());
    }

    private MockMultipartFile imageFile(int rgb) throws Exception {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, rgb);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return new MockMultipartFile("file", "cover.png", "image/png", output.toByteArray());
    }

    @Test
    void historicalResultsUseCurrentInterpretationAndPreserveScores() throws Exception {
        ObjectId key = new ObjectId(
            new JSONObject(psychologyCheckout.buy(PsychologyExam.CANNOR.getCode(), user, new JSONObject()))
                .getJSONObject("data")
                .getString("id")
        );
        JSONObject answers = new JSONObject();
        for (int i = 1; i <= 17; i++) answers.put(String.valueOf(i), 1);
        psychologyService.saveAnswers(key, user, answers, true);
        Document newResult = psychologyService.owned(key, user).get("result", Document.class);
        assertFalse(newResult.containsKey("interpretation"));
        assertFalse(newResult.containsKey("notes"));
        assertFalse(newResult.containsKey("report"));
        String original = "نتیجه ذخیره‌شده آزمون";
        psychologyAttemptRepository.updateOne(
            eq("_id", key),
            new Document("$set", new Document("result.interpretation", original))
        );
        Document stored = psychologyService.owned(key, user);
        JSONObject displayed = psychologyService.resultView(stored).getJSONObject("result");
        assertNotEquals(original, displayed.getString("interpretation"));
        assertEquals("student-exploration-v4", displayed.getString("interpretationVersion"));
        assertEquals(stored.get("result", Document.class).getInteger("total"), displayed.getInt("total"));
        assertEquals(original, stored.get("result", Document.class).getString("interpretation"));
        assertEquals(
            original,
            psychologyService.owned(key, user).get("result", Document.class).getString("interpretation")
        );
    }
}
