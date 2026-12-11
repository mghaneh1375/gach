package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.LaunchMode;
import irysc.gachesefid.Models.QuestionType;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.bson.Document;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import org.springframework.web.multipart.MultipartFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static irysc.gachesefid.Controllers.Quiz.Utility.*;
import static irysc.gachesefid.Main.GachesefidApplication.userRepository;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.fillJSONWithUser;
import static irysc.gachesefid.Utility.Utility.generateErr;
import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;

public final class ExamAnswerSheetController {
    private ExamAnswerSheetController() { }

    public static String setQuizAnswerSheet(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, ObjectId user, MultipartFile file) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, exam);
            if (metadata.getLaunchMode() != LaunchMode.PHYSICAL || metadata.getMode() != KindQuiz.REGULAR) {
                return JSON_NOT_VALID_ID;
            }
            ExamRecord before = repository.attempt(exam, user);
            if (before.getStudents().isEmpty()) return JSON_NOT_VALID_ID;
            String filename = FileUtils.uploadFile(file, "answer_sheets");
            if (filename == null) return JSON_UNKNOWN_UPLOAD_FILE;
            ExamAttemptData next = StorageModel.copy(before.getStudents().get(0).getAttempt());
            next.setAnswerSheet(filename);
            repository.saveAttempt(before, next);
            return generateSuccessMsg("file", STATICS_SERVER + "answer_sheets/" + filename);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    @SuppressWarnings("unchecked")
    public static String getQuizAnswerSheet(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, exam);
            ExamReportData report = repository.report(exam, new Document("question_stat", 1));
            List<Binary> statistics = report.getQuestionStat() instanceof List ? (List<Binary>) report.getQuestionStat() : null;
            JSONArray rows = new JSONArray();
            if (Boolean.TRUE.equals(metadata.getPdfQuiz()))
                fillWithAnswerSheetDataPDFQuiz(rows, statistics, (List<Integer>) metadata.getQuestions().getAnswers(), metadata.getQuestions().getMarks(), metadata.getQuestions().getChoicesCounts());
            else {
                ArrayList<PairValue> correct = metadata.getQuestions().getAnswers() == null ? new ArrayList<>() : Utility.getAnswers(((Binary) metadata.getQuestions().getAnswers()).getData());
                if (statistics != null && statistics.size() != correct.size()) statistics = null;
                fillWithAnswerSheetData(rows, statistics, correct, metadata.getQuestions().getMarks());
            }
            return generateSuccessMsg(rows);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static ArrayList<PairValue> answers(ExamAttemptData attempt) {
        return attempt.getAnswers() == null || attempt.getAnswers().getEncodedAnswers() == null ? new ArrayList<>() :
                Utility.getAnswers(attempt.getAnswers().getEncodedAnswers().getData());
    }

    @SuppressWarnings("unchecked")
    public static String getQuizAnswerSheets(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, ObjectId user) {
        try {
            hasImmutableMetadataAccess(repository, owner, exam);
            ExamRecord record = user == null ? repository.attempts(exam) : repository.attempt(exam, user);
            if (record == null) return JSON_NOT_VALID_ID;
            if (user != null && record.getStudents().isEmpty()) return JSON_NOT_VALID_PARAMS;
            if (record.getMetadata().getMode() == KindQuiz.TASHRIHI) return getTashrihiQuizAnswerSheet(record.getMetadata(), user);

            ExamQuestions questions = record.getMetadata().getQuestions();
            boolean pdf = Boolean.TRUE.equals(record.getMetadata().getPdfQuiz());
            ArrayList<PairValue> correct = pdf || questions.getAnswers() == null ? new ArrayList<>() : Utility.getAnswers(((Binary) questions.getAnswers()).getData());
            JSONArray key = new JSONArray();
            if (pdf) {
                fillWithAnswerSheetDataPDFQuiz(key, null, questions.getAnswers() == null ? Collections.emptyList() : (List<Integer>) questions.getAnswers(), questions.getMarks(), questions.getChoicesCounts());
            }
            else {
                fillWithAnswerSheetData(key, null, correct, questions.getMarks());
            }

            JSONArray students = new JSONArray();
            for (ExamStudent student : record.getStudents()) {
                Document profile = userRepository.findById((ObjectId) student.getId());
                if (profile == null) continue;
                List<PairValue> submitted = answers(student.getAttempt());
                JSONArray values = new JSONArray();
                for (int i = 0; i < key.length(); i++) values.put(i >= submitted.size() ? "" :
                        pdf || QuestionType.TEST.getName().equalsIgnoreCase(correct.get(i).getKey().toString()) ?
                                ((PairValue) submitted.get(i).getValue()).getValue() : submitted.get(i).getValue());
                String original = student.getAttempt().getAnswerSheet(), corrected = student.getAttempt().getAnswerSheetAfterCorrection();
                JSONObject row = new JSONObject().put("answers", values)
                        .put("answerSheet", original == null || original.isEmpty() ? "" : STATICS_SERVER + "answer_sheets/" + original)
                        .put("answerSheetAfterCorrection", corrected == null || corrected.isEmpty() ? "" : STATICS_SERVER + "answer_sheets/" + corrected);
                fillJSONWithUser(row, profile);
                students.put(row);
            }
            return generateSuccessMsg(new JSONObject().put("answers", key).put("students", students));
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    @SuppressWarnings("unchecked")
    public static String getStudentAnswerSheet(SeparatedQuizRepository repository, ObjectId viewer, ObjectId exam, ObjectId user) {
        try {
            ExamRecord record = repository.answerSheet(exam, user);
            if (record == null) return JSON_NOT_VALID_ID;
            ExamMetadata metadata = record.getMetadata();
            if (viewer != null && (repository.type() == AllKindQuiz.IRYSC || !viewer.equals(metadata.getCreatedBy()))) {
                if (!Boolean.TRUE.equals(metadata.getVisibility())) return JSON_NOT_ACCESS;
                if (repository.type() != AllKindQuiz.IRYSC && !repository.isEnrolled(exam, viewer)) return JSON_NOT_ACCESS;
            }
            if (Boolean.FALSE.equals(metadata.getShowResultsAfterCorrection())) return generateErr("زمان رویت نتایج فرانرسیده است.");
            if (record.getStudents().isEmpty()) return JSON_NOT_ACCESS;
            if (metadata.getMode() == KindQuiz.TASHRIHI) return getTashrihiQuizAnswerSheet(metadata, user);
            ExamQuestions questions = metadata.getQuestions();
            List<Binary> statistics = record.getReport().getQuestionStat() instanceof List ? (List<Binary>) record.getReport().getQuestionStat() : null;
            boolean pdf = Boolean.TRUE.equals(metadata.getPdfQuiz());
            ArrayList<PairValue> correct = pdf ? new ArrayList<>() : questions.getAnswers() == null ? new ArrayList<>() : Utility.getAnswers(((Binary) questions.getAnswers()).getData());
            int count = pdf ? metadata.getQuestionCount() : correct.size();
            if (statistics != null && statistics.size() != count) statistics = null;
            JSONArray rows = new JSONArray();
            if (pdf) fillWithAnswerSheetDataPDFQuiz(rows, statistics, (List<Integer>) questions.getAnswers(), questions.getMarks(), questions.getChoicesCounts());
            else fillWithAnswerSheetData(rows, statistics, correct, questions.getMarks());
            List<PairValue> submitted = answers(record.getStudents().get(0).getAttempt());
            for (int i = 0; i < count; i++) rows.getJSONObject(i).put("studentAns", i >= submitted.size() ? "" :
                    pdf || QuestionType.TEST.getName().equalsIgnoreCase(correct.get(i).getKey().toString()) ?
                            ((PairValue) submitted.get(i).getValue()).getValue() : submitted.get(i).getValue());
            return generateSuccessMsg(rows);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static String getTashrihiQuizAnswerSheet(ExamMetadata metadata, ObjectId user) {
        if (Boolean.FALSE.equals(metadata.getQrNeeded())) return JSON_OK;
        if (metadata.getCropped() == null) return generateErr("برش پاسخ برگها هنوز صورت نگرفته است.");
        if (user == null) return JSON_OK;

        Document profile = userRepository.findById(user);
        if (profile == null) return JSON_NOT_UNKNOWN;
        String path = "tashrihi_answer_sheets/" + metadata.getId() + "/" + profile.getString("NID") + "/";
        File directory = new File(FileUtils.uploadDir + path);
        File[] files = directory.isDirectory() ? directory.listFiles() : null;
        if (files == null) return generateErr("پاسخ برگ دانش آموز موردنظر هنوز برش نخورده است");
        JSONArray rows = new JSONArray();
        for (File file : files) {
            if (!file.getName().equals(".") && !file.getName().equals("..")) {
                rows.put(STATICS_SERVER + path + file.getName());
            }
        }
        return rows.isEmpty()
                ? generateErr("پاسخ برگ دانش آموز موردنظر هنوز برش نخورده است")
                : generateSuccessMsg(rows);
    }
}
