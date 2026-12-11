package irysc.gachesefid.DB;

import irysc.gachesefid.Service.Quiz.ExamReadCache;
import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.conversions.Bson;
import irysc.gachesefid.Dto.Report.BuyReport.BuyerInfoDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import static irysc.gachesefid.Main.GachesefidApplication.objectMapper;

import org.bson.Document;
import lombok.Value;
import org.bson.types.ObjectId;
import irysc.gachesefid.Dto.Quiz.ExamParticipant;
import irysc.gachesefid.Dto.Quiz.ExamParticipantPage;
import irysc.gachesefid.Dto.Quiz.ExamPurchase;
import irysc.gachesefid.Dto.Quiz.ExamRating;

import java.util.*;

/** Typed exam operations; persistence uses separated collections. */
public abstract class SeparatedQuizRepository  {
    private final AllKindQuiz examType;
    private final ExamReadCache readCache;
    private static final Set<String> PROTECTED_METADATA_FIELDS = Set.of(
            "_id", "report_version", "registered", "rate", "rate_count", "created_by", "created_at"
    );
    private static final Set<String> SETTINGS_FIELDS = StorageModel.fieldNames(ExamMetadata.class);
    static {
        SETTINGS_FIELDS.removeAll(PROTECTED_METADATA_FIELDS);
        SETTINGS_FIELDS.addAll(Arrays.asList("database", "paper_theme", "per_team", "max_teams", "max_try", "should_complete", "top_students_gift_coin", "top_students_gift_money"));
        for (String field : StorageModel.fieldNames(ExamQuestions.class)) SETTINGS_FIELDS.add("questions." + field);
    }


    protected SeparatedQuizRepository(AllKindQuiz type, ExamReadCache readCache) {
        if (type != AllKindQuiz.OPEN && type != AllKindQuiz.IRYSC)
            throw new IllegalArgumentException("نوع آزمون برای این مخزن معتبر نیست.");
        examType = type;
        this.readCache = Objects.requireNonNull(readCache);
    }

    private ExamStorage storage() { return GachesefidApplication.examStorage; }

    /** Shared immutable snapshot; pure metadata reads do not acquire an exam lock. */
    public ImmutableExamMetadata immutableMetadata(Object id) {
        return readCache.metadata(examType, id);
    }

    /** Matching exams appear once in requested ID order; cached entries are shared with single-ID reads. */
    public List<ImmutableExamMetadata> immutableMetadataByIds(Collection<?> ids) {
        return readCache.metadataByIds(examType, ids);
    }

    /** Isolated mutable snapshot for attempt/report assembly and remaining document callers. */
    public ExamMetadata metadata(Object id) {
        synchronized (storage().lock(id)) {
            ImmutableExamMetadata snapshot = immutableMetadata(id);
            return snapshot == null ? null : snapshot.mutableCopy();
        }
    }

    public List<String> tags() { return readCache.tags(examType); }

    public AllKindQuiz type() { return examType; }

    public void create(ExamMetadata metadata) {
        if (metadata.getId() == null) metadata.setId(new ObjectId());
        if (metadata.getRegistered() == null) metadata.setRegistered(0);
        synchronized (storage().lock(metadata.getId())) {
            try { storage().insertMetadata(examType, metadata); }
            finally { clearFromCache(metadata.getId()); }
        }
    }

    /** Updates only the requested settings. Overlapping edits to the same field use the latest save. */
    public void updateSettings(Object id, Map<String, ?> values, String... unsetFields) {
        for (String field : values.keySet()) {
            if (!SETTINGS_FIELDS.contains(field)) {
                throw new IllegalArgumentException("فیلد آزمون قابل ویرایش نیست: " + field);
            }
        }

        for (String field : unsetFields) {
            if (!SETTINGS_FIELDS.contains(field)) {
                throw new IllegalArgumentException("فیلد آزمون قابل ویرایش نیست: " + field);
            }
        }

        if (values.isEmpty() && unsetFields.length == 0) return;
        synchronized (storage().lock(id)) {
            try { storage().updateMetadataFields(examType, id, values, Arrays.asList(unsetFields)); }
            finally { clearFromCache(id); }
        }
    }

    public List<ExamMetadata> metadata(Bson filter, Bson projection, Bson order, int skip, int limit) {
        return storage().findMetadata(examType, filter, projection, order, skip, limit);
    }

    public List<ExamSummary> summaries(Bson filter, Bson projection, Bson order, int skip, int limit) {
        return storage().summaries(examType, filter, projection, order, skip, limit, false);
    }

    public List<ExamSummary> readySummaries(Bson filter, Bson projection, Bson order) {
        return storage().summaries(examType, filter, projection, order, 0, 0, true);
    }

    public int countMetadata(Bson filter) {
        return (int) storage().metadataCollection(examType).countDocuments(filter == null ? new Document() : filter);
    }

    public Set<ObjectId> enrolledUsers(ObjectId id) {
        return storage().enrolledUsers(examType, id);
    }

    public Set<ObjectId> enrolledExams(ObjectId user) {
        return storage().enrolledExams(examType, user);
    }

    public MarkingProgress markingProgress(Object id, ExamCorrectorView corrector) {
        return storage().markingProgress(examType, id, corrector);
    }

    @Value
    public static class MarkingProgress {
        int assigned;
        int marked;
    }

    public int registrationCount(ObjectId id) { return storage().registrationCount(examType, id); }

    public Map<Object, Integer> markedQuestionCounts(ObjectId id) { return storage().markedQuestionCounts(examType, id); }

    public boolean isEnrolled(Object id, Object user) {
        return storage().isEnrolled(examType, id, user);
    }

    public boolean hasEnrollments(Object user) {
        return storage().hasEnrollments(examType, user);
    }

    public List<ExamRating> ratings(ObjectId id) { return storage().ratingRows(examType, id); }

    public boolean rate(ObjectId id, ObjectId user, int value) {
        if (value < 1 || value > 5) throw new IllegalArgumentException("امتیاز معتبر نیست.");
        synchronized (storage().lock(id)) {
            ExamMetadata metadata = storage().findExamMetadata(examType, id);
            if (metadata == null || !storage().isEnrolled(examType, id, user)) return false;
            ExamFeedbackData rating = new ExamFeedbackData();
            rating.setRate(value);
            rating.setRateAt(System.currentTimeMillis());
            storage().saveRating(examType, id, user, rating);
            storage().refreshRatingSummary(examType, id, metadata);
            try { storage().replaceMetadata(examType, metadata); }
            finally { clearFromCache(id); }
            return true;
        }
    }

    public boolean removeStudent(ObjectId id, ObjectId user) {
        synchronized (storage().lock(id)) {
            ExamMetadata metadata = storage().findExamMetadata(examType, id);
            if (metadata == null || !storage().isEnrolled(examType, id, user)) return false;
            storage().deleteStudent(examType, id, user);
            metadata.setRegistered(storage().registrationCount(examType, id));
            storage().refreshRatingSummary(examType, id, metadata);
            try { storage().replaceMetadata(examType, metadata); }
            finally { clearFromCache(id); }
            return true;
        }
    }

    public boolean delete(ExamMetadata before, boolean requireEmpty) {
        synchronized (storage().lock(before.getId())) {
            ExamMetadata current = storage().findExamMetadata(examType, before.getId());
            if (current == null) return false;
            if (!current.equals(before)) conflict();
            if (requireEmpty && storage().registrationCount(examType, before.getId()) > 0) return false;
            try { storage().deleteExam(examType, before.getId()); }
            finally { clearFromCache(before.getId()); }
            return true;
        }
    }

    public boolean register(ObjectId id, ObjectId user, int paid, long registeredAt) {
        synchronized (storage().lock(id)) {
            ExamMetadata metadata = storage().findExamMetadata(examType, id);
            if (metadata == null || storage().isEnrolled(examType, id, user)) return false;
            ExamStudent student = new ExamStudent();
            student.setId(user);
            student.getRegistration().setPaid(paid);
            student.getRegistration().setRegisterAt(registeredAt);
            if (Boolean.TRUE.equals(metadata.getPermute())) student.getRegistration().setQuestionIndices(new ArrayList<>());
            if (metadata.getMode() == KindQuiz.TASHRIHI) {
                student.getRegistration().setAllMarked(false);
                student.getAttempt().setAnswers(ExamAnswers.tashrihi(Collections.emptyList()));
            } else student.getAttempt().setAnswers(ExamAnswers.encoded(new byte[0]));
            storage().saveStudent(examType, id, student);
            metadata.setRegistered(storage().registrationCount(examType, id));
            try { storage().replaceMetadata(examType, metadata); }
            finally { clearFromCache(id); }
            return true;
        }
    }

    public ExamRecord attempt(ObjectId id, ObjectId user) {
        synchronized (storage().lock(id)) { return storage().readAttempts(examType, metadata(id), user); }
    }

    public void saveAttempt(ExamRecord before, ExamAttemptData after) {
        if (before.getStudents().size() != 1) throw new IllegalArgumentException("پاسخ یک دانش‌آموز الزامی است.");
        ObjectId id = (ObjectId) before.getMetadata().getId();
        ExamStudent previous = before.getStudents().get(0);
        synchronized (storage().lock(id)) {
            ExamRecord current = storage().readAttempts(examType, metadata(id), previous.getId());
            if (current == null || current.getStudents().isEmpty()) conflict();
            if (!Objects.equals(previous.getAttempt().getAnswersRevision(), after.getAnswersRevision()) &&
                    !before.getMetadata().sameAnswerConfiguration(current.getMetadata())) conflict();
            ExamAttemptData merged = StorageModel.mergeChanges(previous.getAttempt(), after, current.getStudents().get(0).getAttempt());
            storage().saveAttempt(examType, id, previous.getId(), merged);
            if (examType == AllKindQuiz.OPEN && merged.getFinishAt() != null)
                storage().advanceActivity(examType, id, current.getMetadata().getReportVersion(), merged.getFinishAt());
        }
    }

    public ExamRecord results(ObjectId id) {
        synchronized (storage().lock(id)) { return storage().readResults(examType, metadata(id)); }
    }

    public void markAnswer(ObjectId id, ObjectId user, ObjectId question, double mark, String description) {
        synchronized (storage().lock(id)) {
            ExamMetadata metadata = metadata(id);
            int index = metadata == null || metadata.getQuestions() == null ? -1 : metadata.getQuestions().getIds().indexOf(question);
            if (index < 0 || !Double.isFinite(mark) || mark < 0 || mark > metadata.getQuestions().getMarks().get(index).doubleValue())
                throw new IllegalArgumentException("نمره سوال معتبر نیست.");
            ExamStudent student = storage().readStudentAttempt(examType, id, user);
            if (student == null || student.getAttempt().getAnswers() == null || student.getAttempt().getAnswers().getTashrihiAnswers() == null)
                throw new IllegalArgumentException("دانش آموز موردنظر در این آزمون غایب بوده است.");
            List<ExamTashrihiAnswer> answers = student.getAttempt().getAnswers().getTashrihiAnswers();
            ExamTashrihiAnswer answer = answers.stream().filter(row -> question.equals(row.getQuestionId())).findFirst().orElse(null);
            if (answer == null) throw new IllegalArgumentException("پاسخ سوال یافت نشد.");
            answer.setMark(mark);
            answer.setMarkDescription(description);
            student.getRegistration().setTotalMark(answers.stream().filter(row -> row.getMark() != null).mapToDouble(ExamTashrihiAnswer::getMark).sum());
            student.getRegistration().setAllMarked(answers.stream().allMatch(row -> row.getMark() != null));
            storage().saveStudent(examType, id, student);
        }
    }

    public ExamRecord attempts(ObjectId id) {
        synchronized (storage().lock(id)) { return storage().readAttempts(examType, metadata(id), null); }
    }

    public void publishGrading(ExamRecord before, ExamReportData report, Map<Object, ExamStudentResultData> results) {
        ObjectId id = (ObjectId) before.getMetadata().getId();
        synchronized (storage().lock(id)) {
            ExamRecord current = attempts(id);
            if (current == null ||
                    !Objects.equals(before.getMetadata().getReportVersion(), current.getMetadata().getReportVersion()) ||
                    !before.getMetadata().sameAnswerConfiguration(current.getMetadata())
            ) {
                conflict();
            }

            Map<Object, ExamStudent> expected = before.studentsById(), actual = current.studentsById();
            if (!expected.keySet().equals(actual.keySet()) || !results.keySet().equals(actual.keySet())) {
                conflict();
            }

            Long finished = null;
            for (ExamStudent student : actual.values()) {
                ExamStudent original = expected.get(student.getId());
                if (!Objects.equals(original.getAttempt(), student.getAttempt()) || !Objects.equals(original.getRegistration(), student.getRegistration())) conflict();
                Long time = student.getAttempt().getFinishAt();
                if (time != null && (finished == null || time > finished)) finished = time;
            }

            String version = UUID.randomUUID().toString();
            report.setLastBuildAt(System.currentTimeMillis());
            report.setLastFinishedAt(finished);
            for (Map.Entry<Object, ExamStudentResultData> result : results.entrySet())
                storage().saveResult(examType, id, result.getKey(), result.getValue(), version);
            storage().publishReport(examType, id, version, report);
            ExamMetadata metadata = current.getMetadata();
            metadata.setReportVersion(version);
            try { storage().publishMetadata(examType, metadata); }
            finally { clearFromCache(id); }
        }
    }

    public ExamReportData report(ObjectId id, Bson projection) {
        synchronized (storage().lock(id)) {
            ImmutableExamMetadata metadata = immutableMetadata(id);
            return metadata == null ? null : storage().publishedReport(examType, metadata, projection);
        }
    }

    public List<ExamRanking> rankingsForStudent(ObjectId user) {
        return storage().rankingsForStudent(examType, user);
    }

    public ExamRecord studentReport(ObjectId id, ObjectId user) {
        synchronized (storage().lock(id)) { return storage().studentReport(examType, metadata(id), user, false); }
    }

    public ExamRecord answerSheet(ObjectId id, ObjectId user) {
        synchronized (storage().lock(id)) { return storage().studentReport(examType, metadata(id), user, true); }
    }

    public ExamParticipantPage participants(ObjectId id, Bson filter, int page, int size) {
        return storage().participants(examType, id, filter, page, size);
    }

    public List<ExamParticipant> participants(ObjectId id, Bson filter) {
        return storage().participants(examType, id, filter);
    }

    public List<ExamPurchase> purchases(ObjectId id) {
        return storage().purchases(examType, id);
    }

    public void clearFromCache(Object id) {
        synchronized (storage().lock(id)) { readCache.invalidate(examType, id); }
    }

    private static void conflict() { throw new ConcurrentModificationException("اطلاعات آزمون تغییر کرده است. لطفاً دوباره تلاش کنید."); }

    public <T extends BuyerInfoDto> List<T> purchasesReport(Long from, Long to, Class<T> type) {
        List<T> rows = new ArrayList<>();
        for (Document row : storage().registrationReports(examType, from, to)) {
            try { rows.add(objectMapper.readValue(row.toJson(), type)); }
            catch (JsonProcessingException failure) { throw new IllegalStateException("اطلاعات خرید آزمون معتبر نیست.", failure); }
        }
        rows.sort(Comparator.comparing(BuyerInfoDto::getRegisteredAt, Comparator.nullsLast(Comparator.naturalOrder())).reversed());
        return rows;
    }

    public List<HistoryEntry> educationalHistory(ObjectId user) {
        return storage().educationalHistory(examType, user);
    }

    @Value
    public static class HistoryEntry {
        ExamMetadata exam;
        ExamRanking ranking;
        int rankedStudents;
        Long finishedAt;
    }

    public List<ExamRecord> findRegisteredSummaries(List<ObjectId> users, Bson filter) {
        return storage().registeredSummaries(examType, users, filter);
    }

}
