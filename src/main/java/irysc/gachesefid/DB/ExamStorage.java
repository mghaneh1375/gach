package irysc.gachesefid.DB;

import com.mongodb.client.result.UpdateResult;
import com.mongodb.client.MongoCollection;
import com.mongodb.WriteConcern;
import com.mongodb.MongoException;
import com.mongodb.client.model.CountOptions;
import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.DB.SeparatedQuizRepository.HistoryEntry;
import irysc.gachesefid.DB.SeparatedQuizRepository.MarkingProgress;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import irysc.gachesefid.Dto.Quiz.ExamParticipant;
import irysc.gachesefid.Dto.Quiz.ExamParticipantPage;
import irysc.gachesefid.Dto.Quiz.ExamPurchase;
import irysc.gachesefid.Dto.Quiz.ExamRating;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Utility.StaticValues.JUST_ID;

/**
 * Shared persistence for open and IRYSC exams. No attempt data enters the cache.
 */
public class ExamStorage extends Repository {
    final MongoCollection<Document> registrations;
    final MongoCollection<Document> attempts;
    final MongoCollection<Document> results;
    final MongoCollection<Document> reports;
    final MongoCollection<Document> feedback;
    // A fixed pool avoids an ever-growing lock map while coordinating multi-step operations on each exam.
    // Different exam IDs can share a slot and wait unnecessarily. These locks coordinate this application instance only.
    private final Object[] examLocks = new Object[256];
    // Repository joins finish reading a published generation before publication/cleanup can replace it.
    private final ReentrantReadWriteLock publicationLock = new ReentrantReadWriteLock();
    private static final Logger logger = LoggerFactory.getLogger(ExamStorage.class);

    // 1. hashCode() converts the ID to an integer; 2. clearing its sign bit makes it nonnegative;
    // 3. remainder by the pool size selects index 0..255; 4. return the reusable object at that index.
    // Equal IDs always select the same lock. Collisions select the same lock for unrelated exams, adding waiting.
    // This method only selects the object; synchronized(lock(id)) acquires it.
    Object lock(Object id) {
        return examLocks[(id.hashCode() & 0x7fffffff) % examLocks.length];
    }

    static final Set<String> REPORT_FIELDS = StorageModel.fieldNames(ExamReportData.class);

    public ExamStorage() {
        for (int i = 0; i < examLocks.length; i++) examLocks[i] = new Object();
        registrations = collection("exam_registrations");
        attempts = collection("exam_attempts");
        results = collection("exam_student_results");
        reports = collection("exam_reports");
        feedback = collection("exam_feedback");
    }

    private MongoCollection<Document> collection(String name) {
        return GachesefidApplication.mongoDatabase.getCollection(name).withWriteConcern(WriteConcern.MAJORITY.withJournal(true));
    }

    static Bson key(AllKindQuiz type, Object exam, Object user) {
        return and(eq("exam_type", type.getName()), eq("exam_id", exam), eq("user_id", user));
    }

    static Document row(AllKindQuiz type, Object exam, Object user, Document data) {
        return new Document("exam_type", type.getName()).append("exam_id", exam).append("user_id", user).append("data", data);
    }

    private void writeData(MongoCollection<Document> collection, AllKindQuiz type, Object exam, Object user,
                           Document data, Document extra) {
        Bson filter = key(type, exam, user);
        for (String field : extra.keySet()) filter = and(filter, eq(field, extra.get(field)));
        Document existing = collection.find(filter).first();
        if (existing != null && Objects.equals(existing.get("data"), data)) return;
        if (existing == null) {
            Document row = row(type, exam, user, data);
            row.putAll(extra);
            collection.insertOne(row);
        } else if (collection.updateOne(and(eq("_id", existing.get("_id")), eq("data", existing.get("data"))),
                new Document("$set", new Document("data", data))).getMatchedCount() != 1) {
            throw new ConcurrentModificationException("اطلاعات آزمون تغییر کرده است. لطفاً دوباره تلاش کنید.");
        }
    }

    private static Document flatData(Document row, boolean rating) {
        Document values = new Document(row);
        for (String field : Arrays.asList("_id", "exam_type", "exam_id", "user_id")) values.remove(field);
        if (rating) values.remove("kind");
        return values;
    }

    private void writeFlatData(MongoCollection<Document> collection, AllKindQuiz type, Object exam, Object user,
                               Document data, Document extra) {
        Document next = new Document("exam_type", type.getName()).append("exam_id", exam).append("user_id", user);
        next.putAll(extra);
        for (String field : data.keySet())
            if (next.containsKey(field) || field.equals("_id"))
                throw new IllegalArgumentException("فیلد اطلاعات ثبت‌نام با شناسه رکورد تداخل دارد.");
        next.putAll(data);
        Bson filter = key(type, exam, user);
        for (String field : extra.keySet()) filter = and(filter, eq(field, extra.get(field)));
        Document previous = collection.find(filter).first();
        if (previous == null) collection.insertOne(next);
        else {
            next.put("_id", previous.get("_id"));
            if (next.equals(previous)) return;
            Bson guard = and(eq("_id", previous.get("_id")), new Document("$expr", new Document("$eq",
                    Arrays.asList("$$ROOT", new Document("$literal", previous)))));
            if (collection.replaceOne(guard, next).getMatchedCount() != 1)
                throw new ConcurrentModificationException("اطلاعات آزمون تغییر کرده است. لطفاً دوباره تلاش کنید.");
        }
    }

    static Document document(Map<String, ?> values) {
        Document result = new Document();
        values.forEach((key, value) -> result.put(key, bsonValue(value)));
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Object bsonValue(Object value) {
        if (value instanceof Map) return document((Map<String, ?>) value);
        if (value instanceof List) {
            List<Object> result = new ArrayList<>();
            for (Object item : (List<?>) value) result.add(bsonValue(item));
            return result;
        }
        return value;
    }

    List<ExamMetadata> findMetadata(AllKindQuiz type, Bson filter, Bson projection, Bson order, int skip, int limit) {
        List<ExamMetadata> records = new ArrayList<>();
        for (Document row : metadataCollection(type).find(filter == null ? new Document() : filter)
                .projection(projection).sort(order).skip(skip).limit(limit))
            records.add(StorageModel.fromMap(row, ExamMetadata.class));
        return records;
    }

    List<ExamSummary> summaries(AllKindQuiz type, Bson filter, Bson projection, Bson order, int skip, int limit, boolean readyOnly) {
        List<Bson> pipeline = new ArrayList<>();
        if (filter != null) pipeline.add(new Document("$match", filter));
        if (order != null) pipeline.add(new Document("$sort", order));
        if (skip > 0) pipeline.add(new Document("$skip", skip));
        if (limit > 0) pipeline.add(new Document("$limit", limit));
        if (projection != null) {
            Document fields = Document.parse(projection.toBsonDocument(Document.class, GachesefidApplication.mongoDatabase.getCodecRegistry()).toJson());
            fields.remove("report_status");
            fields.put("report_version", 1);
            pipeline.add(new Document("$project", fields));
        }
        pipeline.add(Document.parse("{$lookup: {from: 'exam_reports', let: {exam: '$_id', version: '$report_version'}, pipeline: [" +
                "{$match: {$expr: {$and: [{$eq: ['$exam_type', '" + type.getName() + "']}, {$eq: ['$exam_id', '$$exam']}, " +
                "{$eq: ['$version', '$$version']}]}}}, {$project: {_id: 0, report_status: 1, ranked: {$isArray: '$ranking_list'}}}], as: '_report'}}"));
        if (readyOnly)
            pipeline.add(new Document("$match", new Document("_report", new Document("$elemMatch",
                    new Document("report_status", "ready").append("ranked", true)))));
        List<ExamSummary> summaries = new ArrayList<>();
        publicationLock.readLock().lock();
        try {
            for (Document row : metadataCollection(type).aggregate(pipeline)) {
                List<Document> report = row.getList("_report", Document.class);
                row.remove("_report");
                summaries.add(new ExamSummary(StorageModel.fromMap(row, ExamMetadata.class), report.isEmpty() ? null : ExamReportStatus.fromValue(report.get(0).getString("report_status"))));
            }
        } finally {
            publicationLock.readLock().unlock();
        }
        return summaries;
    }

    boolean isEnrolled(AllKindQuiz type, Object id, Object user) {
        return registrationExists(key(type, id, user));
    }

    boolean hasEnrollments(AllKindQuiz type, Object user) {
        return registrationExists(and(
                eq("exam_type", type.getName()),
                eq("user_id", user)
        ));
    }

    private boolean registrationExists(Bson filter) {
        return registrations.countDocuments(
                filter, new CountOptions().limit(1)
        ) > 0;
    }

    ExamStudent readEnrollment(AllKindQuiz type, Object id, Object user) {
        Document row = registrations.find(key(type, id, user)).first();
        if (row == null) return null;
        ExamStudent student = new ExamStudent();
        student.setId(user);
        student.setRegistration(StorageModel.fromMap(flatData(row, false), ExamRegistrationData.class));
        student.setAttempt(new ExamAttemptData());
        student.setResult(new ExamStudentResultData());
        student.setFeedback(new ExamFeedbackData());
        return student;
    }

    Set<ObjectId> enrolledUsers(AllKindQuiz type, Object id) {
        return new LinkedHashSet<>(registrations.distinct("user_id", and(
                eq("exam_type", type.getName()),
                eq("exam_id", id)
        ), ObjectId.class).into(new ArrayList<>()));
    }

    Set<ObjectId> enrolledExams(AllKindQuiz type, Object user) {
        return new LinkedHashSet<>(
                registrations.distinct("exam_id",
                        and(
                                eq("exam_type", type.getName()),
                                eq("user_id", user)
                        ), ObjectId.class
                ).into(new ArrayList<>())
        );
    }

    ExamReportData publishedReport(AllKindQuiz type, ExamMetadataView metadata, Bson projection) {
        Document row = reports.find(
                and(
                        eq("exam_type", type.getName()),
                        eq("exam_id", metadata.getId()),
                        eq("version", metadata.getReportVersion()))
                )
                .projection(projection).first();
        if (row == null) return new ExamReportData();

        Document fields = flatData(row, false);
        fields.remove("version");
        return StorageModel.fromMap(fields, ExamReportData.class);
    }

    ExamRecord studentReport(AllKindQuiz type, ExamMetadata metadata, ObjectId user, boolean answers) {
        if (metadata == null) return null;
        Object id = metadata.getId();
        ExamRecord record = new ExamRecord();
        if (!answers && metadata.getQuestions() != null) metadata.getQuestions().unset("answers");
        record.setMetadata(metadata);
        ExamStudent student = readEnrollment(type, id, user);
        if (student != null) {
            Document attempt = attempts.find(key(type, id, user)).projection(answers ? new Document() : new Document("start_at", 1).append("finish_at", 1)).first();
            if (attempt != null)
                student.setAttempt(StorageModel.fromMap(flatData(attempt, false), ExamAttemptData.class));
            if (!answers) {
                Document result = results.find(and(key(type, id, user), eq("version", record.getMetadata().getReportVersion()))).first();
                if (result != null)
                    student.setResult(StorageModel.fromMap(result.get("data", Document.class), ExamStudentResultData.class));
            }
            record.getStudents().add(student);
        }
        Document projection = answers ? new Document("question_stat", 1) : new Document("general_stat", 1).append("report_status", 1)
                .append("last_build_at", 1).append("last_finished_at", 1)
                .append("ranking_list", new Document("$filter", new Document("input", new Document("$ifNull", Arrays.asList("$ranking_list", Collections.emptyList())))
                        .append("as", "rank").append("cond", new Document("$eq", Arrays.asList("$$rank.user_id", user)))));
        record.setReport(publishedReport(type, record.getMetadata(), projection));
        return record;
    }

    List<ExamRanking> rankingsForStudent(AllKindQuiz type, ObjectId user) {
        Set<ObjectId> exams = enrolledExams(type, user);
        if (exams.isEmpty()) return Collections.emptyList();
        List<Bson> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", new Document("_id", new Document("$in", exams))));
        pipeline.add(new Document("$project", new Document("report_version", 1)));
        Document selected = new Document("$filter", new Document("input", new Document("$ifNull", Arrays.asList("$ranking_list", Collections.emptyList())))
                .append("as", "rank").append("cond", new Document("$eq", Arrays.asList("$$rank.user_id", user))));
        List<Document> report = Arrays.asList(Document.parse("{$match: {$expr: {$and: [{$eq: ['$exam_type', '" + type.getName() + "']}, " +
                "{$eq: ['$exam_id', '$$exam']}, {$eq: ['$version', '$$version']}]}}}"), new Document("$project", new Document("_id", 0).append("ranking_list", selected)));
        pipeline.add(new Document("$lookup", new Document("from", "exam_reports").append("let", new Document("exam", "$_id").append("version", "$report_version"))
                .append("pipeline", report).append("as", "report")));
        pipeline.add(new Document("$unwind", "$report"));
        pipeline.add(new Document("$unwind", "$report.ranking_list"));
        pipeline.add(new Document("$replaceRoot", new Document("newRoot", "$report.ranking_list")));
        List<ExamRanking> ranks = new ArrayList<>();
        publicationLock.readLock().lock();
        try {
            for (Document row : metadataCollection(type).aggregate(pipeline))
                ranks.add(StorageModel.fromMap(row, ExamRanking.class));
        } finally {
            publicationLock.readLock().unlock();
        }
        return ranks;
    }

    ExamRecord readAttempts(AllKindQuiz type, ExamMetadata metadata, Object user) {
        if (metadata == null) return null;
        Object id = metadata.getId();
        ExamRecord record = new ExamRecord();
        record.setMetadata(metadata);
        Bson enrolled = and(eq("exam_type", type.getName()), eq("exam_id", id));
        if (user != null) enrolled = and(enrolled, eq("user_id", user));
        Map<Object, ExamStudent> students = new LinkedHashMap<>();
        for (Document row : registrations.find(enrolled).sort(new Document("_id", 1))) {
            ExamStudent student = new ExamStudent();
            student.setId(row.get("user_id"));
            student.setRegistration(StorageModel.fromMap(flatData(row, false), ExamRegistrationData.class));
            student.setAttempt(new ExamAttemptData());
            student.setResult(new ExamStudentResultData());
            student.setFeedback(new ExamFeedbackData());
            students.put(student.getId(), student);
        }
        for (Document row : attempts.find(enrolled)) {
            ExamStudent student = students.get(row.get("user_id"));
            if (student != null) student.setAttempt(StorageModel.fromMap(flatData(row, false), ExamAttemptData.class));
        }
        record.setStudents(new ArrayList<>(students.values()));
        return record;
    }

    public ExamMetadata findExamMetadata(AllKindQuiz type, Object id) {
        Document doc = metadataCollection(type).find(eq("_id", id)).first();
        return doc == null ? null : StorageModel.fromMap(doc, ExamMetadata.class);
    }

    public List<ExamMetadata> findExamMetadataByIds(AllKindQuiz type, Collection<?> ids) {
        return ids.isEmpty() ? Collections.emptyList() : findMetadata(type, in("_id", ids), null, null, 0, 0);
    }

    public List<String> tags(AllKindQuiz type) {
        return metadataCollection(type).distinct("tags", String.class).into(new ArrayList<>());
    }

    ExamRecord readResults(AllKindQuiz type, ExamMetadata metadata) {
        if (metadata == null) return null;
        ExamRecord record = new ExamRecord();
        record.setMetadata(metadata);
        record.setReport(readReport(type, metadata.getId(), metadata.getReportVersion()));
        Map<Object, ExamStudent> students = new LinkedHashMap<>();
        Bson exam = and(eq("exam_type", type.getName()), eq("exam_id", metadata.getId()));
        for (Document row : registrations.find(exam)) {
            ExamStudent student = new ExamStudent();
            student.setId(row.get("user_id"));
            student.setRegistration(StorageModel.fromMap(flatData(row, false), ExamRegistrationData.class));
            students.put(student.getId(), student);
        }
        for (Document row : results.find(and(exam, eq("version", metadata.getReportVersion())))) {
            ExamStudent student = students.get(row.get("user_id"));
            if (student != null) student.setResult(StorageModel.fromMap(row.get("data", Document.class), ExamStudentResultData.class));
        }
        record.setStudents(new ArrayList<>(students.values()));
        return record;
    }



    MongoCollection<Document> metadataCollection(AllKindQuiz type) {
        return collection(type == AllKindQuiz.OPEN ? "open_quiz" : "irysc_quiz");
    }





    ExamReportData readReport(AllKindQuiz type, Object id, String version) {
        Document doc = reports.find(and(eq("exam_type", type.getName()), eq("exam_id", id), eq("version", version))).first();
        if (doc == null) return new ExamReportData();
        Document fields = flatData(doc, false);
        fields.remove("version");
        return StorageModel.fromMap(fields, ExamReportData.class);
    }



    ExamStudent readStudentAttempt(AllKindQuiz type, Object id, Object user) {
        ExamStudent student = readEnrollment(type, id, user);
        if (student == null) return null;
        Document attempt = attempts.find(key(type, id, user)).first();
        if (attempt != null) student.setAttempt(StorageModel.fromMap(flatData(attempt, false), ExamAttemptData.class));
        return student;
    }



    void saveStudent(AllKindQuiz type, Object id, ExamStudent student) {
        writeFlatData(attempts, type, id, student.getId(), document(student.getAttempt().toMap()), new Document());
        Document rating = document(student.getFeedback().toMap());
        if (!rating.isEmpty())
            writeFlatData(feedback, type, id, student.getId(), rating, new Document("kind", "rating"));
        writeFlatData(registrations, type, id, student.getId(), document(student.getRegistration().toMap()), new Document());
    }

    void saveAttempt(AllKindQuiz type, Object id, Object user, ExamAttemptData attempt) {
        writeFlatData(attempts, type, id, user, document(attempt.toMap()), new Document());
    }

    void saveRating(AllKindQuiz type, Object id, Object user, ExamFeedbackData rating) {
        writeFlatData(feedback, type, id, user, document(rating.toMap()), new Document("kind", "rating"));
    }

    List<ExamRating> ratingRows(AllKindQuiz type, Object id) {
        List<ExamRating> rows = new ArrayList<>();
        for (Document row : feedback.find(and(eq("exam_type", type.getName()), eq("exam_id", id), eq("kind", "rating"), exists("rate"))))
            rows.add(new ExamRating(row.get("user_id"), StorageModel.fromMap(flatData(row, true), ExamFeedbackData.class)));
        return rows;
    }

    void refreshRatingSummary(AllKindQuiz type, Object id, ExamMetadata metadata) {
        Document summary = feedback.aggregate(Arrays.asList(
                new Document("$match", new Document("exam_type", type.getName()).append("exam_id", id).append("kind", "rating").append("rate", new Document("$gt", 0))),
                new Document("$group", new Document("_id", null).append("average", new Document("$avg", "$rate")).append("count", new Document("$sum", 1)))
        )).first();
        if (summary == null && metadata.getRateCount() == null) return;
        metadata.setRateCount(summary == null ? 0 : summary.getInteger("count"));
        metadata.setRate(summary == null ? 0.0 : Math.round(((Number) summary.get("average")).doubleValue() * 100.0) / 100.0);
    }



    void saveResult(AllKindQuiz type, Object id, Object user, ExamStudentResultData result, String version) {
        writeData(results, type, id, user, document(result.toMap()), new Document("version", version));
    }

    void deleteStudent(AllKindQuiz type, Object id, Object user) {
        registrations.deleteOne(key(type, id, user));
        attempts.deleteOne(key(type, id, user));
        feedback.deleteMany(key(type, id, user));
        results.deleteMany(key(type, id, user));
    }

    void publishReport(AllKindQuiz type, Object id, String version, ExamReportData report) {
        Document row = new Document("exam_type", type.getName()).append("exam_id", id).append("version", version);
        row.putAll(document(report.toMap()));
        reports.insertOne(row);
    }

    void advanceActivity(AllKindQuiz type, Object id, String version, Long finishedAt) {
        reports.updateOne(and(eq("exam_type", type.getName()), eq("exam_id", id), eq("version", version)),
                new Document("$max", new Document("last_finished_at", finishedAt)));
    }

    MarkingProgress markingProgress(AllKindQuiz type, Object id, ExamCorrectorView corrector) {
        List<Bson> assigned = new ArrayList<>();
        if (corrector.getStudents() != null && !corrector.getStudents().isEmpty())
            assigned.add(in("user_id", corrector.getStudents()));
        if (corrector.getQuestions() != null && !corrector.getQuestions().isEmpty())
            assigned.add(in("answers.question_id", corrector.getQuestions()));
        if (assigned.isEmpty())
            return new MarkingProgress(0, 0);

        Document counts = attempts.aggregate(List.of(
                new Document("$match", and(eq("exam_type", type.getName()), eq("exam_id", id), eq("answers", new Document("$type", "array")))),
                new Document("$unwind", "$answers"),
                new Document("$match", or(assigned)),
                Document.parse("{$group: {_id: null, assigned: {$sum: 1}, marked: "
                        + "{$sum: {$cond: [{$ne: [{$type: '$answers.mark'}, 'missing']}, 1, 0]}}}}")
        )).first();
        return counts == null ? new MarkingProgress(0, 0)
                : new MarkingProgress(counts.getInteger("assigned"), counts.getInteger("marked"));
    }

    int registrationCount(AllKindQuiz type, Object id) {
        return (int) registrations.countDocuments(and(eq("exam_type", type.getName()), eq("exam_id", id)));
    }

    Map<Object, Integer> markedQuestionCounts(AllKindQuiz type, Object id) {
        List<Document> pipeline = Arrays.asList(
                new Document("$match", new Document("exam_type", type.getName()).append("exam_id", id)),
                new Document("$unwind", "$answers"),
                new Document("$match", new Document("answers.mark", new Document("$exists", true))),
                new Document("$group", new Document("_id", new Document("question", "$answers.question_id").append("user", "$user_id"))),
                new Document("$group", new Document("_id", "$_id.question").append("count", new Document("$sum", 1)))
        );
        Map<Object, Integer> counts = new HashMap<>();
        for (Document row : attempts.aggregate(pipeline)) counts.put(row.get("_id"), row.getInteger("count"));
        return counts;
    }

    int countRegistrationsSince(AllKindQuiz type, long from) {
        return (int) registrations.countDocuments(and(eq("exam_type", type.getName()), gte("register_at", from)));
    }

    List<Document> registrationReports(AllKindQuiz type, Long from, Long to) {
        List<Bson> filters = new ArrayList<>();
        filters.add(eq("exam_type", type.getName()));
        if (from != null) filters.add(gte("register_at", from));
        if (to != null) filters.add(lte("register_at", to));
        return registrations.aggregate(Arrays.asList(
                new Document("$match", and(filters).toBsonDocument(Document.class, GachesefidApplication.mongoDatabase.getCodecRegistry())),
                new Document("$lookup", new Document("from", metadataCollection(type).getNamespace().getCollectionName())
                        .append("localField", "exam_id").append("foreignField", "_id").append("as", "exam")),
                new Document("$unwind", "$exam"),
                Document.parse("{$lookup: {from: 'user', localField: 'user_id', foreignField: '_id', as: 'userInfo'}}"),
                new Document("$unwind", "$userInfo"),
                Document.parse("{$project: {_id: 0, title: '$exam.title', refId: '$exam_id', registeredAt: '$register_at', paid: '$paid', " +
                        "'user.id': '$user_id', 'user.firstname': '$userInfo.first_name', 'user.lastname': '$userInfo.last_name', " +
                        "'user.nid': '$userInfo.NID', 'user.phone': '$userInfo.phone', 'user.mail': '$userInfo.mail'}}")
        )).into(new ArrayList<>());
    }

    List<HistoryEntry> educationalHistory(AllKindQuiz type, ObjectId user) {
        Set<ObjectId> exams = enrolledExams(type, user);
        if (exams.isEmpty()) return Collections.emptyList();
        List<Bson> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", in("_id", exams)));
        pipeline.add(new Document("$sort", new Document("created_at", -1)));
        pipeline.add(new Document("$project", new Document("title", 1).append("mode", 1).append("start", 1)
                .append("end", 1).append("report_version", 1).append("questions.marks", 1)));
        List<Bson> ranking = List.of(
                new Document("$match", new Document("$expr", new Document("$and", List.of(
                        new Document("$eq", List.of("$exam_type", type.getName())),
                        new Document("$eq", List.of("$exam_id", "$$exam")),
                        new Document("$eq", List.of("$version", "$$version")),
                        new Document("$eq", List.of("$report_status", "ready")))))),
                Document.parse("{$project: {_id: 0, total: {$size: {$ifNull: ['$ranking_list', []]}}, rank: "
                        + "{$filter: {input: '$ranking_list', as: 'row', cond: {$eq: ['$$row.user_id', '$$student']}}}}}"),
                Document.parse("{$unwind: '$rank'}"));
        pipeline.add(new Document("$lookup", new Document("from", "exam_reports")
                .append("let", new Document("exam", "$_id").append("version", "$report_version").append("student", user))
                .append("pipeline", ranking).append("as", "history")));
        pipeline.add(Document.parse("{$unwind: '$history'}"));
        List<Bson> attempt = List.of(
                new Document("$match", new Document("$expr", new Document("$and", List.of(
                        new Document("$eq", List.of("$exam_type", type.getName())),
                        new Document("$eq", List.of("$exam_id", "$$exam")),
                        new Document("$eq", List.of("$user_id", user)))))),
                new Document("$project", new Document("_id", 0).append("finish_at", 1)));
        pipeline.add(new Document("$lookup", new Document("from", "exam_attempts")
                .append("let", new Document("exam", "$_id")).append("pipeline", attempt).append("as", "attempt")));

        List<HistoryEntry> history = new ArrayList<>();
        publicationLock.readLock().lock();
        try {
            for (Document row : metadataCollection(type).aggregate(pipeline)) {
                Document rankingRow = (Document) row.remove("history");
                List<Document> attempts = row.getList("attempt", Document.class);
                row.remove("attempt");
                history.add(new HistoryEntry(StorageModel.fromMap(row, ExamMetadata.class),
                        StorageModel.fromMap(rankingRow.get("rank", Document.class), ExamRanking.class),
                        rankingRow.getInteger("total"), attempts.isEmpty() ? null : attempts.get(0).getLong("finish_at")));
            }
        } finally {
            publicationLock.readLock().unlock();
        }
        return history;
    }

    List<ExamRecord> registeredSummaries(AllKindQuiz type, List<ObjectId> users, Bson filter) {
        List<Bson> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", and(eq("exam_type", type.getName()), in("user_id", users))
                .toBsonDocument(Document.class, GachesefidApplication.mongoDatabase.getCodecRegistry())));
        pipeline.add(new Document("$lookup", new Document("from", metadataCollection(type).getNamespace().getCollectionName())
                .append("localField", "exam_id").append("foreignField", "_id").append("as", "exam")));
        pipeline.add(new Document("$unwind", "$exam"));
        pipeline.add(summaryJoin("exam_attempts", "attempt", "{_id: 0, start_at: 1, finish_at: 1}"));
        pipeline.add(summaryJoin("exam_feedback", "rating", "{_id: 0, rate: 1}", true));
        pipeline.add(Document.parse("{$project: {exam: 1, student: {$mergeObjects: [{user_id: '$user_id'}, " +
                "{$arrayElemAt: ['$attempt', 0]}, {$arrayElemAt: ['$rating', 0]}]}}}"));
        pipeline.add(Document.parse("{$group: {_id: '$exam._id', exam: {$first: '$exam'}, students: {$push: '$student'}}}"));
        pipeline.add(Document.parse("{$replaceRoot: {newRoot: {$mergeObjects: ['$exam', {students: '$students'}]}}}"));
        pipeline.add(new Document("$match", filter.toBsonDocument(Document.class, GachesefidApplication.mongoDatabase.getCodecRegistry())));
        pipeline.add(Document.parse("{$lookup: {from: 'exam_reports', let: {exam: '$_id', version: '$report_version'}, pipeline: [" +
                "{$match: {$expr: {$and: [{$eq: ['$exam_type', '" + type.getName() + "']}, {$eq: ['$exam_id', '$$exam']}, " +
                "{$eq: ['$version', '$$version']}]}}}, {$project: {_id: 0, report_status: 1}}], as: 'report'}}"));
        pipeline.add(Document.parse("{$replaceRoot: {newRoot: {$mergeObjects: ['$$ROOT', {$arrayElemAt: ['$report', 0]}]}}}"));
        pipeline.add(Document.parse("{$project: {report: 0, 'questions.answers': 0, ranking_list: 0, general_stat: 0, question_stat: 0}}"));
        publicationLock.readLock().lock();
        try {
            List<ExamRecord> summaries = new ArrayList<>();
            for (Document row : registrations.aggregate(pipeline)) {
                ExamRecord summary = new ExamRecord();
                List<Document> students = row.getList("students", Document.class);
                row.remove("students");
                summary.getReport().setReportStatus(ExamReportStatus.fromValue(row.getString("report_status")));
                row.remove("report_status");
                summary.setMetadata(StorageModel.fromMap(row, ExamMetadata.class));
                for (Document studentRow : students) {
                    ExamStudent student = new ExamStudent();
                    student.setId(studentRow.get("user_id"));
                    student.getAttempt().setStartAt(studentRow.getLong("start_at"));
                    student.getAttempt().setFinishAt(studentRow.getLong("finish_at"));
                    student.getFeedback().setRate((Number) studentRow.get("rate"));
                    summary.getStudents().add(student);
                }
                summaries.add(summary);
            }
            return summaries;
        } finally {
            publicationLock.readLock().unlock();
        }
    }

    private Document summaryJoin(String collection, String as, String projection) {
        return summaryJoin(collection, as, projection, false);
    }

    private Document summaryJoin(String collection, String as, String projection, boolean rating) {
        return Document.parse("{$lookup: {from: '" + collection + "', let: {exam: '$exam_id', user: '$user_id', type: '$exam_type'}, pipeline: [" +
                "{$match: {$expr: {$and: [{$eq: ['$exam_type', '$$type']}, {$eq: ['$exam_id', '$$exam']}, {$eq: ['$user_id', '$$user']}" +
                (rating ? ", {$eq: ['$kind', 'rating']}" : "") + "]}}}, {$project: " + projection + "}], as: '" + as + "'}}");
    }

    List<ExamPurchase> purchases(AllKindQuiz type, Object id) {
        List<ExamPurchase> purchases = new ArrayList<>();
        for (Document row : registrations.find(and(eq("exam_type", type.getName()), eq("exam_id", id)))
                .projection(new Document("_id", 0).append("paid", 1).append("register_at", 1))) {
            if (row.get("register_at") instanceof Number)
                purchases.add(new ExamPurchase((Number) row.getOrDefault("paid", 0), ((Number) row.get("register_at")).longValue()));
        }
        return purchases;
    }

    private ExamParticipant participant(Document row) {
        Document registration = flatData(row, false);
        for (String field : Arrays.asList("_user", "attempt", "rating", "start_at", "finish_at", "_hasAnswers", "rate", "rate_at")) {
            registration.remove(field);
        }
        ExamFeedbackData rating = new ExamFeedbackData();
        if (row.containsKey("rate")) rating.setRate((Number) row.get("rate"));
        if (row.get("rate_at") instanceof Number) rating.setRateAt(((Number) row.get("rate_at")).longValue());
        return new ExamParticipant(row.get("user_id"), StorageModel.fromMap(registration, ExamRegistrationData.class), rating,
                row.get("_user", Document.class), row.getBoolean("_hasAnswers", false));
    }

    ExamParticipantPage participants(AllKindQuiz type, Object id, Bson filter, int page, int size) {
        Document result = participantPage(type, id, filter, page, size);
        List<ExamParticipant> rows = new ArrayList<>();
        for (Document row : result.getList("rows", Document.class)) rows.add(participant(row));
        return new ExamParticipantPage(rows, result.getLong("total"), result.getLong("registered"));
    }

    List<ExamParticipant> participants(AllKindQuiz type, Object id, Bson filter) {
        List<Bson> pipeline = participantPipeline(type, id, filter);
        pipeline.add(new Document("$sort", new Document("_id", 1)));
        List<ExamParticipant> rows = new ArrayList<>();
        for (Document row : registrations.aggregate(pipeline).allowDiskUse(true)) rows.add(participant(row));
        return rows;
    }

    private List<Bson> participantPipeline(AllKindQuiz type, Object id, Bson filter) {
        List<Bson> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", and(eq("exam_type", type.getName()), eq("exam_id", id))
                .toBsonDocument(Document.class, GachesefidApplication.mongoDatabase.getCodecRegistry())));
        pipeline.add(summaryJoin("exam_attempts", "attempt", "{_id: 0, start_at: 1, finish_at: 1, _hasAnswers: {$cond: [{$isArray: '$answers'}, " +
                "{$let: {vars: {first: {$arrayElemAt: ['$answers', 0]}}, in: {$ne: [{$type: '$$first.answer'}, 'missing']}}}, false]}}"));
        pipeline.add(summaryJoin("exam_feedback", "rating", "{_id: 0, rate: 1, rate_at: 1}", true));
        pipeline.add(Document.parse("{$replaceRoot: {newRoot: {$mergeObjects: ['$$ROOT', {$arrayElemAt: ['$attempt', 0]}, {$arrayElemAt: ['$rating', 0]}]}}}"));
        pipeline.add(new Document("$match", filter.toBsonDocument(Document.class, GachesefidApplication.mongoDatabase.getCodecRegistry())));
        pipeline.add(Document.parse("{$lookup: {from: 'user', let: {user: '$user_id'}, pipeline: [{$match: {$expr: {$eq: ['$_id', '$$user']}}}, " +
                "{$project: {first_name: 1, last_name: 1, NID: 1, phone: 1, mail: 1, pic: 1, city: 1, school: 1, grade: 1, branches: 1, rank: 1}}], as: '_user'}}"));
        pipeline.add(new Document("$unwind", "$_user"));
        return pipeline;
    }

    private Document participantPage(AllKindQuiz type, Object id, Bson filter, int pageIndex, int pageSize) {
        List<Bson> pipeline = participantPipeline(type, id, filter);
        pipeline.add(new Document("$facet", new Document("count", Collections.singletonList(new Document("$count", "total")))
                .append("rows", Arrays.asList(new Document("$sort", new Document("_id", 1)), new Document("$skip", (pageIndex - 1) * pageSize),
                        new Document("$limit", pageSize), new Document("$project", new Document("attempt", 0).append("rating", 0))))));
        Document result = registrations.aggregate(pipeline).first();
        List<Document> count = result.getList("count", Document.class);
        result.put("total", count.isEmpty() ? 0L : ((Number) count.get(0).get("total")).longValue());
        result.put("registered", (long) registrationCount(type, id));
        result.remove("count");
        return result;
    }



    boolean publishMetadata(AllKindQuiz type, ExamMetadata metadata) {
        publicationLock.writeLock().lock();
        try {
            boolean changed = replaceMetadata(type, metadata);
            cleanupVersions(type, metadata.getId(), metadata.getReportVersion());
            return changed;
        } finally {
            publicationLock.writeLock().unlock();
        }
    }

    private void cleanupVersions(AllKindQuiz type, Object id, String version) {
        if (version == null) return;
        Bson obsolete = and(
                eq("exam_type", type.getName()),
                eq("exam_id", id),
                ne("version", version)
        );
        try {
            results.deleteMany(obsolete);
            reports.deleteMany(obsolete);
        } catch (MongoException failure) {
            // Publication succeeded. A later sweep retries cleanup without failing an acknowledged grading save.
            logger.warn("Could not clean obsolete exam results for {}/{}; cleanup will retry", type.getName(), id, failure);
        }
    }

    public void cleanupObsoleteVersions() {
        try {
            for (AllKindQuiz type : Arrays.asList(AllKindQuiz.OPEN, AllKindQuiz.IRYSC)) {
                for (Document candidate : metadataCollection(type).find().projection(JUST_ID)) {
                    Object id = candidate.get("_id");
                    synchronized (lock(id)) {
                        publicationLock.writeLock().lock();
                        try {
                            ExamMetadata current = findExamMetadata(type, id);
                            if (current != null) cleanupVersions(type, id, current.getReportVersion());
                        } finally {
                            publicationLock.writeLock().unlock();
                        }
                    }
                }
            }
        } catch (MongoException failure) {
            logger.warn("Exam result cleanup sweep failed; the next scheduled sweep will retry", failure);
        }
    }

    void updateMetadataFields(AllKindQuiz type, Object id, Map<String, ?> values, Collection<String> unsetFields) {
        Document update = new Document();
        if (!values.isEmpty()) update.put("$set", document(values));
        if (!unsetFields.isEmpty()) {
            Document removed = new Document();
            for (String field : unsetFields) removed.put(field, 1);
            update.put("$unset", removed);
        }
        if (metadataCollection(type).updateOne(eq("_id", id), update).getMatchedCount() != 1)
            throw new IllegalArgumentException("آزمون موردنظر یافت نشد.");
    }

    boolean replaceMetadata(AllKindQuiz type, ExamMetadata metadata) {
        UpdateResult result = metadataCollection(type).replaceOne(eq("_id", metadata.getId()), document(metadata.toMap()));
        if (result.getMatchedCount() != 1)
            throw new IllegalArgumentException("آزمون موردنظر یافت نشد.");
        return result.getModifiedCount() > 0;
    }

    void insertMetadata(AllKindQuiz type, ExamMetadata metadata) {
        metadataCollection(type).insertOne(document(metadata.toMap()));
    }

    void deleteExam(AllKindQuiz type, Object id) {
        publicationLock.writeLock().lock();
        try {
            metadataCollection(type).deleteOne(eq("_id", id));
            Bson filter = and(eq("exam_type", type.getName()), eq("exam_id", id));
            for (MongoCollection<Document> collection : Arrays.asList(registrations, attempts, results, reports, feedback))
                collection.deleteMany(filter);
        } finally {
            publicationLock.writeLock().unlock();
        }
    }

    void updateMetadata(AllKindQuiz type, Object id, Bson update) {
        metadataCollection(type).updateOne(eq("_id", id), update);
    }
}
