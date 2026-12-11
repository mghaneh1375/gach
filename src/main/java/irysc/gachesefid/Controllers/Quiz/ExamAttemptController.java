package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Controllers.Question.Utilities;
import irysc.gachesefid.Dto.Quiz.ExamResponses;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.QuestionType;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.LaunchMode;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.types.Binary;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.generateErr;
import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;
import static irysc.gachesefid.Utility.Utility.printException;
import static irysc.gachesefid.Utility.Utility.getSolarDate;
import static irysc.gachesefid.Main.GachesefidApplication.questionRepository;
import static com.mongodb.client.model.Filters.in;

/** Student attempt operations over the current exam models. */
public final class ExamAttemptController {
    private ExamAttemptController() { }

    private static ExamRecord enrolled(SeparatedQuizRepository repository, ObjectId exam, ObjectId user) throws InvalidFieldsException {
        ExamRecord record = repository.attempt(exam, user);
        if (record == null) throw new InvalidFieldsException(JSON_NOT_VALID_ID);
        if (!Boolean.TRUE.equals(record.getMetadata().getVisibility()) || record.getStudents().isEmpty())
            throw new InvalidFieldsException(JSON_NOT_ACCESS);
        return record;
    }

    private static long revision(ExamAttemptData attempt) {
        return attempt.getAnswersRevision() == null ? 0L : attempt.getAnswersRevision().longValue();
    }

    private static String error(String code, String message) { return generateErr(message, new PairValue("code", code)); }

    private static String prepare(ExamAttemptData attempt, JSONObject submission) {
        if (!(submission.opt("baseRevision") instanceof Number) || submission.optLong("baseRevision", -1) < 0 ||
                submission.getDouble("baseRevision") != submission.getLong("baseRevision") ||
                !(submission.opt("requestId") instanceof String) || submission.optString("requestId").isEmpty() ||
                submission.optString("requestId").length() > 100
        )
            return error("INVALID_SUBMISSION", "نسخه پاسخ‌ها و شناسه درخواست معتبر الزامی است.");

        if (submission.getString("requestId").equals(attempt.getLastAnswerRequest())) {
            return generateSuccessMsg("saved", true, new PairValue("revision", revision(attempt)),
                    new PairValue("requestId", attempt.getLastAnswerRequest()), new PairValue("savedAt", attempt.getFinishAt()), new PairValue("refresh", 3));
        }
        if (submission.getLong("baseRevision") != revision(attempt)) {
            return error("CONFLICT", "پاسخ‌ها تغییر کرده‌اند. لطفاً پاسخ‌های ذخیره‌شده را دریافت و بررسی کنید.");
        }

        attempt.setLastAnswerRequest(submission.getString("requestId"));
        attempt.setAnswersRevision(revision(attempt) + 1);
        return null;
    }

    private static int remaining(ExamMetadata exam, ExamAttemptData attempt, boolean delay) throws InvalidFieldsException {
        if (exam.getLaunchMode() == LaunchMode.PHYSICAL) throw new InvalidFieldsException("این آزمون به صورت حضوری برگزار می شود");
        long grace = delay ? 300000L : 0L;
        long now = System.currentTimeMillis();
        long end = exam.getEnd() == null ? -1 : exam.getEnd() + grace;
        if (exam.getStart() != null && (exam.getStart() > now || end < now))
            throw new InvalidFieldsException("در زمان ارزیابی قرار نداریم.");

        if (Boolean.TRUE.equals(exam.getQrNeeded())) return -1;
        int duration = ExamResponses.duration(exam);
        long started = attempt.getStartAt() == null ? now : attempt.getStartAt();
        int excess = exam.getEnd() == null ? 0 : (int) Math.max(0, (started + duration * 1000L - end) / 1000);
        int remaining = duration - (int) ((now - started) / 1000) - excess;
        if (remaining + grace / 1000 <= 0) throw new InvalidFieldsException("شما در این آزمون شرکت کرده اید.");
        return remaining;
    }

    public static String review(SeparatedQuizRepository repository, ObjectId exam, ObjectId viewer, boolean student) {
        try {
            ExamMetadata metadata = repository.metadata(exam);
            if (metadata == null) {
                return JSON_NOT_VALID_ID;
            }
            if (viewer != null &&
                    !viewer.equals(metadata.getCreatedBy()) &&
                    (!Boolean.TRUE.equals(metadata.getVisibility()) ||
                            !repository.isEnrolled(exam, viewer))
            ) {
                return JSON_NOT_ACCESS;
            }

            if (Boolean.FALSE.equals(metadata.getShowResultsAfterCorrection())) {
                return generateErr("زمان رویت نتایج فرانرسیده است.");
            }

            if (student &&
                    metadata.getEnd() != null &&
                    metadata.getEnd() > System.currentTimeMillis()
            ) {
                return JSON_NOT_ACCESS;
            }

            ExamRecord record = viewer == null ? null : repository.attempt(exam, viewer);
            ExamAttemptData attempt = record == null || record.getStudents().isEmpty()
                    ? new ExamAttemptData()
                    : record.getStudents().get(0).getAttempt();

            if (student &&
                    repository.type() == AllKindQuiz.OPEN && attempt.getStartAt() != null &&
                    attempt.getStartAt() + ExamResponses.duration(metadata) * 1000L > System.currentTimeMillis()
            ) {
                return generateErr("هنوز زمان مشاهده نتایج فرا نرسیده است.");
            }

            JSONArray files = new JSONArray();
            if (metadata.getAttaches() != null) {
                for (String file : metadata.getAttaches()) {
                    files.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + file);
                }
            }

            boolean pdf = Boolean.TRUE.equals(metadata.getPdfQuiz());
            JSONObject info = new JSONObject()
                    .put("title", metadata.getTitle())
                    .put("questionsNo", pdf ? metadata.getQuestionCount() : metadata.getQuestions().getIds().size())
                    .put("description", metadata.getDescriptionBefore() == null ? "" : metadata.getDescriptionBefore())
                    .put("descriptionAfter", metadata.getDescriptionAfter() == null ? "" : metadata.getDescriptionAfter())
                    .put("mode", pdf ? "pdf" : metadata.getMode() == null ? null : metadata.getMode().getName()).put("attaches", files)
                    .put("duration", ExamResponses.duration(metadata));
            return pdf ? pdfQuestions(metadata, attempt, info, true) : questions(metadata, attempt, info, metadata.getMode() == KindQuiz.TASHRIHI, true);
        } catch (Exception failure) {
            return generateErr(failure.getMessage());
        }
    }

    public static String launch(SeparatedQuizRepository repository, ObjectId exam, ObjectId user, boolean pdf) {
        try {
            ExamRecord before = enrolled(repository, exam, user);
            ExamMetadata metadata = before.getMetadata();
            ExamStudent student = before.getStudents().get(0);
            ExamAttemptData next = StorageModel.copy(student.getAttempt());
            int remaining = remaining(metadata, next, false);
            boolean fresh = next.getStartAt() == null;
            long now = System.currentTimeMillis();
            if (fresh && !Boolean.TRUE.equals(metadata.getQrNeeded())) {
                next.setStartAt(now);
            }
            next.setFinishAt(now);
            repository.saveAttempt(before, next);
            JSONArray attaches = new JSONArray();
            if (metadata.getAttaches() != null) {
                for (String file : metadata.getAttaches())
                    attaches.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + file);
            }
            boolean tashrihi = metadata.getMode() == KindQuiz.TASHRIHI;

            JSONObject info = new JSONObject().put("title", metadata.getTitle())
                    .put("id", exam.toString())
                    .put("generalMode", repository.type().getName())
                    .put("description", metadata.getDescriptionBefore() == null ? "" : metadata.getDescriptionBefore())
                    .put("mode", metadata.getMode() == null ? KindQuiz.REGULAR.getName() : metadata.getMode().getName()).put("attaches", attaches)
                    .put("refresh", new Random().nextInt(5) + 5).put("answersRevision", revision(next))
                    .put("duration", Boolean.TRUE.equals(metadata.getQrNeeded()) ? -1 : ExamResponses.duration(metadata))
                    .put("reminder", remaining).put("isNewPerson", fresh)
                    .put("questionsNo", pdf ? metadata.getQuestionCount() : metadata.getQuestions().getIds().size());

            if (!pdf) info.put("isQRNeeded", Boolean.TRUE.equals(metadata.getQrNeeded()));
            if (tashrihi && Boolean.TRUE.equals(metadata.getQrNeeded()))
                return generateSuccessMsg(new JSONObject().put("answerSheets", submissions(student.getRegistration().getAnswerFiles())).put("quizInfo", info));
            if (pdf) return pdfQuestions(metadata, next, info, false);
            return questions(metadata, next, info, tashrihi, false);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static JSONArray submissions(List<ExamAnswerFile> files) {
        JSONArray rows = new JSONArray();
        boolean accepted = false;
        if (files == null) return rows;
        for (int i = files.size() - 1; i >= 0; i--) {
            ExamAnswerFile file = files.get(i);
            JSONObject row = new JSONObject().put("stdAns", STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/studentAnswers/" + file.getFilename())
                    .put("status", file.getStatus()).put("createdAt", getSolarDate(file.getCreatedAt()))
                    .put("responseAt", file.getResponseAt() == null ? "" : getSolarDate(file.getResponseAt()))
                    .put("msg", file.getMessage() == null ? "" : file.getMessage());
            if (!accepted && "accepted".equals(file.getStatus())) { row.put("main", true); accepted = true; }
            rows.put(row);
        }
        return rows;
    }

    private static List<PairValue> decoded(ExamAttemptData attempt) {
        return attempt.getAnswers() == null || attempt.getAnswers().getEncodedAnswers() == null
                ? Collections.emptyList()
                : Utility.getAnswers(attempt.getAnswers().getEncodedAnswers().getData());
    }

    @SuppressWarnings("unchecked")
    private static String pdfQuestions(ExamMetadata metadata, ExamAttemptData attempt, JSONObject info, boolean review) {
        ExamQuestions schema = metadata.getQuestions();
        List<Integer> correct = (List<Integer>) schema.getAnswers();
        if (correct == null || correct.isEmpty()) return generateErr("لطفا ابتدا پاسخ سوالات را مشخص نمایید");
        List<PairValue> answers = decoded(attempt);
        List<Document> questions = new ArrayList<>();
        for (int i = 0; i < correct.size(); i++) questions.add(new Document("mark", schema.getMarks().get(i))
                .append("stdAns", i >= answers.size() ? "" : ((PairValue) answers.get(i).getValue()).getValue())
                .append("choicesCount", schema.getChoicesCounts().get(i)).append("answer", review ? correct.get(i) : null));
        return generateSuccessMsg(new JSONObject().put("questions", questions).put("quizInfo", info)
                .put("file", STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + metadata.getQuestionFile()));
    }

    private static String questions(ExamMetadata metadata, ExamAttemptData attempt, JSONObject info, boolean essay, boolean review) {
        ExamQuestions schema = metadata.getQuestions();
        if (schema.getMarks().size() != schema.getIds().size() || (essay && schema.getUploadableList().size() != schema.getIds().size())) return JSON_NOT_UNKNOWN;
        Map<Object, Document> byId = new HashMap<>();
        for (Document question : questionRepository.find(in("_id", schema.getIds()), null)) byId.put(question.get("_id"), question);
        ArrayList<Document> questions = new ArrayList<>();
        List<PairValue> encoded = decoded(attempt);
        List<ExamTashrihiAnswer> written = attempt.getAnswers() == null ? null : attempt.getAnswers().getTashrihiAnswers();
        for (int i = 0; i < schema.getIds().size(); i++) {
            Document source = byId.get(schema.getIds().get(i));
            if (source == null) continue;
            Document question = new Document(source).append("no", i + 1).append("mark", schema.getMarks().get(i));
            if (essay) {
                question.put("can_upload", schema.getUploadableList().get(i));
                ExamTashrihiAnswer answer = answer(written, schema.getIds().get(i));
                if (answer == null) question.append("stdAns", "").append("stdMark", 0);
                else {
                    if (review && answer.getMark() != null) question.append("stdMark", answer.getMark()).append("markDesc", answer.getMarkDescription());
                    question.put("stdAns", schema.getUploadableList().get(i) ?
                        STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/studentAnswers/" + answer.getAnswer() : answer.getAnswer());
                }
            } else {
                if (i >= encoded.size()) question.put("stdAns", "");
                else question.put("stdAns", "test".equalsIgnoreCase(question.getString("kind_question")) || !question.containsKey("kind_question") ?
                        ((PairValue) encoded.get(i).getValue()).getValue() : encoded.get(i).getValue());
            }
            questions.add(question);
        }
        return generateSuccessMsg(new JSONObject().put("questions", Utilities.convertList(questions, review, review, true, review, false, true)).put("quizInfo", info));
    }

    public static String replaceAnswers(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, ObjectId user, JSONArray values) {
        try {
            Utility.hasImmutableMetadataAccess(repository, owner, exam);
            ExamRecord before = repository.attempt(exam, user);
            if (before == null || before.getStudents().isEmpty()) return JSON_NOT_VALID_ID;
            ExamAttemptData next = StorageModel.copy(before.getStudents().get(0).getAttempt());
            if (before.getMetadata().getMode() == KindQuiz.TASHRIHI) updateEssay(before.getMetadata(), next, values);
            else next.setAnswers(encode(before.getMetadata(), values));
            next.setAnswersRevision(revision(next) + 1);
            next.unset("last_answer_request");
            next.unset("last_answer_kind");
            next.unset("last_answer_question_id");
            repository.saveAttempt(before, next);
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String getMySubmits(SeparatedQuizRepository repository, ObjectId exam, ObjectId user) {
        try {
            ExamRecord record = enrolled(repository, exam, user);
            if (record.getMetadata().getMode() != KindQuiz.TASHRIHI ||
                    !Boolean.TRUE.equals(record.getMetadata().getQrNeeded())
            ) {
                return JSON_NOT_ACCESS;
            }
            return generateSuccessMsg(submissions(record.getStudents().get(0).getRegistration().getAnswerFiles()));
        } catch (Exception failure) {
            return generateErr(failure.getMessage());
        }
    }

    public static String storeAnswers(SeparatedQuizRepository repository, ObjectId exam, ObjectId user, JSONArray values, JSONObject submission) {
        try {
            ExamRecord before = enrolled(repository, exam, user);
            ExamAttemptData next = StorageModel.copy(before.getStudents().get(0).getAttempt());
            String early = prepare(next, submission);
            if (early != null) return early;
            int remaining = remaining(before.getMetadata(), next, true);
            next.setFinishAt(System.currentTimeMillis());
            next.setLastAnswerKind("answers");
            next.unset("last_answer_question_id");
            if (before.getMetadata().getMode() == KindQuiz.TASHRIHI) updateEssay(before.getMetadata(), next, values);
            else next.setAnswers(encode(before.getMetadata(), values));
            repository.saveAttempt(before, next);
            return generateSuccessMsg("saved", true, new PairValue("revision", revision(next)),
                    new PairValue("requestId", next.getLastAnswerRequest()), new PairValue("savedAt", next.getFinishAt()),
                    new PairValue("reminder", remaining), new PairValue("refresh", 3));
        } catch (InvalidAnswer failure) {
            return generateErr(failure.index < 0 ? "تعداد پاسخ‌ها با تعداد سوالات آزمون مطابقت ندارد." : "پاسخ نامعتبر برای سوال " + (failure.index + 1),
                    new PairValue("code", "INVALID_ANSWER"), new PairValue("questionIndex", failure.index));
        } catch (ConcurrentModificationException failure) {
            return error("CONFLICT", "پاسخ‌ها تغییر کرده‌اند. لطفاً پاسخ‌های ذخیره‌شده را دریافت و بررسی کنید.");
        } catch (InvalidFieldsException failure) { return error("EXAM_UNAVAILABLE", failure.getMessage()); }
        catch (IllegalArgumentException failure) { return JSON_NOT_VALID_PARAMS; }
        catch (Exception failure) {
            printException(failure);
            return error("SAVE_FAILED", "پاسخ‌ها ذخیره نشدند. لطفاً اتصال اینترنت را بررسی و دوباره تلاش کنید.");
        }
    }

    private static final class InvalidAnswer extends RuntimeException {
        final int index;
        InvalidAnswer(int index) { this.index = index; }
    }

    private static ExamAnswers encode(ExamMetadata exam, JSONArray values) {
        boolean pdf = Boolean.TRUE.equals(exam.getPdfQuiz());
        List<PairValue> schema = pdf ? new ArrayList<>() : Utility.getAnswers(((Binary) exam.getQuestions().getAnswers()).getData());
        int count = pdf ? (exam.getQuestionCount() == null ? 0 : exam.getQuestionCount()) : schema.size();
        if (count != values.length()) throw new InvalidAnswer(-1);
        List<PairValue> answers = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            try {
                PairValue question = pdf ? new PairValue("test", new PairValue(exam.getChoicesCount() == null ?
                        exam.getQuestions().getChoicesCounts().get(i) : exam.getChoicesCount(), 0)) : schema.get(i);
                String type = question.getKey().toString();
                String value = values.get(i).toString();
                Object answer;
                if (QuestionType.TEST.getName().equalsIgnoreCase(type)) {
                    int choices = (int) ((PairValue) question.getValue()).getKey();
                    int selected = value.isEmpty() ? 0 : Integer.parseInt(value);
                    if (selected < 0 || selected > choices) throw new InvalidAnswer(i);
                    answer = new PairValue(choices, selected);
                } else if (QuestionType.SHORT_ANSWER.getName().equalsIgnoreCase(type)) answer = value.isEmpty() ? null : Double.parseDouble(value);
                else if (QuestionType.MULTI_SENTENCE.getName().equalsIgnoreCase(type)) {
                    int length = question.getValue().toString().length();
                    if (value.isEmpty()) value = "_".repeat(length);
                    if (value.length() != length || !value.matches("^[01_]+$")) throw new InvalidAnswer(i);
                    answer = value.toCharArray();
                } else answer = value;
                answers.add(new PairValue(question.getKey(), answer));
            } catch (RuntimeException failure) { throw new InvalidAnswer(i); }
        }
        return ExamAnswers.encoded(Utility.getStdAnswersByteArr(new ArrayList<>(answers)));
    }

    private static void updateEssay(ExamMetadata exam, ExamAttemptData attempt, JSONArray values) {
        ExamQuestions questions = exam.getQuestions();
        if (questions.getUploadableList().size() < values.length()) throw new IllegalArgumentException();
        Map<Object, String> updates = new LinkedHashMap<>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject row = values.getJSONObject(i);
            if (!row.has("questionId") || !row.has("answer") || !ObjectId.isValid(row.getString("questionId"))) throw new IllegalArgumentException();
            ObjectId id = new ObjectId(row.getString("questionId"));
            int index = questions.getIds().indexOf(id);
            if (index < 0 || updates.containsKey(id) || questions.getUploadableList().get(index)) throw new IllegalArgumentException();
            updates.put(id, row.getString("answer"));
        }
        List<ExamTashrihiAnswer> answers = attempt.getAnswers() == null ? new ArrayList<>() : attempt.getAnswers().getTashrihiAnswers();
        if (answers == null) throw new IllegalArgumentException();
        for (Map.Entry<Object, String> update : updates.entrySet()) {
            ExamTashrihiAnswer answer = answer(answers, update.getKey());
            if (answer == null) {
                answer = new ExamTashrihiAnswer();
                answer.setId(new ObjectId());
                answer.setQuestionId(update.getKey());
                answers.add(answer);
            }
            answer.setAnswerAt(attempt.getFinishAt());
            answer.setAnswer(update.getValue());
        }
        attempt.setAnswers(ExamAnswers.tashrihi(answers));
    }

    private static ExamTashrihiAnswer answer(List<ExamTashrihiAnswer> rows, Object question) {
        if (rows != null) for (ExamTashrihiAnswer row : rows) if (Objects.equals(row.getQuestionId(), question)) return row;
        return null;
    }

    public static String uploadAnswers(SeparatedQuizRepository repository, ObjectId exam, ObjectId question, ObjectId user,
                                       MultipartFile file, JSONObject submission) {
        String folder = IRYSCQuizRepository.FOLDER + "/studentAnswers/";
        String filename = null;
        boolean committed = false;
        try {
            ExamRecord before = enrolled(repository, exam, user);
            ExamMetadata metadata = before.getMetadata();
            ExamAttemptData next = StorageModel.copy(before.getStudents().get(0).getAttempt());
            String early = prepare(next, submission);
            if (early != null) {
                JSONObject ack = new JSONObject(early);
                if (!ack.optBoolean("saved")) return early;
                ExamTashrihiAnswer existing = next.getAnswers() == null ? null : answer(next.getAnswers().getTashrihiAnswers(),
                        next.getLastAnswerQuestionId() == null ? question : next.getLastAnswerQuestionId());
                if (existing == null) return error("INVALID_SUBMISSION", "شناسه درخواست مربوط به بارگذاری این سوال نیست.");
                ack.put("url", STATICS_SERVER + folder + existing.getAnswer());
                return generateSuccessMsg(ack);
            }
            int remaining = remaining(metadata, next, true);
            if (metadata.getMode() != KindQuiz.TASHRIHI) return JSON_NOT_ACCESS;
            int index = metadata.getQuestions().getIds().indexOf(question);
            if (index < 0) throw new InvalidFieldsException("اطلاعات ارسال‌شده معتبر نیست.");
            if (!metadata.getQuestions().getUploadableList().get(index)) throw new InvalidFieldsException("شما اجازه بارگذاری پاسخ این سوال را ندارید.");
            if (file == null || file.getSize() > ONE_MB * 5) throw new InvalidFieldsException("حداکثر سایز قابل بارگذاری در این قسمت 5MB می باشد.");
            if (FileUtils.checkImageFile(file) == null) throw new InvalidFieldsException("تنها عکس می توان در این قسمت بارگذاری کرد.");
            filename = FileUtils.uploadFile(file, folder);
            if (filename == null) throw new InvalidFieldsException("بارگذاری فایل ناموفق بود");
            List<ExamTashrihiAnswer> answers = next.getAnswers() == null ? new ArrayList<>() : next.getAnswers().getTashrihiAnswers();
            ExamTashrihiAnswer answer = answer(answers, question);
            String previous = answer == null ? null : answer.getAnswer();
            if (answer == null) {
                answer = new ExamTashrihiAnswer();
                answer.setId(new ObjectId());
                answer.setQuestionId(question);
                answer.setType("file");
                answers.add(answer);
            }
            long now = System.currentTimeMillis();
            answer.setAnswer(filename);
            answer.setAnswerAt(now);
            next.setAnswers(ExamAnswers.tashrihi(answers));
            next.setFinishAt(now);
            next.setLastAnswerKind("upload");
            next.setLastAnswerQuestionId(question);
            repository.saveAttempt(before, next);
            committed = true;
            if (previous != null && !previous.isEmpty() && !previous.equals(filename)) FileUtils.removeFile(previous, folder);
            return generateSuccessMsg(new JSONObject().put("revision", revision(next)).put("saved", true)
                    .put("requestId", next.getLastAnswerRequest()).put("reminder", remaining).put("url", STATICS_SERVER + folder + filename));
        } catch (ConcurrentModificationException failure) { return error("CONFLICT", "پاسخ‌ها تغییر کرده‌اند. لطفاً پاسخ‌های ذخیره‌شده را دریافت و بررسی کنید."); }
        catch (InvalidFieldsException failure) { return error("EXAM_UNAVAILABLE", failure.getMessage()); }
        catch (Exception failure) {
            printException(failure);
            return error("SAVE_FAILED", "فایل ذخیره نشد. لطفاً اتصال اینترنت را بررسی و دوباره تلاش کنید.");
        } finally { if (!committed && filename != null) FileUtils.removeFile(filename, folder); }
    }
}
