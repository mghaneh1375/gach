package irysc.gachesefid.Controllers.Quiz;

import static irysc.gachesefid.Controllers.Quiz.Utility.hasImmutableMetadataAccess;
import irysc.gachesefid.entity.quiz.separated.ExamQuestionsView;
import irysc.gachesefid.entity.quiz.separated.ExamMetadataView;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Utility.Excel;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.entity.quiz.separated.ExamQuestions;
import irysc.gachesefid.entity.quiz.separated.ExamReportData;
import org.apache.poi.ss.usermodel.Row;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.web.multipart.MultipartFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import static com.mongodb.client.model.Filters.in;
import static irysc.gachesefid.Controllers.Quiz.Utility.fillWithAnswerSheetDataPDFQuiz;
import static irysc.gachesefid.Main.GachesefidApplication.subjectRepository;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.generateErr;
import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;

/** PDF configuration reads metadata only; report statistics are fetched explicitly for the answer key. */
public final class ExamPdfController {
    private ExamPdfController() { }

    private static ImmutableExamMetadata pdf(
            SeparatedQuizRepository repository, ObjectId owner, ObjectId id, boolean editing
    ) throws InvalidFieldsException {
        ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
        if (!Boolean.TRUE.equals(metadata.getPdfQuiz())) throw new InvalidFieldsException("این متد برای این نوع از آزمون قابل فراخوانی نیست");
        if (editing && metadata.getStart() != null && metadata.getStart() < System.currentTimeMillis())
            throw new InvalidFieldsException("آزمون موردنظر شروع شده است");
        return metadata;
    }

    public static String getPDFQuizQuestions(SeparatedQuizRepository repository, ObjectId id, ObjectId owner) {
        try {
            ImmutableExamMetadata metadata = pdf(repository, owner, id, false);
            return generateSuccessMsg(new JSONObject().put("file", metadata.getQuestionFile() == null ? "" :
                    STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + metadata.getQuestionFile())
                    .put("qNo", metadata.getQuestionCount() == null ? 0 : metadata.getQuestionCount()));
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String setPDFQuizQuestions(SeparatedQuizRepository repository, ObjectId id, int count, MultipartFile file, ObjectId owner) {
        String uploaded = null;
        try {
            pdf(repository, owner, id, true);
            Document fields = new Document("q_no", count);
            if (file != null) {
                if (FileUtils.uploadPdfFile(file) == null) return generateErr("فرمت فایل موردنظر معتبر نمی باشد.");
                uploaded = FileUtils.uploadFile(file, IRYSCQuizRepository.FOLDER);
                if (uploaded == null) return JSON_UNKNOWN_UPLOAD_FILE;
                fields.put("question_file", uploaded);
            }
            repository.updateSettings(id, fields);
            uploaded = null;
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
        finally {
            if (uploaded != null) {
                try {
                    ImmutableExamMetadata stored = repository.immutableMetadata(id);
                    if (stored == null || !uploaded.equals(stored.getQuestionFile())) FileUtils.removeFile(uploaded, IRYSCQuizRepository.FOLDER);
                } catch (RuntimeException unavailable) {
                    // Keep the file when a lost acknowledgement leaves its persisted reference uncertain.
                }
            }
        }
    }

    private static List<Object> subjects(ExamMetadataView metadata) {
        return metadata.getQuestions() == null || metadata.getQuestions().getSubjects() == null
                ? Collections.emptyList()
                : metadata.getQuestions().getSubjects();
    }

    public static String getGradesAndBranches(SeparatedQuizRepository repository, ObjectId id, ObjectId owner) {
        try {
            return QuizController.gradesAndBranches(
                    subjects(hasImmutableMetadataAccess(repository, owner, id))
            );
        }
        catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String getPDFQuizSubjects(SeparatedQuizRepository repository, ObjectId id, ObjectId owner) {
        try {
            ImmutableExamMetadata metadata = pdf(repository, owner, id, false);
            List<Object> ids = subjects(metadata);
            JSONObject data = new JSONObject();
            if (ids.isEmpty()) data.put("subjects", new JSONArray()).put("choicesCount", new JSONArray());
            else data.put("subjects", subjectRepository.findByIds(ids, true, null).stream().map(row -> row.getString("name")).collect(Collectors.toList()))
                    .put("choicesCounts", metadata.getQuestions().getChoicesCounts());
            return generateSuccessMsg(data);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String getPDFQuizInfo(SeparatedQuizRepository repository, ObjectId id, ObjectId owner) {
        try {
            ImmutableExamMetadata metadata = pdf(repository, owner, id, false);
            ExamQuestionsView questions = metadata.getQuestions();
            List<Object> ids = subjects(metadata);
            JSONObject data = new JSONObject().put("subjects", new JSONArray());
            if (!ids.isEmpty()) {
                List<Document> rows = subjectRepository.findByIds(ids, true, null);
                data.put("subjects", rows.stream().map(row -> row.get("_id").toString()).collect(Collectors.toList()));
                data.put("grades", rows.stream().map(row -> row.get("grade", Document.class).get("_id").toString()).collect(Collectors.toList()));
                data.put("lessons", rows.stream().map(row -> row.get("lesson", Document.class).get("_id").toString()).collect(Collectors.toList()));
            }
            data.put("choicesCounts", questions == null || questions.getChoicesCounts() == null ? new JSONArray() : new JSONArray(questions.getChoicesCounts()));
            data.put("answers", questions == null || questions.getAnswers() == null ? new JSONArray() : new JSONArray((List<?>) questions.getAnswers()));
            data.put("marks", questions == null || questions.getMarks() == null ? new JSONArray() : new JSONArray(questions.getMarks()));
            return generateSuccessMsg(data);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String setPDFQuizInfo(SeparatedQuizRepository repository, ObjectId id, ObjectId owner, JSONArray rows) {
        try {
            ImmutableExamMetadata metadata = pdf(repository, owner, id, true);
            if (metadata.getQuestionCount() == null || metadata.getQuestionCount() == 0) {
                return generateErr("لطفا ابتدا تعداد سوالات را وارد نمایید");
            }
            if (rows.length() != metadata.getQuestionCount()) {
                return generateErr("تعداد رکوردها با تعداد سوالات برابر نمی باشد");
            }

            List<Object> ids = new ArrayList<>();
            List<Integer> choices = new ArrayList<>(), answers = new ArrayList<>();
            List<Number> marks = new ArrayList<>();

            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                String subject = row.getString("subject");
                int count = row.getInt("choicesCount"), answer = row.getInt("ans"), mark = row.getInt("mark");
                if (!ObjectId.isValid(subject) || count < 2 || count > 7 || answer < 1 || answer > count || mark < 1)
                    return generateErr("اطلاعات وارد شده نامعتبر است");

                ids.add(new ObjectId(subject)); choices.add(count); answers.add(answer); marks.add(mark);
            }

            if (subjectRepository.findByIds(ids, true, JUST_ID) == null) {
                return generateErr("اطلاعات وارد شده نامعتبر است");
            }

            ExamQuestions questions = metadata.getQuestions() == null
                    ? new ExamQuestions() :
                    metadata.mutableCopy().getQuestions();

            questions.setSubjects(ids);
            questions.setChoicesCounts(choices);
            questions.setAnswers(answers);
            questions.setMarks(marks);

            repository.updateSettings(id, new Document("questions", questions.toMap()));
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String setPDFQuizSubjectsAndChoicesCount(SeparatedQuizRepository repository, ObjectId id, MultipartFile file, ObjectId owner) {
        if (file == null) return JSON_NOT_VALID_PARAMS;
        if (FileUtils.uploadExcelFile(file) == null) return generateErr("فرمت فایل موردنظر معتبر نمی باشد.");
        String temporary = null;
        try {
            ImmutableExamMetadata metadata = pdf(repository, owner, id, true);
            if (metadata.getQuestionCount() == null || metadata.getQuestionCount() == 0) {
                return generateErr("لطفا ابتدا تعداد سوالات را وارد نمایید");
            }

            temporary = FileUtils.uploadTempFile(file);
            if (temporary == null) return JSON_UNKNOWN_UPLOAD_FILE;

            ArrayList<Row> rows = Excel.read(temporary);
            if (rows == null || rows.isEmpty()) return generateErr("File is not valid");

            rows.remove(0);
            if (rows.size() != metadata.getQuestionCount()) return generateErr("تعداد مباحث با تعداد سوالات برابر نمی باشد");

            List<String> codes = new ArrayList<>();
            List<Integer> choices = new ArrayList<>();
            List<Number> marks = new ArrayList<>();
            for (Row row : rows) {
                codes.add(String.format("%03d", (int) Excel.getCellValue(row.getCell(1))));
                int count = (int) Excel.getCellValue(row.getCell(2));
                if (count < 2 || count > 6) return generateErr("تعداد گزینه ها باید بین 2 و 6 باشد");
                choices.add(count); marks.add(count - 1);
            }

            Map<String, Object> byCode = new HashMap<>();
            for (Document row : subjectRepository.find(
                    in("code", codes), new Document("code", 1)
            )) {
                byCode.put(row.getString("code"), row.get("_id"));
            }

            List<Object> ids = new ArrayList<>();
            for (String code : codes) {
                if (!byCode.containsKey(code)) return generateErr("کد " + Integer.parseInt(code) + " معتبر نمی باشد");
                ids.add(byCode.get(code));
            }

            ExamQuestions questions = metadata.getQuestions() == null ? new ExamQuestions() : metadata.mutableCopy().getQuestions();
            questions.setSubjects(ids); questions.setChoicesCounts(choices); questions.setMarks(marks);
            repository.updateSettings(id, new Document("questions", questions.toMap()));
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
        finally { if (temporary != null) FileUtils.removeTempFile(temporary); }
    }

    public static String setPDFQuizAnswerSheet(SeparatedQuizRepository repository, ObjectId id, ObjectId owner, JSONArray values) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
            if (metadata.getQuestionCount() == null) {
                return generateErr("ابتدا باید تعداد سوالات را وارد نمایید");
            }

            if (metadata.getQuestionCount() != values.length()) {
                return generateErr("تعداد پاسخ ها معتبر نمی باشد.");
            }

            List<Integer> answers = new ArrayList<>();
            for (int i = 0; i < values.length(); i++) {
                answers.add(values.getInt(i));
            }

            ExamQuestions questions = metadata.getQuestions() == null
                    ? new ExamQuestions()
                    : metadata.mutableCopy().getQuestions();

            questions.setAnswers(answers);
            repository.updateSettings(id, new Document("questions", questions.toMap()));
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    @SuppressWarnings("unchecked")
    public static String getPDFQuizAnswerSheet(SeparatedQuizRepository repository, ObjectId id) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, null, id);
            ExamQuestionsView questions = metadata.getQuestions();
            List<Integer> answers = questions == null || questions.getAnswers() == null
                    ? new ArrayList<>()
                    : new ArrayList<>((List<Integer>) questions.getAnswers());

            if (answers.isEmpty() && metadata.getQuestionCount() == null) {
                return generateErr("ابتدا باید تعداد سوالات را وارد نمایید");
            }

            if (answers.isEmpty()) {
                answers.addAll(Collections.nCopies(metadata.getQuestionCount(), 0));
            }

            List<Number> marks = questions == null || questions.getMarks() == null
                    ? new ArrayList<>()
                    : new ArrayList<>(questions.getMarks());

            while (marks.size() < answers.size()) {
                marks.add(3);
            }

            ExamReportData report = repository.report(id, new Document("question_stat", 1));
            List<Binary> statistics = report == null ? null : (List<Binary>) report.getQuestionStat();

            if (statistics != null && statistics.size() != answers.size()) {
                statistics = null;
            }

            JSONArray data = new JSONArray();
            fillWithAnswerSheetDataPDFQuiz(data, statistics, answers, marks, questions.getChoicesCounts());
            return generateSuccessMsg(data);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }
}
