package irysc.gachesefid.Controllers.Quiz;

import static irysc.gachesefid.Controllers.Quiz.Utility.hasImmutableMetadataAccess;
import org.bson.types.Binary;
import static irysc.gachesefid.Main.GachesefidApplication.tarazRepository;
import static irysc.gachesefid.Main.GachesefidApplication.questionRepository;
import irysc.gachesefid.Service.Quiz.QuizEnrollmentService;
import irysc.gachesefid.Dto.Quiz.ExamParticipant;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Controllers.Question.Utilities;
import com.google.common.base.CaseFormat;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.WriteModel;
import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Dto.Quiz.ExamResponses;
import irysc.gachesefid.Dto.Quiz.ExamRating;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.Utility.Excel;
import irysc.gachesefid.Controllers.Question.QuestionController;
import org.apache.poi.ss.usermodel.Row;
import irysc.gachesefid.Validator.EnumValidatorImp;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import java.util.regex.Pattern;
import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Controllers.Quiz.Utility.hasMetadataAccess;
import static irysc.gachesefid.Main.GachesefidApplication.userRepository;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.*;

/** Administration and catalog operations using the current exam models. */
public final class ExamController {
    private ExamController() { }

    public static String get(SeparatedQuizRepository repository, Object viewer, ObjectId id) {
        ImmutableExamMetadata metadata = repository.immutableMetadata(id);
        if (metadata == null) return JSON_NOT_VALID_ID;
        if (viewer != null) {
            if (repository.type() == AllKindQuiz.IRYSC) {
                if (!Boolean.TRUE.equals(metadata.getVisibility())) return JSON_NOT_ACCESS;
            } else if (!(viewer instanceof ObjectId) || (!viewer.equals(metadata.getCreatedBy()) &&
                    (!Boolean.TRUE.equals(metadata.getVisibility()) || !repository.isEnrolled(id, (ObjectId) viewer)))) return JSON_NOT_ACCESS;
        }
        ExamReportData report = repository.report(id, new Document("report_status", 1));
        return generateSuccessMsg(ExamResponses.quiz(metadata, repository.type(), report.getReportStatus(), false, true, false, false));
    }

    public static String update(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, JSONObject input) {
        try {
            hasImmutableMetadataAccess(repository, owner, id);
            Map<String, Object> fields = new LinkedHashMap<>();
            for (Iterator<String> keys = input.keys(); keys.hasNext();) {
                String key = keys.next();
                if (key.equalsIgnoreCase("tags") || key.equalsIgnoreCase("kind") || key.equals("payByStudent")) continue;
                fields.put(CaseFormat.UPPER_CAMEL.to(CaseFormat.LOWER_UNDERSCORE, key), input.isNull(key) ? null : input.get(key));
            }
            if (input.has("tags")) {
                List<String> tags = new ArrayList<>();
                for (int i = 0; i < input.getJSONArray("tags").length(); i++) tags.add(input.getJSONArray("tags").getString(i));
                fields.put("tags", tags);
            }
            if (fields.get("price") instanceof String) {
                try { fields.put("price", Integer.parseInt((String) fields.get("price"))); }
                catch (NumberFormatException failure) { fields.put("price", 0); }
            }
            repository.updateSettings(id, StorageModel.fromMap(fields, ExamMetadata.class).toMap());
            return generateSuccessMsg("quiz", ExamResponses.quiz(repository.immutableMetadata(id), repository.type(), repository.report(id, new Document("report_status", 1)).getReportStatus(), false, true, false, false));
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static Document cardProjection(boolean admin) {
        Document projection = new Document((admin ? QUIZ_DIGEST_MANAGEMENT : QUIZ_DIGEST).toMap());
        projection.remove("questions");
        projection.put("questions._ids", 1);
        projection.put("duration", 1);
        projection.put("duration_sum", 1);
        return projection;
    }

    public static String getAll(SeparatedQuizRepository repository, ObjectId owner, String name, Long start, Long end,
                                 Long registryStart, Long registryEnd, String kind) {
        List<Bson> filters = new ArrayList<>();
        if (owner != null) filters.add(eq("created_by", owner));
        if (name != null) filters.add(regex("title", Pattern.compile(Pattern.quote(name), Pattern.CASE_INSENSITIVE)));
        if (kind != null && EnumValidatorImp.isValid(kind, KindQuiz.class)) filters.add(eq("mode", kind));
        if (start != null) filters.add(gte("start", start));
        if (end != null) filters.add(lte("start", end));
        if (registryStart != null) filters.add(gte("start_registry", registryStart));
        if (registryEnd != null) filters.add(lte("start_registry", registryEnd));
        JSONArray rows = new JSONArray();
        for (ExamSummary summary : repository.summaries(filters.isEmpty() ? null : and(filters), cardProjection(true), Sorts.descending("created_at"), 0, 0))
            rows.put(ExamResponses.quiz(summary.getMetadata(), repository.type(), summary.getReportStatus(), true, true, false, false));
        return generateSuccessMsg(rows);
    }

    public static String getRegistrable(SeparatedQuizRepository repository, boolean admin, String tag, Boolean finished, String key) {
        List<Bson> filters = new ArrayList<>();
        long now = System.currentTimeMillis();
        if (admin) {
            filters.add(gt("start", now));
            filters.add(or(exists("end_registry", false), gt("end_registry", now)));
            if (key != null) filters.add(regex("title", Pattern.compile(Pattern.quote(key), Pattern.CASE_INSENSITIVE)));
        } else {
            filters.add(eq("visibility", true));
            filters.add(Boolean.TRUE.equals(finished) ? gt("start_registry", now) : gt("end", now));
            filters.add(or(exists("end_registry", false), gt("end_registry", now)));
        }
        if (tag != null) filters.add(regex("tag", Pattern.compile(Pattern.quote(tag), Pattern.CASE_INSENSITIVE)));
        JSONArray rows = new JSONArray();
        for (ExamSummary summary : repository.summaries(and(filters), cardProjection(admin), null, 0, 0))
            rows.put(ExamResponses.quiz(summary.getMetadata(), repository.type(), summary.getReportStatus(), true, admin, false, true));
        return generateSuccessMsg(new JSONObject().put("items", rows).put("tags", new JSONArray(repository.tags())));
    }

    public static String toggleVisibility(SeparatedQuizRepository repository, ObjectId owner, ObjectId id) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
            repository.updateSettings(id, new Document("visibility", !Boolean.TRUE.equals(metadata.getVisibility())));
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String getLog(SeparatedQuizRepository repository, ObjectId id) {
        ImmutableExamMetadata metadata = repository.immutableMetadata(id);
        return metadata == null ? JSON_NOT_VALID_ID : generateSuccessMsg(new JSONObject().put("cropped", Boolean.TRUE.equals(metadata.getCropped()))
                .put("logs", metadata.getLogs() == null ? "" : metadata.getLogs()));
    }

    public static String forceRegistry(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, JSONArray identities, int paid) {
        try {
            hasImmutableMetadataAccess(repository, owner, id);
            JSONArray excepts = new JSONArray(), added = new JSONArray();
            for (int i = 0; i < identities.length(); i++) {
                String nid = identities.getString(i);
                if (!validationNationalCode(nid)) { excepts.put(i + 1); continue; }
                Document user = userRepository.findBySecKey(nid);
                if (user == null) { excepts.put(i + 1); continue; }
                List<Document> registered = QuizEnrollmentService.registry(repository, null, user.getObjectId("_id"), null,
                        List.of(id), paid, null, null);
                if (!registered.isEmpty()) {
                    ExamRegistrationData registration = new ExamRegistrationData();
                    registration.setPaid((Number) registered.get(0).get("paid"));
                    registration.setRegisterAt(registered.get(0).getLong("register_at"));
                    added.put(ExamResponses.participant(
                            new ExamParticipant(
                                    user.get("_id"), registration,
                                    new ExamFeedbackData(), user, false
                            ), false)
                    );
                }
            }
            return returnAddResponse(excepts, added);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String forceDeportation(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, JSONArray users) {
        try {
            hasImmutableMetadataAccess(repository, owner, id);
            JSONArray excepts = new JSONArray(), removed = new JSONArray();
            for (int i = 0; i < users.length(); i++) {
                String value = users.getString(i);
                if (!ObjectId.isValid(value) || userRepository.findById(new ObjectId(value)) == null) { excepts.put(i + 1); continue; }
                repository.removeStudent(id, new ObjectId(value));
                removed.put(value);
            }
            return returnRemoveResponse(excepts, removed);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String remove(SeparatedQuizRepository repository, ObjectId owner, JSONArray ids) {
        JSONArray excepts = new JSONArray(), removed = new JSONArray();
        for (int i = 0; i < ids.length(); i++) {
            if (!ObjectId.isValid(ids.getString(i))) { excepts.put(i + 1); continue; }
            try {
                ExamMetadata metadata = hasMetadataAccess(repository, owner, new ObjectId(ids.getString(i)));
                if (!repository.delete(metadata, true)) {
                    excepts.put("مورد " + (i + 1) + " دانش آموز/دانش آموزانی در این آزمون شرکت کرده اند و امکان حذف آن وجود ندارد.");
                    continue;
                }
                if (metadata.getAttaches() != null) for (String file : metadata.getAttaches()) FileUtils.removeFile(file, IRYSCQuizRepository.FOLDER);
                removed.put(metadata.getId());
            } catch (Exception failure) { return generateErr(failure.getMessage()); }
        }
        return returnRemoveResponse(excepts, removed);
    }

    public static String addAttach(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, MultipartFile file) {
        String filename = null;
        boolean committed = false;
        try {
            if (file == null) return JSON_NOT_VALID_PARAMS;
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
            if (FileUtils.uploadPdfOrMultimediaFile(file) == null) return generateErr("فرمت فایل موردنظر معتبر نمی باشد.");
            filename = FileUtils.uploadFile(file, IRYSCQuizRepository.FOLDER);
            if (filename == null) return JSON_UNKNOWN_UPLOAD_FILE;
            List<String> attaches = metadata.getAttaches() == null ? new ArrayList<>() : new ArrayList<>(metadata.getAttaches());
            attaches.add(filename);
            repository.updateSettings(id, new Document("attaches", attaches));
            committed = true;
            return generateSuccessMsg("url", STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + filename);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
        finally { if (!committed && filename != null) FileUtils.removeFile(filename, IRYSCQuizRepository.FOLDER); }
    }

    public static String removeAttach(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, String path) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
            String[] parts = path.split("/");
            String filename = parts[parts.length - 1];
            List<String> attaches = metadata.getAttaches() == null ? new ArrayList<>() : new ArrayList<>(metadata.getAttaches());
            if (!attaches.remove(filename)) return JSON_NOT_VALID_PARAMS;
            repository.updateSettings(id, new Document("attaches", attaches));
            FileUtils.removeFile(filename, IRYSCQuizRepository.FOLDER);
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String resetStudentQuizEntryTime(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, ObjectId user) {
        try {
            hasImmutableMetadataAccess(repository, owner, id);
            ExamRecord before = repository.attempt(id, user);
            if (before == null || before.getStudents().isEmpty()) return JSON_NOT_VALID_ID;
            ExamAttemptData next = StorageModel.copy(before.getStudents().get(0).getAttempt());
            next.unset("start_at");
            next.unset("finish_at");
            repository.saveAttempt(before, next);
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String rates(SeparatedQuizRepository repository, ObjectId id) {
        if (repository.immutableMetadata(id) == null) return JSON_NOT_VALID_ID;
        List<ExamRating> ratings = repository.ratings(id);
        Set<Object> ids = new HashSet<>();
        for (ExamRating rating : ratings) ids.add(rating.getUserId());
        Map<Object, Document> users = new HashMap<>();
        Document profile = new Document(USER_DIGEST.toMap()).append("phone", 1).append("mail", 1).append("city", 1).append("school", 1)
                .append("grade", 1).append("branches", 1).append("rank", 1);
        for (Document user : userRepository.find(in("_id", ids), profile)) users.put(user.get("_id"), user);
        Set<Object> missingRanks = new HashSet<>();
        for (Document user : users.values()) if (!user.containsKey("rank")) missingRanks.add(user.get("_id"));
        if (!missingRanks.isEmpty()) {
            Map<Object, Object> ranks = new HashMap<>();
            for (Document rank : tarazRepository.find(in("user_id", missingRanks), new Document("user_id", 1).append("rank", 1)))
                ranks.put(rank.get("user_id"), rank.get("rank"));
            for (Object user : missingRanks) users.get(user).put("rank", ranks.getOrDefault(user, -1));
        }
        JSONArray rows = new JSONArray();
        for (ExamRating rating : ratings) {
            Document user = users.get(rating.getUserId());
            if (user == null) continue;
            JSONObject row = new JSONObject().put("rate", rating.getFeedback().getRate()).put("rateAt", getSolarDate(
                    rating.getFeedback().getRateAt() == null ? System.currentTimeMillis() : rating.getFeedback().getRateAt()));
            fillJSONWithUser(row, user);
            rows.put(row);
        }
        return generateSuccessMsg(rows);
    }

    public static String fetchQuestions(SeparatedQuizRepository repository, ObjectId owner, ObjectId id) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
            ExamQuestionsView schema = metadata.getQuestions();
            List<Object> ids = schema.getIds() == null ? Collections.emptyList() : schema.getIds();
            List<Number> marks = schema.getMarks() == null ? Collections.emptyList() : schema.getMarks();
            if (marks.size() != ids.size()) return JSON_NOT_UNKNOWN;
            if (ids.isEmpty()) return generateSuccessMsg(new JSONArray());
            Map<Object, Document> questions = new HashMap<>();
            for (Document question : questionRepository.find(in("_id", ids), null)) questions.put(question.get("_id"), question);
            boolean essay = metadata.getMode() == KindQuiz.TASHRIHI;
            Map<Object, Integer> marked = essay ? repository.markedQuestionCounts(id) : Collections.emptyMap();
            int total = essay ? repository.registrationCount(id) : 0;
            Map<Object, ExamCorrectorView> assignments = new HashMap<>();
            Map<Object, Document> correctors = new HashMap<>();
            if (essay && metadata.getCorrectors() != null) for (ExamCorrectorView corrector : metadata.getCorrectors()) {
                if (corrector.getQuestions() == null) continue;
                for (Object question : corrector.getQuestions()) assignments.putIfAbsent(question, corrector);
                correctors.computeIfAbsent(corrector.getUserId(), user -> userRepository.findById((ObjectId) user));
            }
            ArrayList<Document> rows = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) {
                Document source = questions.get(ids.get(i));
                if (source == null) continue;
                Document question = new Document(source).append("no", i + 1).append("mark", marks.get(i));
                if (!question.containsKey("kind_question")) question.put("kind_question", "test");
                if (essay) {
                    if (schema.getUploadableList() != null && schema.getUploadableList().size() > i) question.put("can_upload", schema.getUploadableList().get(i));
                    question.put("total", total);
                    question.put("allMarked", marked.getOrDefault(ids.get(i), 0));
                    ExamCorrectorView corrector = assignments.get(ids.get(i));
                    Document user = corrector == null ? null : correctors.get(corrector.getUserId());
                    if (user != null) question.append("corrector", user.getString("first_name") + " " + user.getString("last_name"))
                            .append("correctorId", corrector.getId().toString());
                }
                rows.add(question);
            }
            return generateSuccessMsg(Utilities.convertList(rows, true, true, true, true, true, true));
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String updateQuestionMark(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, ObjectId question, Number mark, String uploadable) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
            int index = metadata.getQuestions().getIds().indexOf(question);
            if (index < 0) return JSON_NOT_VALID_ID;
            List<Number> marks = new ArrayList<>(metadata.getQuestions().getMarks());
            marks.set(index, mark.doubleValue());
            Document fields = new Document("questions.marks", marks);
            if (metadata.getQuestions().getUploadableList() != null && ("yes".equalsIgnoreCase(uploadable) || "no".equalsIgnoreCase(uploadable))) {
                List<Boolean> uploads = new ArrayList<>(metadata.getQuestions().getUploadableList());
                uploads.set(index, "yes".equalsIgnoreCase(uploadable));
                fields.put("questions.uploadable_list", uploads);
            }
            repository.updateSettings(id, fields);
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String arrangeQuestions(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, JSONObject input) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, id);
            if (Boolean.TRUE.equals(metadata.getPermute())) return generateErr("آزمون/تمرین موردنظر دارای ویژگی بر زدن است و این ویژگی برای این آزمون/تمرین بکار نمی رود.");
            if ((metadata.getStart() != null && metadata.getStart() < System.currentTimeMillis()) ||
                    (metadata.getStart() == null && repository.registrationCount(id) > 0))
                return generateErr("زمان آزمون/تمرین مورد نظر فرارسیده است و امکان ویرایش سوالات وجود ندارد.");
            JSONArray requested = input.getJSONArray("questionIds");
            ExamQuestionsView schema = metadata.getQuestions();
            if (requested.length() != schema.getIds().size()) return JSON_NOT_VALID_PARAMS;
            Set<Object> unique = new HashSet<>();
            List<Object> ids = new ArrayList<>();
            List<Number> marks = new ArrayList<>();
            List<Boolean> uploadable = schema.getUploadableList() == null ? null : new ArrayList<>();
            for (int i = 0; i < requested.length(); i++) {
                String value = requested.getString(i);
                if (!ObjectId.isValid(value)) return JSON_NOT_VALID_PARAMS;
                ObjectId question = new ObjectId(value);
                int index = schema.getIds().indexOf(question);
                if (index < 0 || !unique.add(question)) return JSON_NOT_VALID_PARAMS;
                ids.add(question);
                marks.add(schema.getMarks().get(index));
                if (uploadable != null) uploadable.add(schema.getUploadableList().get(index));
            }
            Document fields = new Document("questions._ids", ids).append("questions.marks", marks);
            if (uploadable != null) fields.put("questions.uploadable_list", uploadable);
            if (metadata.getMode() != KindQuiz.TASHRIHI) fields.put("questions.answers", new Binary(Utility.getAnswersByteArr(objectIds(ids))));
            repository.updateSettings(id, fields);
            return JSON_OK;
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static List<ObjectId> objectIds(List<Object> values) {
        List<ObjectId> ids = new ArrayList<>();
        for (Object value : values) ids.add((ObjectId) value);
        return ids;
    }

    public static String addBatchQuestionsToQuiz(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, MultipartFile file) {
        try {
            hasImmutableMetadataAccess(repository, owner, id);
            String filename = FileUtils.uploadTempFile(file);
            ArrayList<Row> rows;
            try { rows = Excel.read(filename); }
            finally { FileUtils.removeTempFile(filename); }
            if (rows == null) return generateErr("File is not valid");
            if (!rows.isEmpty()) rows.remove(0);
            JSONArray items = new JSONArray(), excepts = new JSONArray();
            int index = 0;
            for (Row row : rows) {
                index++;
                try {
                    if (row.getCell(0) == null) break;
                    if (row.getLastCellNum() < 2) { excepts.put(index); continue; }
                    items.put(new JSONObject().put("organizationId", Excel.getCellValue(row.getCell(0)).toString())
                            .put("mark", Double.parseDouble(Excel.getCellValue(row.getCell(1)).toString())));
                } catch (Exception failure) { excepts.put(index); }
            }
            return addQuestions(repository, hasImmutableMetadataAccess(repository, owner, id), items, excepts, 3.0, questionCodes(items));
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String addBatchQuestionsToQuiz(SeparatedQuizRepository repository, ObjectId owner, ObjectId id, JSONArray items, double mark) {
        try { return addQuestions(repository, hasImmutableMetadataAccess(repository, owner, id), items, new JSONArray(), mark, questionCodes(items)); }
        catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    private static Map<String, Document> questionCodes(JSONArray items) {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < items.length(); i++) {
            try { codes.add(items.get(i) instanceof JSONObject ? items.getJSONObject(i).getString("organizationId") : items.getString(i)); }
            catch (Exception ignored) { }
        }
        Map<String, Document> questions = new HashMap<>();
        for (Document question : questionRepository.find(in("organization_id", codes), null)) questions.putIfAbsent(question.getString("organization_id"), question);
        return questions;
    }

    private static String addQuestions(SeparatedQuizRepository repository, ImmutableExamMetadata metadata, JSONArray items, JSONArray excepts, double defaultMark, Map<String, Document> questions) {
        ExamQuestions schema = metadata.getQuestions() == null ? new ExamQuestions() : metadata.mutableCopy().getQuestions();
        if (schema.getIds() == null) schema.setIds(new ArrayList<>());
        if (schema.getMarks() == null) schema.setMarks(new ArrayList<>());
        boolean essay = metadata.getMode() == KindQuiz.TASHRIHI;
        if (essay && schema.getUploadableList() == null) schema.setUploadableList(new ArrayList<>());
        ArrayList<Document> added = new ArrayList<>();
        List<WriteModel<Document>> usage = new ArrayList<>();
        byte[] answers = schema.getAnswers() instanceof Binary ? ((Binary) schema.getAnswers()).getData() : new byte[0];
        for (int i = 0; i < items.length(); i++) {
            try {
                Object input = items.get(i);
                String code = input instanceof JSONObject ? ((JSONObject) input).getString("organizationId") : items.getString(i);
                double mark = input instanceof JSONObject && ((JSONObject) input).has("mark") ? ((JSONObject) input).getDouble("mark") : defaultMark;
                Document question = questions.get(code);
                if (question == null || essay != "tashrihi".equalsIgnoreCase(question.getString("kind_question"))) { excepts.put(i + 1); continue; }
                byte[] encoded = essay ? answers : Utility.addAnswerToByteArr(answers, question.getString("kind_question") == null ? "test" : question.getString("kind_question"),
                        !question.containsKey("kind_question") || "test".equalsIgnoreCase(question.getString("kind_question")) ?
                                new PairValue(question.getInteger("choices_count"), question.get("answer")) : question.get("answer"));
                schema.getIds().add(question.get("_id"));
                schema.getMarks().add(mark);
                if (essay) schema.getUploadableList().add(true);
                answers = encoded;
                Document row = new Document(question).append("mark", defaultMark);
                if (essay) row.put("canUpload", true);
                added.add(row);
                usage.add(new UpdateOneModel<>(eq("_id", question.get("_id")), new Document("$inc", new Document("used", 1))));
            } catch (Exception failure) { excepts.put(i + 1); }
        }
        if (!added.isEmpty()) {
            if (!essay) schema.setAnswers(new Binary(answers));
            repository.updateSettings(metadata.getId(), new Document("questions", schema.toMap()), "duration_sum");
            questionRepository.bulkWrite(usage);
        }
        return returnAddResponse(excepts, Utilities.convertList(added, true, true, true, true, true, true));
    }

    public static String removeQuestions(SeparatedQuizRepository repository, ObjectId id, JSONArray input) {
        try {
            ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, null, id);
            if (repository.type() == AllKindQuiz.OPEN && repository.registrationCount(id) > 0)
                return generateErr("دانش آموز/دانش آموزانی در این آزمون شرکت کرده اند و امکان حذف سوال وجود ندارد.");

            JSONArray excepts = new JSONArray(), removed = new JSONArray();
            Set<Object> deleted = new HashSet<>();
            for (int i = 0; i < input.length(); i++) {
                String value = input.getString(i);
                if (!ObjectId.isValid(value) || !metadata.getQuestions().getIds().contains(new ObjectId(value))) {
                    excepts.put(i + 1);
                    continue;
                }

                ObjectId question = new ObjectId(value);
                removed.put(question);
                deleted.add(question);
            }
            if (removed.isEmpty()) return JSON_NOT_VALID_PARAMS;

            ExamQuestions schema = metadata.mutableCopy().getQuestions();
            List<Object> ids = new ArrayList<>();
            List<Number> marks = new ArrayList<>();
            List<Boolean> uploadable = schema.getUploadableList() == null ? null : new ArrayList<>();
            for (int i = 0; i < schema.getIds().size(); i++) {
                if (deleted.contains(schema.getIds().get(i))) continue;
                ids.add(schema.getIds().get(i));
                marks.add(schema.getMarks().get(i));
                if (uploadable != null) uploadable.add(schema.getUploadableList().get(i));
            }
            schema.setIds(ids);
            schema.setMarks(marks);
            if (uploadable != null) schema.setUploadableList(uploadable);
            if (metadata.getMode() != KindQuiz.TASHRIHI) schema.setAnswers(new Binary(Utility.getAnswersByteArr(objectIds(ids))));
            repository.updateSettings(id, new Document("questions", schema.toMap()), "duration_sum");
            if (repository.type() == AllKindQuiz.IRYSC) questionRepository.updateMany(in("_id", deleted), new Document("$inc", new Document("used", -1)));
            return returnRemoveResponse(excepts, removed);
        } catch (Exception failure) { return generateErr(failure.getMessage()); }
    }

    public static String addQuestionToQuizzes(String code, SeparatedQuizRepository repository, ObjectId owner, JSONArray exams, double mark) {
        Document question = questionRepository.findBySecKey(code);
        if (question == null) return JSON_NOT_VALID_ID;

        JSONArray excepts = new JSONArray(), added = new JSONArray();
        JSONArray input = new JSONArray().put(code);
        for (int i = 0; i < exams.length(); i++) {
            String value = exams.getString(i);
            if (!ObjectId.isValid(value)) {
                excepts.put(i + 1);
                continue;
            }
            try {
                ImmutableExamMetadata metadata = hasImmutableMetadataAccess(repository, owner, new ObjectId(value));
                if (metadata.getQuestions().getIds() != null && metadata.getQuestions().getIds().contains(question.get("_id"))) {
                    excepts.put(i + 1);
                    continue;
                }

                JSONObject response = new JSONObject(
                        addQuestions(repository, metadata, input, new JSONArray(), mark, Collections.singletonMap(code, question))
                );
                if (!response.has("doneIds") || response.getJSONArray("doneIds").isEmpty()) {
                    excepts.put(i + 1);
                    continue;
                }

                added.put(QuestionController.convertDocToJSON(question).put("mark", mark));
            } catch (Exception failure) {
                excepts.put(i + 1);
            }
        }

        return returnAddResponse(excepts, added);
    }

}
