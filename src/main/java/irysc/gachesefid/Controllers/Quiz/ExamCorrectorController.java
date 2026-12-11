package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Controllers.Question.Utilities;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import java.util.stream.Collectors;
import static irysc.gachesefid.Controllers.Quiz.Utility.hasMetadataAccess;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.*;

/** Corrector assignments and marking over native metadata, registrations and attempts. */
public final class ExamCorrectorController {
    private ExamCorrectorController() { }

    private static <T> List<T> list(List<T> values) { return values == null ? Collections.emptyList() : values; }

    private static List<ExamTashrihiAnswer> answers(ExamStudent student) {
        return student.getAttempt().getAnswers() == null
                ? Collections.emptyList()
                : list(student.getAttempt().getAnswers().getTashrihiAnswers());
    }

    private static ExamCorrector assigned(ExamMetadata metadata, ObjectId viewer) {
        if (metadata.getMode() != KindQuiz.TASHRIHI) {
            throw new IllegalArgumentException(JSON_NOT_VALID_ID);
        }

        if (viewer == null || viewer.equals(metadata.getCreatedBy())) {
            return null;
        }

        return corrector(metadata, viewer);
    }

    private static void checkAccess(ExamCorrector corrector, ObjectId student, ObjectId question) {
        if (corrector != null &&
                !list(corrector.getStudents()).contains(student) &&
                !list(corrector.getQuestions()).contains(question)
        ) {
            throw new IllegalArgumentException(JSON_NOT_ACCESS);
        }
    }

    private static ExamCorrector corrector(ExamMetadata metadata, ObjectId id) {
        return list(metadata.getCorrectors())
                .stream().filter(row -> id.equals(row.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(JSON_NOT_ACCESS));
    }

    private static void save(SeparatedQuizRepository repository, ExamMetadata metadata) {
        repository.updateSettings(metadata.getId(),
                new Document("correctors",
                        list(metadata.getCorrectors())
                                .stream()
                                .map(StorageModel::toMap)
                                .collect(Collectors.toList())
                )
        );
    }

    private static JSONObject quizInfo(SeparatedQuizRepository repository, ExamMetadata metadata) {
        JSONArray files = new JSONArray();
        for (String file : list(metadata.getAttaches())) {
            files.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + file);
        }

        return new JSONObject()
                .put("title", metadata.getTitle())
                .put("id", metadata.getId().toString())
                .put("generalMode", repository.type().getName())
                .put("questionsNo", metadata.getQuestions().getIds().size())
                .put("description", metadata.getDescriptionBefore() == null ? "" : metadata.getDescriptionBefore())
                .put("descriptionAfter", metadata.getDescriptionAfter() == null ? "" : metadata.getDescriptionAfter()).put("mode", metadata.getMode() == null ? null : metadata.getMode().getName())
                .put("attaches", files);
    }

    public static String correctors(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam) {
        try {
            ExamMetadata metadata = hasMetadataAccess(repository, owner, exam);
            JSONArray rows = new JSONArray();
            for (ExamCorrector corrector : list(metadata.getCorrectors())) {
                Document user = userRepository.findById((ObjectId) corrector.getUserId());
                if (user == null) continue;
                rows.put(new JSONObject()
                        .put("id", corrector.getId().toString())
                        .put("name", user.getString("first_name") + " " + user.getString("last_name"))
                        .put("questions", list(corrector.getQuestions()).size()).put("students", list(corrector.getStudents()).size()));
            }
            return generateSuccessMsg(rows);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String setCorrectors(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, JSONArray items) {
        try {
            ExamMetadata metadata = hasMetadataAccess(repository, owner, exam);
            if (metadata.getMode() != KindQuiz.TASHRIHI) return JSON_NOT_ACCESS;
            Set<ObjectId> enrolled = repository.enrolledUsers(exam);
            List<ExamCorrector> rows = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                ObjectId teacher = new ObjectId(item.getString("teacherId"));
                if (userRepository.findById(teacher) == null) continue;
                ExamCorrector row = new ExamCorrector(); row.setId(new ObjectId()); row.setUserId(teacher);
                if (item.has("questionIds")) row.setQuestions(selected(item.getJSONArray("questionIds"), metadata.getQuestions().getIds()));
                if (item.has("studentIds")) row.setStudents(selected(item.getJSONArray("studentIds"), enrolled));
                rows.add(row);
            }
            metadata.setCorrectors(rows); save(repository, metadata); return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static List<Object> selected(JSONArray items, Collection<?> allowed) {
        List<Object> rows = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            String value = items.getString(i);
            if (ObjectId.isValid(value) && allowed.contains(new ObjectId(value)) && !rows.contains(new ObjectId(value))) rows.add(new ObjectId(value));
        }
        return rows;
    }

    private static String assign(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, ObjectId id, JSONArray items, boolean questions) {
        try {
            ExamMetadata metadata = hasMetadataAccess(repository, owner, exam);
            ExamCorrector target = corrector(metadata, id);
            List<Object> wanted = selected(items, questions ? metadata.getQuestions().getIds() : repository.enrolledUsers(exam));
            JSONArray done = new JSONArray(), skipped = new JSONArray();
            for (int i = 0; i < items.length(); i++) {
                if (ObjectId.isValid(items.getString(i)) && wanted.contains(new ObjectId(items.getString(i)))) done.put(items.getString(i));
                else skipped.put(i + 1);
            }
            for (ExamCorrector other : list(metadata.getCorrectors())) {
                if (other == target) continue;
                List<Object> remaining = new ArrayList<>(questions ? list(other.getQuestions()) : list(other.getStudents()));
                remaining.removeAll(wanted);
                if (questions) other.setQuestions(remaining); else other.setStudents(remaining);
            }
            if (questions) target.setQuestions(wanted); else target.setStudents(wanted);
            save(repository, metadata); return returnAddResponse(skipped, done);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }
    public static String setCorrectorByStudentMode(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, ObjectId id, JSONArray items) {
        return assign(repository, owner, exam, id, items, false);
    }
    public static String setCorrectorByQuestionMode(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, ObjectId id, JSONArray items) {
        return assign(repository, owner, exam, id, items, true);
    }

    public static String corrector(SeparatedQuizRepository repository, ObjectId owner, ObjectId exam, ObjectId id) {
        try {
            ExamMetadata metadata = hasMetadataAccess(repository, owner, exam);
            ExamCorrector corrector = corrector(metadata, id);
            ExamRecord record = repository.attempts(exam);
            int marked = 0;
            for (ExamStudent student : record.getStudents()) for (ExamTashrihiAnswer answer : answers(student))
                if (answer.getMark() != null && (list(corrector.getStudents()).contains(student.getId()) || list(corrector.getQuestions()).contains(answer.getQuestionId()))) marked++;
            int students = list(corrector.getStudents()).size(), questions = list(corrector.getQuestions()).size();
            int total = students * metadata.getQuestions().getIds().size() + questions * record.getStudents().size() - students * questions;
            return generateSuccessMsg(new JSONObject().put("allQuestions", total).put("allMarked", marked));
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String getMyMarkList(SeparatedQuizRepository repository, ObjectId viewer, ObjectId exam, String mode) {
        try {
            if (!"student".equals(mode) && !"question".equals(mode)) return JSON_NOT_VALID_PARAMS;
            ExamRecord record = repository.attempts(exam);
            if (record == null) return JSON_NOT_VALID_ID;
            ExamCorrector corrector = assigned(record.getMetadata(), viewer);
            if (corrector == null) return JSON_NOT_ACCESS;
            JSONArray rows = new JSONArray();
            if ("student".equals(mode)) {
                for (ExamStudent student : record.getStudents()) {
                    if (!list(corrector.getStudents()).contains(student.getId())) continue;
                    Document profile = userRepository.findById((ObjectId) student.getId());
                    if (profile == null) continue;
                    JSONObject row = new JSONObject().put("allMarked", answers(student).isEmpty() || Boolean.TRUE.equals(student.getRegistration().getAllMarked()))
                            .put("totalMark", student.getRegistration().getTotalMark() == null ? 0 : student.getRegistration().getTotalMark());
                    fillJSONWithUser(row, profile); rows.put(row);
                }
            } else {
                for (Object question : list(corrector.getQuestions())) {
                    int index = record.getMetadata().getQuestions().getIds().indexOf(question);
                    if (index < 0) continue;
                    int total = 0, marked = 0;
                    for (ExamStudent student : record.getStudents()) for (ExamTashrihiAnswer answer : answers(student)) {
                        if (!question.equals(answer.getQuestionId())) continue;
                        total++; if (answer.getMark() != null) marked++;
                    }
                    rows.put(new JSONObject().put("id", question.toString()).put("no", index + 1).put("allMarked", marked).put("total", total)
                            .put("mark", record.getMetadata().getQuestions().getMarks().get(index)));
                }
            }
            return generateSuccessMsg(rows);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String getMyMarkListForSpecificStudent(SeparatedQuizRepository repository, ObjectId viewer, ObjectId exam, ObjectId user) {
        try {
            ExamRecord record = repository.attempt(exam, user);
            if (record == null || record.getStudents().isEmpty()) return JSON_NOT_VALID_ID;
            ExamCorrector corrector = assigned(record.getMetadata(), viewer);
            if (corrector != null && !list(corrector.getStudents()).contains(user)) return JSON_NOT_ACCESS;
            return studentSheet(repository, record, user, true);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static String studentSheet(SeparatedQuizRepository repository, ExamRecord record, ObjectId user, boolean profile) {
        ExamMetadata metadata = record.getMetadata();
        ExamStudent student = record.getStudents().get(0);
        Document person = userRepository.findById(user);
        if (person == null) return JSON_NOT_VALID_ID;
        JSONArray questions = Utility.getTashrihiQuestions(true, true, Boolean.TRUE.equals(metadata.getQrNeeded()), new Document(metadata.getQuestions().toMap()),
                answers(student).stream().map(answer -> new Document(answer.toMap())).collect(Collectors.toList()), IRYSCQuizRepository.FOLDER);
        JSONObject response = new JSONObject().put("allMarked", Boolean.TRUE.equals(student.getRegistration().getAllMarked()))
                .put("quizInfo", quizInfo(repository, metadata).put("totalMark", student.getRegistration().getTotalMark())).put("answers", questions);
        if (profile) response.put("student", new JSONObject().put("id", user.toString()).put("name", person.getString("first_name") + " " + person.getString("last_name")));
        return generateSuccessMsg(response);
    }

    public static String getMyMarks(SeparatedQuizRepository repository, ObjectId exam, ObjectId user) {
        try {
            ExamRecord record = repository.attempt(exam, user);
            if (record == null || record.getStudents().isEmpty() || !Boolean.TRUE.equals(record.getMetadata().getVisibility())) return JSON_NOT_ACCESS;
            if (!Boolean.TRUE.equals(record.getStudents().get(0).getRegistration().getAllMarked())) return generateErr("پاسخبرگ شما هنوز تصحیح نشده است");
            return studentSheet(repository, record, user, false);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String getMyMarkListForSpecificQuestion(SeparatedQuizRepository repository, ObjectId viewer, ObjectId exam, ObjectId question) {
        try {
            ExamRecord record = repository.attempts(exam);
            if (record == null) return JSON_NOT_VALID_ID;
            ExamMetadata metadata = record.getMetadata();
            ExamCorrector corrector = assigned(metadata, viewer);
            if (corrector != null && !list(corrector.getQuestions()).contains(question)) return JSON_NOT_ACCESS;
            int index = metadata.getQuestions().getIds().indexOf(question);
            if (index < 0) return JSON_NOT_VALID_ID;
            Document source = questionRepository.findById(question);
            if (source == null) return JSON_NOT_VALID_ID;
            JSONObject template = Utilities.convertList(new ArrayList<>(Collections.singletonList(source)), true, true, true, true, true, true).getJSONObject(0);
            JSONArray rows = new JSONArray(); boolean allMarked = true;
            for (ExamStudent student : record.getStudents()) for (ExamTashrihiAnswer answer : answers(student)) {
                if (!question.equals(answer.getQuestionId())) continue;
                Document profile = userRepository.findById((ObjectId) student.getId());
                if (profile == null) continue;
                String content = answer.getAnswer() == null ? "" : answer.getAnswer();
                if ("file".equals(answer.getType()) && !content.isEmpty()) content = STATICS_SERVER + (Boolean.TRUE.equals(metadata.getQrNeeded()) ? "/" : IRYSCQuizRepository.FOLDER + "/studentAnswers/") + content;
                JSONObject response = new JSONObject().put("id", answer.getId().toString()).put("answerAt", answer.getAnswerAt() == null ? "" : getSolarDate(answer.getAnswerAt()))
                        .put("mark", answer.getMark() == null ? -1 : answer.getMark()).put("markDesc", answer.getMarkDescription() == null ? "" : answer.getMarkDescription()).put("answer", content);
                if ("file".equals(answer.getType())) response.put("type", "file");
                if (answer.getMark() == null) allMarked = false;
                rows.put(new JSONObject(template.toString()).put("mark", metadata.getQuestions().getMarks().get(index)).put("stdAns", response)
                        .put("student", new JSONObject().put("id", student.getId().toString()).put("name", profile.getString("first_name") + " " + profile.getString("last_name"))));
            }
            return generateSuccessMsg(new JSONObject().put("allMarked", allMarked).put("quizInfo", quizInfo(repository, metadata)).put("qIdx", index + 1).put("answers", rows));
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String setMark(SeparatedQuizRepository repository, ObjectId viewer, ObjectId exam, ObjectId question, ObjectId user, JSONObject data) {
        try {
            ExamMetadata metadata = repository.metadata(exam);
            if (metadata == null) return JSON_NOT_VALID_ID;
            checkAccess(assigned(metadata, viewer), user, question);
            if (!DEV_MODE && metadata.getEnd() != null && metadata.getEnd() > System.currentTimeMillis()) return generateErr("آزمون موردنظر هنوز به اتمام نرسیده است.");
            repository.markAnswer(exam, user, question, data.getNumber("mark").doubleValue(), data.optString("description", ""));
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }
}
