package irysc.gachesefid.DB;

import irysc.gachesefid.Main.GachesefidApplication;
import java.nio.file.Files;
import java.nio.file.Path;

/** Runs the actual server migration against an isolated test database. */
public final class ExamMigrationFixture {
    public static void initialize(String uri) throws Exception {
        run(uri, true, false);
        GachesefidApplication.examStorage = new ExamStorage();
    }

    public static String run(String uri, boolean apply, boolean verify) throws Exception {
        Path log = Files.createTempFile("exam-migration-", ".log");
        ProcessBuilder command = new ProcessBuilder("mongosh", "--quiet", uri,
            "--file", "migrations/exams/001-separate-exams.js");
        command.environment().put("EXAM_MIGRATION_APPLY", apply ? "1" : "0");
        command.environment().put("EXAM_MIGRATION_VERIFY", verify ? "1" : "0");
        command.environment().put("EXAM_WRITES_STOPPED", "1");
        Process process = command.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        int exit = process.waitFor();
        String output = Files.readString(log);
        Files.delete(log);
        if (exit != 0) throw new AssertionError(output);
        return output;
    }
}
