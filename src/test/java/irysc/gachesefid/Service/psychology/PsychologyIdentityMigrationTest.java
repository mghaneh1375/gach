package irysc.gachesefid.Service.psychology;

import static com.mongodb.client.model.Filters.eq;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import irysc.gachesefid.Controllers.Finance.TransactionController;
import irysc.gachesefid.DB.*;
import irysc.gachesefid.Models.PsychologyExam;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.util.FileSystemUtils;

class PsychologyIdentityMigrationTest {

    private final PsychologyService psychologyService = PsychologyFixtures.service();

    @Test
    void migratesReferencesPreservesDataAndCanResumeWithoutChangingIdentities() throws Exception {
        Path dir = Files.createTempDirectory("psychology-identity-test-");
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
            "--nounixsocket",
            "--wiredTigerCacheSizeGB",
            "0.25"
        )
            .redirectErrorStream(true)
            .redirectOutput(dir.resolve("server.log").toFile())
            .start();
        String uri = "mongodb://127.0.0.1:" + port + "/?serverSelectionTimeoutMS=10000";
        MongoDatabase previous = mongoDatabase;
        try (MongoClient client = MongoClients.create(uri)) {
            MongoDatabase db = client.getDatabase("psychology_identity_test");
            db.runCommand(new Document("ping", 1));
            ObjectId user = new ObjectId();
            ObjectId legacyRef = new ObjectId(
                Arrays.copyOf(
                    MessageDigest.getInstance("SHA-256").digest(
                        ("psychology:" + PsychologyExam.GHQ.getCode()).getBytes(StandardCharsets.UTF_8)
                    ),
                    12
                )
            );
            Document ghq = null;
            JSONArray definitions = PsychologyFixtures.bundle().getJSONArray("exams");
            for (int i = 0; i < definitions.length(); i++) {
                JSONObject exam = definitions.getJSONObject(i);
                if (exam.getString("id").equals(PsychologyExam.GHQ.getCode())) ghq = Document.parse(exam.toString());
            }
            assertNotNull(ghq);
            ghq.put("_id", PsychologyExam.GHQ.getCode());
            db.getCollection("psychology_exam").insertOne(ghq);
            ObjectId existingId = new ObjectId();
            db.getCollection("psychology_exam").insertOne(
                new Document("_id", existingId).append("code", PsychologyExam.MBTI.getCode())
            );
            db.getCollection("psychology_settings").createIndex(
                new Document("slug", 1),
                new IndexOptions().unique(true)
            );
            db.getCollection("psychology_settings").insertOne(
                new Document("_id", PsychologyExam.GHQ.getCode())
                    .append("slug", "general-health")
                    .append("price", 180)
                    .append("faq", List.of(new Document("question", "edited").append("answer", "keep")))
            );
            String key = user.toHexString() + ":" + PsychologyExam.GHQ.getCode();
            db.getCollection("psychology_attempt").insertOne(
                new Document("_id", key)
                    .append("exam_id", PsychologyExam.GHQ.getCode())
                    .append("user_id", user)
                    .append("status", "complete")
                    .append("snapshot", ghq)
                    .append("result", new Document("total", 14))
                    .append("completed_at", 100L)
                    .append("created_at", 1L)
            );
            db.getCollection("psychology_rating").insertOne(
                new Document("_id", key)
                    .append("exam_id", PsychologyExam.GHQ.getCode())
                    .append("user_id", user)
                    .append("rate", 4)
            );
            db.getCollection("psychology_media").insertOne(
                new Document("_id", PsychologyExam.GHQ.getCode() + ":cover").append(
                    "bytes",
                    new Binary(new byte[] { 1, 2 })
                )
            );
            db.getCollection("transaction").insertOne(
                new Document("section", "ravan_exam")
                    .append("user_id", user)
                    .append("status", "success")
                    .append("created_at", 1000L)
                    .append("products", PsychologyExam.GHQ.getCode())
                    .append("psychology_attempt", key)
                    .append("order_id", Long.MAX_VALUE)
                    .append("amount", 180)
                    .append("account_money", 0)
            );
            db.getCollection("comments").insertOne(
                new Document("section", "psychology").append("ref_id", legacyRef).append("text", "keep")
            );
            db.getCollection("comments").insertOne(new Document("section", "content").append("ref_id", legacyRef));
            db.getCollection("request").insertOne(new Document("section", "psychology").append("ref_id", legacyRef));
            ObjectId actualTicketId = new ObjectId();
            db.getCollection("ticket").insertOne(
                new Document("_id", actualTicketId)
                    .append("section", "psychology")
                    .append("ref_id", legacyRef)
                    .append("title", "keep actual ticket")
                    .append("chats", List.of(new Document("msg", "keep chat")))
            );
            ObjectId otherTicketId = new ObjectId();
            db.getCollection("ticket").insertOne(
                new Document("_id", otherTicketId).append("section", "content").append("ref_id", legacyRef)
            );
            assertEquals(0, runMigration(uri, db.getName(), dir, false));
            assertNotNull(db.getCollection("psychology_exam").find(eq("_id", PsychologyExam.GHQ.getCode())).first());
            assertEquals(0, db.getCollection("psychology_identity_migration").countDocuments());
            db.getCollection("psychology_attempt").insertOne(
                new Document("_id", "orphan").append("exam_id", "unknown")
            );
            assertNotEquals(0, runMigration(uri, db.getName(), dir, true));
            assertEquals(0, db.getCollection("psychology_identity_migration").countDocuments());
            db.getCollection("psychology_attempt").deleteOne(eq("_id", "orphan"));
            assertEquals(0, runMigration(uri, db.getName(), dir, true));
            Document migrated = db
                .getCollection("psychology_exam")
                .find(eq("code", PsychologyExam.GHQ.getCode()))
                .first();
            ObjectId id = migrated.getObjectId("_id");
            assertFalse(migrated.containsKey("id"));
            assertNotEquals(legacyRef, id);
            assertNull(db.getCollection("psychology_exam").find(eq("_id", PsychologyExam.GHQ.getCode())).first());
            assertEquals(
                existingId,
                db
                    .getCollection("psychology_exam")
                    .find(eq("code", PsychologyExam.MBTI.getCode()))
                    .first()
                    .getObjectId("_id")
            );
            Document settings = db
                .getCollection("psychology_settings")
                .find(eq("code", PsychologyExam.GHQ.getCode()))
                .first();
            assertEquals(id, settings.getObjectId("_id"));
            assertEquals("keep", settings.getList("faq", Document.class).get(0).getString("answer"));
            assertEquals(180, settings.getInteger("price"));
            Document attempt = db.getCollection("psychology_attempt").find(eq("_id", key)).first();
            assertEquals(id, attempt.getObjectId("exam_id"));
            assertEquals(PsychologyExam.GHQ.getCode(), attempt.getString("exam_code"));
            assertEquals(14, attempt.get("result", Document.class).getInteger("total"));
            assertEquals(id, attempt.get("snapshot", Document.class).getObjectId("_id"));
            assertFalse(attempt.get("snapshot", Document.class).containsKey("id"));
            assertEquals(id, db.getCollection("psychology_rating").find().first().getObjectId("exam_id"));
            assertEquals(id, db.getCollection("psychology_media").find().first().getObjectId("exam_id"));
            assertEquals(id, db.getCollection("transaction").find().first().getObjectId("products"));
            assertEquals(key, db.getCollection("transaction").find().first().getString("psychology_attempt"));
            assertEquals(
                id,
                db.getCollection("comments").find(eq("section", "psychology")).first().getObjectId("ref_id")
            );
            assertEquals(
                legacyRef,
                db.getCollection("comments").find(eq("section", "content")).first().getObjectId("ref_id")
            );
            assertEquals(id, db.getCollection("request").find().first().getObjectId("ref_id"));
            ObjectId resumedId = new ObjectId();
            db.getCollection("psychology_identity_migration").insertOne(
                new Document("_id", PsychologyExam.RCMAS.getCode())
                    .append("exam_id", resumedId)
                    .append(
                        "original_exam",
                        new Document("_id", PsychologyExam.RCMAS.getCode())
                            .append("id", PsychologyExam.RCMAS.getCode())
                            .append("title", "recover")
                    )
                    .append(
                        "original_settings",
                        new Document("_id", PsychologyExam.RCMAS.getCode())
                            .append("slug", "child-anxiety")
                            .append("price", 42)
                    )
            );
            assertEquals(0, runMigration(uri, db.getName(), dir, true));
            assertEquals(
                resumedId,
                db
                    .getCollection("psychology_exam")
                    .find(eq("code", PsychologyExam.RCMAS.getCode()))
                    .first()
                    .getObjectId("_id")
            );
            assertEquals(
                42,
                db
                    .getCollection("psychology_settings")
                    .find(eq("code", PsychologyExam.RCMAS.getCode()))
                    .first()
                    .getInteger("price")
            );
            assertEquals(0, runMigration(uri, db.getName(), dir, true));
            assertEquals(3, db.getCollection("psychology_exam").countDocuments());
            assertEquals(
                id,
                db
                    .getCollection("psychology_exam")
                    .find(eq("code", PsychologyExam.GHQ.getCode()))
                    .first()
                    .getObjectId("_id")
            );
            try (var backups = Files.list(dir.resolve("backups"))) {
                List<Path> files = backups.collect(Collectors.toList());
                assertTrue(files.size() >= 3);
                Document backup = Document.parse(Files.readString(files.get(0)));
                assertEquals(Long.MAX_VALUE, backup.getList("transactions", Document.class).get(0).getLong("order_id"));
            }
            ObjectId codeTicketId = new ObjectId();
            db.getCollection("ticket").insertOne(
                new Document("_id", codeTicketId)
                    .append("section", "psychology")
                    .append("exam_code", PsychologyExam.GHQ.getCode())
            );
            assertEquals(0, runCodeMigration(uri, db.getName(), dir, false));
            assertEquals(key, db.getCollection("psychology_attempt").find().first().getString("_id"));
            assertEquals(0, runCodeMigration(uri, db.getName(), dir, true));
            attempt = db.getCollection("psychology_attempt").find().first();
            ObjectId attemptId = attempt.getObjectId("_id");
            assertFalse(attempt.containsKey("exam_id"));
            assertEquals(PsychologyExam.GHQ.getCode(), attempt.getString("exam_code"));
            assertEquals(attemptId, db.getCollection("transaction").find().first().getObjectId("psychology_attempt"));
            assertEquals(id, db.getCollection("request").find().first().getObjectId("ref_id"));
            assertFalse(db.getCollection("request").find().first().containsKey("exam_code"));
            Document actualTicket = db.getCollection("ticket").find(eq("_id", actualTicketId)).first();
            assertEquals(id, actualTicket.getObjectId("ref_id"));
            assertFalse(actualTicket.containsKey("exam_code"));
            assertEquals("keep chat", actualTicket.getList("chats", Document.class).get(0).getString("msg"));
            assertEquals(id, db.getCollection("ticket").find(eq("_id", codeTicketId)).first().getObjectId("ref_id"));
            assertEquals(
                legacyRef,
                db.getCollection("ticket").find(eq("_id", otherTicketId)).first().getObjectId("ref_id")
            );
            assertEquals(0, runCodeMigration(uri, db.getName(), dir, true));
            assertEquals(1, db.getCollection("psychology_attempt").countDocuments());
            assertEquals(attemptId, db.getCollection("psychology_attempt").find().first().getObjectId("_id"));
            // Repair an installation that applied the earlier code-based ticket migration.
            db.getCollection("ticket").updateOne(
                eq("_id", actualTicketId),
                new Document("$set", new Document("exam_code", PsychologyExam.GHQ.getCode())).append(
                    "$unset",
                    new Document("ref_id", "")
                )
            );
            db.getCollection("request").updateOne(
                new Document(),
                new Document("$set", new Document("exam_code", PsychologyExam.GHQ.getCode())).append(
                    "$unset",
                    new Document("ref_id", "")
                )
            );
            String repair = "003-ticket-objectid-references.js";
            assertEquals(0, runMigration(uri, db.getName(), dir, false, repair));
            assertFalse(db.getCollection("ticket").find(eq("_id", actualTicketId)).first().containsKey("ref_id"));
            ObjectId invalidTicketId = new ObjectId();
            db.getCollection("ticket").insertOne(
                new Document("_id", invalidTicketId)
                    .append("section", "psychology")
                    .append("exam_code", PsychologyExam.GHQ.getCode())
                    .append("ref_id", existingId)
            );
            assertEquals(1, runMigration(uri, db.getName(), dir, true, repair));
            assertFalse(db.getCollection("ticket").find(eq("_id", actualTicketId)).first().containsKey("ref_id"));
            db.getCollection("ticket").deleteOne(eq("_id", invalidTicketId));
            assertEquals(0, runMigration(uri, db.getName(), dir, true, repair));
            Document repairedTicket = db.getCollection("ticket").find(eq("_id", actualTicketId)).first();
            assertEquals(id, repairedTicket.getObjectId("ref_id"));
            assertFalse(repairedTicket.containsKey("exam_code"));
            assertEquals("keep chat", repairedTicket.getList("chats", Document.class).get(0).getString("msg"));
            assertEquals(id, db.getCollection("request").find().first().getObjectId("ref_id"));
            assertEquals(
                legacyRef,
                db.getCollection("ticket").find(eq("_id", otherTicketId)).first().getObjectId("ref_id")
            );
            assertEquals(
                id,
                db.getCollection("comments").find(eq("section", "psychology")).first().getObjectId("ref_id")
            );
            assertEquals(0, runMigration(uri, db.getName(), dir, true, repair));
            assertEquals(repairedTicket, db.getCollection("ticket").find(eq("_id", actualTicketId)).first());
            mongoDatabase = db;
            psychologyExamRepository = new PsychologyExamRepository();
            psychologySettingsRepository = new PsychologySettingsRepository();
            psychologyAttemptRepository = new PsychologyAttemptRepository(() -> {});
            psychologyRatingRepository = new PsychologyRatingRepository();
            userRepository = new UserRepository();
            transactionRepository = new TransactionRepository();
            assertEquals(id, psychologyExamRepository.findByCode(PsychologyExam.GHQ.getCode()).getObjectId("_id"));
            assertEquals(id, psychologyExamRepository.findById(id).getObjectId("_id"));
            assertEquals(attemptId, psychologyAttemptRepository.findById(attemptId).getObjectId("_id"));
            assertEquals(PsychologyExam.GHQ.getCode(), psychologyService.examForReference(id).getString("code"));
            JSONObject metadata = psychologyService.metadata(PsychologyExam.GHQ.getCode(), true);
            assertEquals(PsychologyExam.GHQ.getCode(), metadata.getString("id"));
            assertEquals(PsychologyExam.GHQ.getCode(), metadata.getString("code"));
            assertFalse(metadata.has("commentRefId"));
            assertEquals(PsychologyExam.GHQ.getCode(), psychologyService.publicExam("general-health").getString("id"));
            Document payment = db.getCollection("transaction").find().first();
            JSONObject invoice = new JSONObject(TransactionController.fetchInvoice(user, payment.getObjectId("_id")));
            assertEquals("ok", invoice.getString("status"));
            assertTrue(invoice.getJSONObject("data").getString("for").contains(ghq.getString("title")));
            assertEquals(14, psychologyService.resultView(attempt).getJSONObject("result").getInt("total"));
            db.getCollection("psychology_exam").deleteOne(eq("_id", id));
            assertEquals(14, psychologyService.resultView(attempt).getJSONObject("result").getInt("total"));
        } finally {
            mongoDatabase = previous;
            server.destroy();
            server.waitFor();
            FileSystemUtils.deleteRecursively(dir);
        }
    }

    private int runMigration(String uri, String name, Path directory, boolean apply) throws Exception {
        return runMigration(uri, name, directory, apply, "001-exam-identities.js");
    }

    private int runCodeMigration(String uri, String name, Path directory, boolean apply) throws Exception {
        return runMigration(uri, name, directory, apply, "002-exam-code-relations.js");
    }

    private int runMigration(String uri, String name, Path directory, boolean apply, String script) throws Exception {
        Path log = Files.createTempFile(directory, "migration-", ".log");
        ProcessBuilder command = new ProcessBuilder(
            "mongosh",
            "--quiet",
            "--nodb",
            "--file",
            "migrations/psychology/" + script
        );
        command.environment().put("PSYCHOLOGY_MONGODB_URI", uri);
        command.environment().put("PSYCHOLOGY_MONGODB_DATABASE", name);
        command.environment().put("PSYCHOLOGY_APPLY", apply ? "1" : "0");
        command.environment().put("PSYCHOLOGY_BACKUP_DIR", directory.resolve("backups").toString());
        command.environment().remove("PSYCHOLOGY_MIGRATION_LIBRARY");
        Process process = command.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            fail("Migration timed out");
        }
        if (process.exitValue() != 0) System.out.println(Files.readString(log));
        return process.exitValue();
    }
}
