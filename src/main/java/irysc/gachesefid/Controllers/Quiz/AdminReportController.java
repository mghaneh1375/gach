package irysc.gachesefid.Controllers.Quiz;

import java.util.Map;
import java.util.stream.Collectors;
import java.util.Collections;
import irysc.gachesefid.Controllers.Question.Utilities;
import irysc.gachesefid.DB.Common;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Dto.Quiz.ExamReportResponses;
import irysc.gachesefid.Dto.Quiz.ExamResponses;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.QuestionType;
import irysc.gachesefid.Utility.Authorization;
import irysc.gachesefid.Utility.Excel;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Controllers.Quiz.Utility.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.*;

public class AdminReportController {

    private static String returnCustomQuizStats(Document std, ObjectId userId, String title) {

        Document config = getConfig();

        JSONObject data = new JSONObject();
        JSONArray lessons = new JSONArray();

        int totalCorrect = 0;
        for (Document lesson : std.getList("lessons", Document.class)) {

            Object[] stats = QuizAbstract.decodeCustomQuiz(lesson.get("stat", Binary.class).getData());
            totalCorrect += (int) stats[2];

            JSONObject jsonObject = new JSONObject()
                    .put("name", lesson.getString("name"))
                    .put("whites", stats[0])
                    .put("corrects", stats[1])
                    .put("incorrects", stats[2])
                    .put("total", (int) stats[0] + (int) stats[1] + (int) stats[2]);

            lessons.put(jsonObject);
        }

        JSONArray subjects = new JSONArray();
        for (Document subject : std.getList("subjects", Document.class)) {

            Object[] stats = QuizAbstract.decodeCustomQuiz(subject.get("stat", Binary.class).getData());

            JSONObject jsonObject = new JSONObject()
                    .put("name", subject.getString("name"))
                    .put("whites", stats[0])
                    .put("corrects", stats[1])
                    .put("incorrects", stats[2])
                    .put("total", (int) stats[0] + (int) stats[1] + (int) stats[2]);

            subjects.put(jsonObject);
        }

        data.put("lessons", lessons);
        data.put("subjects", subjects);
        data.put("totalCorrects", totalCorrect);

        data.put("quizName", title);

        if (config.containsKey("taraz_levels")) {
            List<Document> levels = config.getList("taraz_levels", Document.class);
            levels.sort(Comparator.comparing(o -> o.getInteger("priority")));

            JSONArray conditions = new JSONArray();
            for (int i = levels.size() - 1; i >= 0; i--) {
                Document level = levels.get(i);
                conditions.put(new JSONObject()
                        .put("min", level.getInteger("min"))
                        .put("max", level.getInteger("max"))
                        .put("color", level.getString("color")));
            }
            data.put("conditions", conditions);
        }

        data.put("student", new JSONObject().put("id", userId.toString()));
        return generateSuccessMsg(data);
    }

    public static void buildContentQuizTaraz(Document doc, Document std
    ) throws InvalidFieldsException {

        ArrayList<PairValue> studentAnswers = std.containsKey("answers") ?
                Utility.getAnswers(
                        std.get("answers", Binary.class).getData()
                ) : new ArrayList<>();

        ArrayList<ObjectId> questionIds = new ArrayList<>(
                doc.get("questions", Document.class).getList("_ids", ObjectId.class)
        );

        ArrayList<Document> questions = questionRepository.findByIds(
                questionIds, true
        );

        if (questions == null)
            throw new InvalidFieldsException("unknown");

        RegularQuizController.Taraz t = new RegularQuizController.Taraz(
                questions, std.getObjectId("_id"), studentAnswers
        );

        std.put("lessons", t.lessonsStatOutput);
        std.put("subjects", t.subjectsStatOutput);

        contentQuizRepository.replaceOne(doc.getObjectId("_id"), doc);

        Utilities.updateQuestionsStatWithByteArr(
                questions, t.questionStats
        );
    }

    public static void buildCustomQuizTaraz(Document doc, ObjectId quizId, ObjectId userId
    ) throws InvalidFieldsException {

        ArrayList<PairValue> studentAnswers = doc.containsKey("student_answers") ?
                Utility.getAnswers(
                        doc.get("student_answers", Binary.class).getData()
                ) : new ArrayList<>();

        ArrayList<Document> questions = questionRepository.findByIds(
                doc.getList("questions", ObjectId.class), true
        );

        if (questions == null)
            throw new InvalidFieldsException("unknown");

        RegularQuizController.Taraz t = new RegularQuizController.Taraz(
                questions, userId, studentAnswers
        );

        doc.put("lessons", t.lessonsStatOutput);
        doc.put("subjects", t.subjectsStatOutput);

        customQuizRepository.replaceOne(quizId, doc);

        Utilities.updateQuestionsStatWithByteArr(
                questions, t.questionStats
        );

    }

    public static String getStudentStatCustomQuiz(ObjectId quizId, ObjectId userId) {

        Document doc = customQuizRepository.findOne(
                and(
                        eq("_id", quizId),
                        eq("user_id", userId),
                        ne("status", "wait")
                ), null
        );

        if (doc == null || !doc.containsKey("start_at") ||
                doc.get("start_at") == null)
            return JSON_NOT_ACCESS;

        int neededTime = doc.getInteger("duration");
        long curr = System.currentTimeMillis();

        int untilYetInSecondFormat =
                (int) ((curr - doc.getLong("start_at")) / 1000);

        int reminder = neededTime - untilYetInSecondFormat;

        if (reminder > 0)
            return generateErr("زمان مرور آزمون هنوز فرانرسیده است.");

        if (!doc.getString("status").equalsIgnoreCase("finished")) {
            doc.put("status", "finished");
            try {
                buildCustomQuizTaraz(doc, quizId, userId);
            } catch (InvalidFieldsException e) {
                return generateErr(e.getMessage());
            }
            doc = customQuizRepository.findById(quizId);
        }

        return returnCustomQuizStats(doc, userId, doc.getString("name"));
    }

    public static String getStudentStatContentQuiz(ObjectId quizId, ObjectId userId) {

        Document doc = contentQuizRepository.findById(quizId);

        if (doc == null)
            return JSON_NOT_VALID_ID;

        Document std = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                doc.getList("students", Document.class), "_id", userId
        );

        if (std == null || !std.containsKey("start_at"))
            return JSON_NOT_ACCESS;

        long curr = System.currentTimeMillis();

        if (!std.containsKey("lessons") || !std.containsKey("subjects")) {
            std.put("last_build", curr);
            try {
                buildContentQuizTaraz(doc, std);

                doc = contentQuizRepository.findById(quizId);

                std = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                        doc.getList("students", Document.class), "_id", userId
                );

            } catch (InvalidFieldsException e) {
                return generateErr(e.getMessage());
            }
        }

        return returnCustomQuizStats(std, userId, doc.getString("title"));
    }

    public static String getStudentStat(
            SeparatedQuizRepository repository, boolean admin,
            ObjectId quizId, ObjectId studentId, boolean anonymous
    ) {
        Document studentDoc = userRepository.findById(studentId);
        if (studentDoc == null) return JSON_NOT_VALID_ID;

        boolean irysc = repository.type() == AllKindQuiz.IRYSC;
        if (anonymous && !irysc) return JSON_NOT_ACCESS;

        ExamRecord record = repository.studentReport(quizId, studentId);
        if (record == null) return JSON_NOT_VALID_ID;

        ExamMetadata metadata = record.getMetadata();
        if (!admin && !Boolean.TRUE.equals(metadata.getVisibility())) {
            return JSON_NOT_ACCESS;
        }

        if (!admin && Boolean.FALSE.equals(metadata.getShowResultsAfterCorrection())) {
            return generateErr("زمان رویت نتایج آزمون هنوز فرا نرسیده است.");
        }

        if (anonymous && !Boolean.TRUE.equals(metadata.getShowResultsAfterCorrectionNotLoginUsers())) {
            return generateErr("برای رویت نتایج باید وارد سامانه شوید.");
        }

        if (record.getStudents().isEmpty()) return JSON_NOT_VALID_ID;

        if (!irysc) {
            Long start = record.getStudents().get(0).getAttempt().getStartAt();
            if (start == null || ExamResponses.duration(metadata) - (System.currentTimeMillis() - start) / 1000 > 0)
                return generateErr("هنوز زمان مشاهده نتایج فرا نرسیده است.");

            ExamReportData report = record.getReport();
            if (report.getLastBuildAt() == null || (report.getLastFinishedAt() != null && report.getLastBuildAt() < report.getLastFinishedAt())) {
                String rebuilt = QuizController.createTaraz(repository, null, quizId);
                if (new JSONObject(rebuilt).optString("status").equals("nok")) return rebuilt;
                record = repository.studentReport(quizId, studentId);
            }
        }

        ExamReportData report = record.getReport();
        if (report.getGeneralStat() == null || report.getRankingList() == null) {
            return generateErr("زمان رویت نتایج آزمون هنوز فرا نرسیده است.");
        }

        ExamRanking ranking = report.getRankingList().stream().filter(rank -> studentId.equals(rank.getUserId())).findFirst().orElse(null);
        if (ranking == null) return JSON_NOT_UNKNOWN;

        int total = iryscQuizRepository.countMetadata(and(in("_id", iryscQuizRepository.enrolledExams(studentId)), lt("start", System.currentTimeMillis())));
        return generateSuccessMsg(ExamReportResponses.student(record.getMetadata(), record.getStudents().get(0).getResult(),
                report.getGeneralStat(), ranking, studentDoc, getConfig(), total));
    }

    public static String getStudentStat(
            ObjectId quizId, ObjectId studentId
    ) {
        try {
            Document studentDoc = userRepository.findById(studentId);
            if (studentDoc == null)
                return JSON_NOT_VALID_ID;

            Document quiz = hasProtectedAccess(schoolQuizRepository, null, quizId);
            List<Document> students = quiz.getList("students", Document.class);
            Document student = searchInDocumentsKeyVal(
                    students, "_id", studentId
            );
            if (student == null)
                return JSON_NOT_VALID_ID;

            long curr = System.currentTimeMillis();
            Document config = getConfig();
            if (
                    !quiz.containsKey("general_stat") ||
                            !quiz.containsKey("ranking_list")
            ) {
                return generateErr("زمان رویت نتایج آزمون هنوز فرا نرسیده است.");
            }

            Document studentGeneralStat = searchInDocumentsKeyVal(
                    quiz.getList("ranking_list", Document.class),
                    "_id", studentId
            );

            if (studentGeneralStat == null)
                return JSON_NOT_UNKNOWN;

            ExamMetadata metadata = new ExamMetadata();
            metadata.setTitle(quiz.getString("title"));
            metadata.setMode(KindQuiz.fromValue(quiz.getString("mode")));
            ExamRanking ranking = new ExamRanking();
            ranking.setUserId(studentId);
            ranking.setStat(studentGeneralStat.get("stat"));
            int totalQuizzes = iryscQuizRepository.countMetadata(and(in("_id", iryscQuizRepository.enrolledExams(studentId)), lt("start", curr)));

            return generateSuccessMsg(
                    ExamReportResponses.student(
                            metadata,
                            StorageModel.fromMap(new Document("lessons", student.get("lessons"))
                                    .append("subjects", student.get("subjects")), ExamStudentResultData.class
                            ),
                            StorageModel.fromMap(quiz.get("general_stat", Document.class), ExamGeneralStatistics.class),
                            ranking,
                            studentDoc,
                            config,
                            totalQuizzes
                    )
            );
        } catch (InvalidFieldsException e) {
            return JSON_NOT_ACCESS;
        }
    }

    private static String getTashrihiQuizAnswerSheet(Document quiz, Document student) {
        boolean isQRNeeded = (boolean) quiz.getOrDefault("is_q_r_needed", true);
        //todo: check
        if (isQRNeeded && !quiz.containsKey("cropped"))
            return generateErr("برش پاسخ برگها هنوز صورت نگرفته است.");

        Document studentDoc;

        if (student != null && isQRNeeded) {
            studentDoc = userRepository.findById(student.getObjectId("_id"));
            if (studentDoc == null)
                return JSON_NOT_UNKNOWN;

            String prefix = FileUtils.uploadDir + "tashrihi_answer_sheets/" + quiz.getObjectId("_id");
            prefix += "/";

            File f = new File(prefix + studentDoc.getString("NID"));

            if (!f.exists() || !f.isDirectory())
                return generateErr("پاسخ برگ دانش آموز موردنظر هنوز برش نخورده است");

            File[] files = f.listFiles();
            if (files == null)
                return generateErr("پاسخ برگ دانش آموز موردنظر هنوز برش نخورده است");

            JSONArray answerSheets = new JSONArray();

            prefix = "tashrihi_answer_sheets/" + quiz.getObjectId("_id") + "/" +
                    studentDoc.getString("NID") + "/";

            for (File itr : files) {

                if (itr.getName().equals(".") || itr.getName().equals(".."))
                    continue;

                answerSheets.put(STATICS_SERVER + prefix + itr.getName());
            }

            if (answerSheets.length() == 0)
                return generateErr("پاسخ برگ دانش آموز موردنظر هنوز برش نخورده است");

            return generateSuccessMsg(answerSheets);
        }

        return JSON_OK;
    }

    public static String getQuizAnswerSheets(Common db, ObjectId userId,
                                             ObjectId quizId, ObjectId studentId) {
        try {
            Document doc = hasAccess(db, userId, quizId);
            List<Document> students = doc.getList("students", Document.class);
            int idx = -1;

            if (studentId != null) {

                idx = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyValIdx(
                        students, "_id", studentId
                );

                if (idx == -1)
                    return JSON_NOT_VALID_PARAMS;
            }

            if (doc.getOrDefault("mode", KindQuiz.REGULAR.getName()).toString()
                    .equalsIgnoreCase(KindQuiz.TASHRIHI.getName()))
                return getTashrihiQuizAnswerSheet(doc, idx == -1 ? null : students.get(idx));
//            if(doc.getBoolean("is_online") ||
//                    !doc.getString("mode").equalsIgnoreCase(KindQuiz.REGULAR.getName())
//            )
//                return JSON_NOT_VALID_ID;

            JSONObject jsonObject = new JSONObject();
            JSONArray answersJsonArray = new JSONArray();

            Document questions = doc.get("questions", Document.class);
            List<Number> marks = questions.getList("marks", Number.class);
            ArrayList<PairValue> pairValues = Utility.getAnswers(((Binary) questions.getOrDefault("answers", new byte[0])).getData());
            fillWithAnswerSheetData(answersJsonArray, null, pairValues, marks);
            jsonObject.put("answers", answersJsonArray);

            JSONArray jsonArray = new JSONArray();

            for (Document student : students) {
                if (studentId != null && !studentId.equals(student.get("_id"))) continue;

                Document user = userRepository.findById(
                        student.getObjectId("_id")
                );

                String answerSheet = (String) student.getOrDefault("answer_sheet", "");
                String answerSheetAfterCorrection = (String) student.getOrDefault("answer_sheet_after_correction", "");

                ArrayList<PairValue> stdAnswers = Utility.getAnswers(((Binary) student.getOrDefault("answers", new byte[0])).getData());
                JSONArray stdAnswersJSON = new JSONArray();

                for (int i = 0; i < pairValues.size(); i++) {
                    if (i >= stdAnswers.size())
                        stdAnswersJSON.put("");
                    else {
                        if (pairValues.get(i).getKey().toString().equalsIgnoreCase(QuestionType.TEST.getName()))
                            stdAnswersJSON.put(((PairValue) stdAnswers.get(i).getValue()).getValue());
                        else
                            stdAnswersJSON.put(stdAnswers.get(i).getValue());
                    }
                }

                JSONObject tmp = new JSONObject()
                        .put("answers", stdAnswersJSON)
                        .put("answerSheet", answerSheet.isEmpty() ? "" :
                                STATICS_SERVER + "answer_sheets/" + answerSheet)
                        .put("answerSheetAfterCorrection", answerSheetAfterCorrection.isEmpty() ? "" :
                                STATICS_SERVER + "answer_sheets/" + answerSheetAfterCorrection);

                irysc.gachesefid.Utility.Utility.fillJSONWithUser(tmp, user);
                jsonArray.put(tmp);
            }

            jsonObject.put("students", jsonArray);
            return generateSuccessMsg(jsonObject);

        } catch (Exception x) {
            System.out.println(x.getMessage());
            return null;
        }
    }

    public static String getStudentAnswerSheetCustomQuiz(ObjectId quizId, ObjectId studentId) {

        Document doc = customQuizRepository.findOne(
                and(
                        eq("_id", quizId),
                        eq("user_id", studentId),
                        ne("status", "wait")
                ), null
        );

        if (doc == null || !doc.containsKey("start_at") ||
                doc.get("start_at") == null)
            return JSON_NOT_ACCESS;

        int neededTime = doc.getInteger("duration");
        long curr = System.currentTimeMillis();

        int untilYetInSecondFormat =
                (int) ((curr - doc.getLong("start_at")) / 1000);

        int reminder = neededTime - untilYetInSecondFormat;

        if (reminder > 0)
            return generateErr("زمان مرور آزمون هنوز فرانرسیده است.");

        ArrayList<PairValue> pairValues = Utility.getAnswers(
                ((Binary) doc.getOrDefault("answers", new byte[0])).getData()
        );

        ArrayList<Number> marks = new ArrayList<>();
        for (int i = 0; i < doc.getList("questions", ObjectId.class).size(); i++)
            marks.add(3.0);

        JSONArray answersJsonArray = new JSONArray();
        fillWithAnswerSheetData(answersJsonArray, null, pairValues, marks);
        Binary binary = (Binary) doc.getOrDefault("student_answers", null);
        ArrayList<PairValue> stdAnswers = binary == null ? new ArrayList<>() : Utility.getAnswers(binary.getData());

        for (int i = 0; i < pairValues.size(); i++) {

            if (i >= stdAnswers.size())
                answersJsonArray.getJSONObject(i).put("studentAns", "");
            else {
                if (pairValues.get(i).getKey().toString().equalsIgnoreCase(QuestionType.TEST.getName()))
                    answersJsonArray.getJSONObject(i).put("studentAns", ((PairValue) stdAnswers.get(i).getValue()).getValue());
                else
                    answersJsonArray.getJSONObject(i).put("studentAns", stdAnswers.get(i).getValue());
            }
        }

        return generateSuccessMsg(answersJsonArray);
    }

    public static String getStudentAnswerSheet(Common db, ObjectId userId,
                                               ObjectId quizId, ObjectId studentId) {
        try {
            Document doc = hasPublicAccess(db, userId, quizId);

            if (!((boolean) doc.getOrDefault("show_results_after_correction", true)))
                return generateErr("زمان رویت نتایج فرانرسیده است.");

            List<Document> students = doc.getList("students", Document.class);

            Document student = searchInDocumentsKeyVal(
                    students, "_id", studentId
            );
            if (student == null)
                return JSON_NOT_ACCESS;

            if (doc.getOrDefault("mode", KindQuiz.REGULAR.getName()).toString()
                    .equalsIgnoreCase(KindQuiz.TASHRIHI.getName()))
                return getTashrihiQuizAnswerSheet(doc, student);

            Document questions = doc.get("questions", Document.class);

            List<Number> marks = questions.getList("marks", Number.class);
            List<Integer> choicesCounts = questions.getList("choices_counts", Integer.class);

            boolean isPDFQuiz = doc.getBoolean("pdf_quiz", false);
            ArrayList<PairValue> pairValues = null;

            if (!isPDFQuiz)
                pairValues = Utility.getAnswers(((Binary) questions.getOrDefault("answers", new Binary(new byte[0]))).getData());

            List<Binary> questionStats = null;
            if (doc.containsKey("question_stat")) {
                questionStats = doc.getList("question_stat", Binary.class);
                if (
                        (isPDFQuiz && questionStats.size() != doc.getInteger("q_no")) ||
                                (!isPDFQuiz && questionStats.size() != pairValues.size())
                )
                    questionStats = null;
            }

            JSONArray answersJsonArray = new JSONArray();
            if (isPDFQuiz) {
                fillWithAnswerSheetDataPDFQuiz(answersJsonArray, questionStats,
                        questions.getList("answers", Integer.class), marks, choicesCounts
                );
            } else
                fillWithAnswerSheetData(answersJsonArray, questionStats, pairValues, marks);

            ArrayList<PairValue> stdAnswers = Utility.getAnswers(((Binary) student.getOrDefault("answers", new Binary(new byte[0]))).getData());

            if (isPDFQuiz) {
                for (int i = 0; i < doc.getInteger("q_no"); i++) {
                    if (i >= stdAnswers.size())
                        answersJsonArray.getJSONObject(i).put("studentAns", "");
                    else
                        answersJsonArray.getJSONObject(i).put("studentAns", ((PairValue) stdAnswers.get(i).getValue()).getValue());
                }
            } else {
                for (int i = 0; i < pairValues.size(); i++) {

                    if (i >= stdAnswers.size())
                        answersJsonArray.getJSONObject(i).put("studentAns", "");
                    else {
                        if (pairValues.get(i).getKey().toString().equalsIgnoreCase(QuestionType.TEST.getName()))
                            answersJsonArray.getJSONObject(i).put("studentAns", ((PairValue) stdAnswers.get(i).getValue()).getValue());
                        else {
                            try {
                                answersJsonArray.getJSONObject(i).put("studentAns", stdAnswers.get(i).getValue());
                            } catch (Exception x) {
                                answersJsonArray.getJSONObject(i).put("studentAns", "");
                            }
                        }
                    }
                }
            }

            return generateSuccessMsg(answersJsonArray);

        } catch (Exception x) {
            return generateErr(x.getMessage());
        }
    }

    //todo : other accesses
    public static String getStateReport(Common db, ObjectId quizId) {
        Document quiz = db.findById(quizId);
        if (quiz == null)
            return JSON_NOT_VALID_ID;

        if (!quiz.containsKey("ranking_list"))
            return JSON_NOT_ACCESS;

        return stateReport(quiz.getList("ranking_list", Document.class), row -> row.getObjectId("_id"), row -> row.get("stat", Binary.class).getData());
    }

    public static String getStateReport(SeparatedQuizRepository db, ObjectId quizId) {
        ExamReportData report = db.report(quizId, new Document("ranking_list", 1));
        if (report == null) return JSON_NOT_VALID_ID;
        if (report.getRankingList() == null) return JSON_NOT_ACCESS;
        return stateReport(report.getRankingList(), rank -> (ObjectId) rank.getUserId(), rank -> ((Binary) rank.getStat()).getData());
    }

    private static <T> String stateReport(List<T> rankingList, Function<T, ObjectId> userId, Function<T, byte[]> statistics) {
        JSONArray data = new JSONArray();

        HashMap<ObjectId, ArrayList<Integer>> stateTaraz = new HashMap<>();
        HashMap<ObjectId, ObjectId> citiesState = new HashMap<>();
        ArrayList<Integer> unknownTaraz = new ArrayList<>();

        ArrayList<ObjectId> studentIds = new ArrayList<>();

        for (T itr : rankingList) {
            studentIds.add(userId.apply(itr));
        }

        ArrayList<Document> studentsInfo = userRepository.findByIds(studentIds, true);

        int k = 0;
        for (T itr : rankingList) {
            Object[] stats = QuizAbstract.decodeFormatGeneral(statistics.apply(itr));

            if (studentsInfo.get(k).get("city") == null)
                unknownTaraz.add((Integer) stats[0]);
            else {
                ObjectId cityId = studentsInfo.get(k)
                        .get("city", Document.class).getObjectId("_id");

                ObjectId stateId;

                if (citiesState.containsKey(cityId))
                    stateId = citiesState.get(cityId);
                else {
                    Document city = cityRepository.findById(cityId);
                    stateId = city.getObjectId("state_id");
                    citiesState.put(cityId, stateId);
                }

                ArrayList<Integer> tmp;
                if (stateTaraz.containsKey(stateId))
                    tmp = stateTaraz.get(stateId);
                else
                    tmp = new ArrayList<>();

                tmp.add((Integer) stats[0]);
                stateTaraz.put(stateId, tmp);
            }
            k++;
        }

        List<JSONObject> list = new ArrayList<>();
        for (ObjectId stateId : stateTaraz.keySet()) {

            Document state = stateRepository.findById(stateId);
            ArrayList<Integer> allTaraz = stateTaraz.get(stateId);

            int sum = 0;
            for (int itr : allTaraz)
                sum += itr;

            list.add(new JSONObject()
                    .put("label", state.getString("name"))
                    .put("count", allTaraz.size())
                    .put("avg", sum / allTaraz.size())
            );
        }

        if (unknownTaraz.size() > 0) {

            int sum = 0;
            for (int itr : unknownTaraz)
                sum += itr;

            list.add(new JSONObject()
                    .put("label", "نامشخص")
                    .put("count", unknownTaraz.size())
                    .put("avg", sum / unknownTaraz.size())
            );

        }

        list.sort(Comparator.comparingDouble(o -> o.getDouble("avg")));

        k = 1;
        for (int i = list.size() - 1; i >= 0; i--)
            data.put(list.get(i).put("rank", k++));

        return generateSuccessMsg(data);
        }

    public static String getCityReport(Common db, ObjectId quizId) {

        Document quiz = db.findById(quizId);
        if (quiz == null)
            return JSON_NOT_VALID_ID;

        if (!quiz.containsKey("ranking_list"))
            return JSON_NOT_ACCESS;

        return cityReport(quiz.getList("ranking_list", Document.class), row -> row.getObjectId("_id"), row -> row.get("stat", Binary.class).getData());
    }

    public static String getCityReport(SeparatedQuizRepository db, ObjectId quizId) {
        ExamReportData report = db.report(quizId, new Document("ranking_list", 1));
        if (report == null) return JSON_NOT_VALID_ID;
        if (report.getRankingList() == null) return JSON_NOT_ACCESS;
        return cityReport(report.getRankingList(), rank -> (ObjectId) rank.getUserId(), rank -> ((Binary) rank.getStat()).getData());
    }

    private static <T> String cityReport(List<T> rankingList, Function<T, ObjectId> userId, Function<T, byte[]> statistics) {
        JSONArray data = new JSONArray();

        HashMap<ObjectId, ArrayList<Integer>> cityTaraz = new HashMap<>();
        HashMap<ObjectId, String> cities = new HashMap<>();
        ArrayList<Integer> unknownTaraz = new ArrayList<>();

        ArrayList<ObjectId> studentIds = new ArrayList<>();

        for (T itr : rankingList)
            studentIds.add(userId.apply(itr));

        ArrayList<Document> studentsInfo = userRepository.findByIds(studentIds, true);
        int k = 0;

        for (T itr : rankingList) {
            Object[] stats = QuizAbstract.decodeFormatGeneral(statistics.apply(itr));

            Document city = studentsInfo.get(k)
                    .get("city", Document.class);

            if (city == null)
                unknownTaraz.add((Integer) stats[0]);
            else {

                ObjectId cityId = city.getObjectId("_id");

                if (!cities.containsKey(cityId))
                    cities.put(cityId, city.getString("name"));

                ArrayList<Integer> tmp;
                if (cityTaraz.containsKey(cityId))
                    tmp = cityTaraz.get(cityId);
                else
                    tmp = new ArrayList<>();

                tmp.add((Integer) stats[0]);
                cityTaraz.put(cityId, tmp);
            }
            k++;
        }

        List<JSONObject> list = new ArrayList<>();
        for (ObjectId cityId : cityTaraz.keySet()) {

            ArrayList<Integer> allTaraz = cityTaraz.get(cityId);

            int sum = 0;
            for (int itr : allTaraz)
                sum += itr;

            list.add(new JSONObject()
                    .put("label", cities.get(cityId))
                    .put("count", allTaraz.size())
                    .put("avg", sum / allTaraz.size())
            );
        }

        if (!unknownTaraz.isEmpty()) {

            int sum = 0;
            for (int itr : unknownTaraz)
                sum += itr;

            list.add(new JSONObject()
                    .put("label", "نامشخص")
                    .put("count", unknownTaraz.size())
                    .put("avg", sum / unknownTaraz.size())
            );

        }

        list.sort(Comparator.comparingDouble(o -> o.getDouble("avg")));

        k = 1;
        for (int i = list.size() - 1; i >= 0; i--)
            data.put(list.get(i).put("rank", k++));

        return generateSuccessMsg(data);
        }

    public static String getSchoolReport(Common db, ObjectId quizId) {
        Document quiz = db.findById(quizId);
        if (quiz == null)
            return JSON_NOT_VALID_ID;

        if (!quiz.containsKey("ranking_list"))
            return JSON_NOT_ACCESS;

        return schoolReport(quiz.getList("ranking_list", Document.class), row -> row.getObjectId("_id"), row -> row.get("stat", Binary.class).getData());
    }

    public static String getSchoolReport(SeparatedQuizRepository db, ObjectId quizId) {
        ExamReportData report = db.report(quizId, new Document("ranking_list", 1));
        if (report == null) return JSON_NOT_VALID_ID;
        if (report.getRankingList() == null) return JSON_NOT_ACCESS;
        return schoolReport(report.getRankingList(), rank -> (ObjectId) rank.getUserId(), rank -> ((Binary) rank.getStat()).getData());
    }

    private static <T> String schoolReport(List<T> rankingList, Function<T, ObjectId> userId, Function<T, byte[]> statistics) {
        JSONArray data = new JSONArray();

        HashMap<ObjectId, ArrayList<Integer>> schoolTaraz = new HashMap<>();
        HashMap<ObjectId, String> schools = new HashMap<>();

        ArrayList<Integer> unknownTaraz = new ArrayList<>();

        ArrayList<ObjectId> studentIds = new ArrayList<>();

        for (T itr : rankingList) {
            studentIds.add(userId.apply(itr));
        }

        ArrayList<Document> studentsInfo = userRepository.findByIds(studentIds, true);

        int k = 0;
        for (T itr : rankingList) {
            Object[] stats = QuizAbstract.decodeFormatGeneral(statistics.apply(itr));
            Document school = studentsInfo.get(k)
                    .get("school", Document.class);

            if (school == null)
                unknownTaraz.add((Integer) stats[0]);
            else {

                ObjectId schoolId = school.getObjectId("_id");

                if (!schools.containsKey(schoolId))
                    schools.put(schoolId, school.getString("name"));

                ArrayList<Integer> tmp;
                if (schoolTaraz.containsKey(schoolId))
                    tmp = schoolTaraz.get(schoolId);
                else
                    tmp = new ArrayList<>();

                tmp.add((Integer) stats[0]);
                schoolTaraz.put(schoolId, tmp);
            }
            k++;
        }

        List<JSONObject> list = new ArrayList<>();
        for (ObjectId schoolId : schoolTaraz.keySet()) {

            ArrayList<Integer> allTaraz = schoolTaraz.get(schoolId);

            int sum = 0;
            for (int itr : allTaraz)
                sum += itr;

            list.add(new JSONObject()
                    .put("label", schools.get(schoolId))
                    .put("count", allTaraz.size())
                    .put("avg", sum / allTaraz.size())
            );
        }

        if (unknownTaraz.size() > 0) {

            int sum = 0;
            for (int itr : unknownTaraz)
                sum += itr;

            list.add(new JSONObject()
                    .put("label", "نامشخص")
                    .put("count", unknownTaraz.size())
                    .put("avg", sum / unknownTaraz.size())
            );
        }

        list.sort(Comparator.comparingDouble(o -> o.getDouble("avg")));

        k = 1;
        for (int i = list.size() - 1; i >= 0; i--)
            data.put(list.get(i).put("rank", k++));

        return generateSuccessMsg(data);
        }

    public static String getGenderReport(Common db, ObjectId quizId) {


        Document quiz = db.findById(quizId);
        if (quiz == null)
            return JSON_NOT_VALID_ID;

        if (!quiz.containsKey("ranking_list"))
            return JSON_NOT_ACCESS;

        return genderReport(quiz.getList("ranking_list", Document.class), row -> row.getObjectId("_id"), row -> row.get("stat", Binary.class).getData());
    }

    public static String getGenderReport(SeparatedQuizRepository db, ObjectId quizId) {
        ExamReportData report = db.report(quizId, new Document("ranking_list", 1));
        if (report == null) return JSON_NOT_VALID_ID;
        if (report.getRankingList() == null) return JSON_NOT_ACCESS;
        return genderReport(report.getRankingList(), rank -> (ObjectId) rank.getUserId(), rank -> ((Binary) rank.getStat()).getData());
    }

    private static <T> String genderReport(List<T> rankingList, Function<T, ObjectId> userId, Function<T, byte[]> statistics) {
        JSONArray data = new JSONArray();

        ArrayList<Integer> maleTaraz = new ArrayList<>();
        ArrayList<Integer> femaleTaraz = new ArrayList<>();
        ArrayList<Integer> unknownTaraz = new ArrayList<>();

        ArrayList<ObjectId> studentIds = new ArrayList<>();

        for (T itr : rankingList)
            studentIds.add(userId.apply(itr));

        ArrayList<Document> studentsInfo = userRepository.findByIds(studentIds, true);

        int k = 0;

        for (T itr : rankingList) {
            Object[] stats = QuizAbstract.decodeFormatGeneral(statistics.apply(itr));

            if (!studentsInfo.get(k).containsKey("sex") ||
                    studentsInfo.get(k).get("sex") == null
            )
                unknownTaraz.add((int) stats[0]);
            else if (studentsInfo.get(k).getString("sex").equalsIgnoreCase("male"))
                maleTaraz.add((int) stats[0]);
            else
                femaleTaraz.add((int) stats[0]);

            k++;
        }

        List<JSONObject> list = new ArrayList<>();

        int sum = 0;
        for (int itr : maleTaraz)
            sum += itr;

        list.add(new JSONObject()
                .put("label", "آقا")
                .put("count", maleTaraz.size())
                .put("avg", maleTaraz.isEmpty() ? 0 : sum / maleTaraz.size())
        );

        sum = 0;
        for (int itr : femaleTaraz)
            sum += itr;

        list.add(new JSONObject()
                .put("label", "خانم")
                .put("count", femaleTaraz.size())
                .put("avg", femaleTaraz.isEmpty() ? 0 : sum / femaleTaraz.size())
        );

        if (!unknownTaraz.isEmpty()) {
            sum = 0;
            for (int itr : unknownTaraz)
                sum += itr;

            list.add(new JSONObject()
                    .put("label", "نامشخص")
                    .put("count", unknownTaraz.size())
                    .put("avg", sum / unknownTaraz.size())
            );

        }

        list.sort(Comparator.comparingDouble(o -> o.getDouble("avg")));

        k = 1;
        for (int i = list.size() - 1; i >= 0; i--)
            data.put(list.get(i).put("rank", k++));

        return generateSuccessMsg(data);
        }

    public static String getAuthorReport(Common db, ObjectId quizId) {

        Document quiz = db.findById(quizId);
        if (quiz == null)
            return JSON_NOT_VALID_ID;

        JSONArray data = new JSONArray();

        HashMap<String, ArrayList<Integer>> authorPercents = new HashMap<>();

        List<ObjectId> questionIds = quiz.get("questions", Document.class).getList("_ids", ObjectId.class);

        ArrayList<Document> questions = questionRepository.findByIds(questionIds, true);

        if (questions == null)
            return JSON_NOT_UNKNOWN;

        List<Binary> questionStats = null;

        if (quiz.containsKey("question_stat")) {
            questionStats = quiz.getList("question_stat", Binary.class);

            if (questionStats.size() != questions.size())
                questionStats = null;
        }

        int k = 0;

        for (Document itr : questions) {

            String author = itr.getString("author");

            ArrayList<Integer> tmp;
            if (authorPercents.containsKey(author))
                tmp = authorPercents.get(author);
            else
                tmp = new ArrayList<>();

            if (questionStats != null) {
                byte[] stats = questionStats.get(k).getData();
                int percent = (stats[1] * 100) / (stats[0] + stats[1] + stats[2]);
                tmp.add(percent);
            } else
                tmp.add(0);

            authorPercents.put(author, tmp);
            k++;
        }

        for (String author : authorPercents.keySet()) {

            ArrayList<Integer> allPercent = authorPercents.get(author);

            int sum = 0;
            for (int itr : allPercent) {
                sum += itr;
            }

            data.put(new JSONObject()
                    .put("label", author)
                    .put("count", allPercent.size())
                    .put("avg", sum / allPercent.size())
            );
        }

        return generateSuccessMsg(data);
    }

    private static ArrayList<Document> filterStudentsWithAccess(ArrayList<ObjectId> students,
                                                                Document user) {

        List<String> accesses = user.getList("accesses", String.class);

        boolean isAdmin = Authorization.isAdmin(accesses);
        ArrayList<ObjectId> studentsIdAfterFilter = new ArrayList<>();

        if (isAdmin)
            studentsIdAfterFilter = students;
        else {

            if (Authorization.isSchool(accesses)) {

                if (!user.containsKey("students"))
                    return null;

                List<ObjectId> myStudentsId = user.getList("students", ObjectId.class);
                for (ObjectId std : students) {

                    if (!myStudentsId.contains(std))
                        continue;

                    studentsIdAfterFilter.add(std);
                }
            }

            if (Authorization.isAdvisor(accesses)) {

                if (!user.containsKey("students"))
                    return null;

                List<Document> myStudents = user.getList("students", Document.class);
                for (ObjectId std : students) {

                    if (searchInDocumentsKeyValIdx(myStudents, "_id", std) == -1)
                        continue;

                    studentsIdAfterFilter.add(std);
                }
            }

        }

        return userRepository.findByIds(
                studentsIdAfterFilter, true
        );
    }

    public static String getParticipantReport(Common db, ObjectId quizId, Document user) {

        Document quiz = db.findById(quizId);
        if (quiz == null)
            return JSON_NOT_VALID_ID;

        JSONArray data = new JSONArray();
        List<Document> students = quiz.getList("students", Document.class);
        ArrayList<ObjectId> studentsIdBeforeFilter = new ArrayList<>();

        boolean payByStudent = (boolean) quiz.getOrDefault("pay_by_student", false);

        for (Document student : students) {

            if (payByStudent && !student.containsKey("paid"))
                continue;

            studentsIdBeforeFilter.add(student.getObjectId("_id"));
        }

        ArrayList<Document> studentsInfo = filterStudentsWithAccess(
                studentsIdBeforeFilter,
                user
        );

        if (studentsInfo == null || studentsInfo.size() == 0)
            return JSON_NOT_ACCESS;

        int i = 0;
        for (Document student : studentsInfo) {
            JSONObject jsonObject = new JSONObject()
                    .put("startAt", students.get(i).containsKey("start_at") && students.get(i).get("start_at") != null ?
                            getSolarDate(students.get(i).getLong("start_at")) : "")
                    .put("finishAt", students.get(i).containsKey("finish_at") && students.get(i).get("finish_at") != null ?
                            getSolarDate(students.get(i).getLong("finish_at")) : "")
                    .put("name", student.getString("first_name") + " " + student.getString("last_name"))
                    .put("id", student.getObjectId("_id"));

            data.put(jsonObject);
            i++;
        }

        return generateSuccessMsg(data);
    }

    public static ArrayList<Document> createQuizQuestionsList(List<ObjectId> questions,
                                                              List<Double> questionsMark,
                                                              boolean useFromDatabase) {

        ArrayList<Document> questionsList = new ArrayList<>();

        int i = 0;

        for (ObjectId itr : questions) {

            Document question = useFromDatabase ?
                    questionRepository.findById(itr) :
                    schoolQuestionRepository.findById(itr);

            if (question == null) {
                i++;
                continue;
            }

            questionsList.add(Document.parse(question.toJson()).append("no", i + 1).append("mark", questionsMark.get(i)));
            i++;
        }

        return questionsList;
    }

    public static String A1(Common db, ObjectId userId, ObjectId quizId) {
        try {
            Document quiz = hasAccess(db, userId, quizId);
            long curr = System.currentTimeMillis();

            if (
                    (quiz.containsKey("end") && quiz.getLong("end") > curr) ||
                            !quiz.containsKey("report_status") ||
                            !quiz.getString("report_status").equals("ready")
            )
                return JSON_NOT_ACCESS;

            Document questionsDoc = quiz.get("questions", Document.class);
            List<ObjectId> questions = (List<ObjectId>) questionsDoc.getOrDefault(
                    "_ids", new ArrayList<ObjectId>()
            );
            List<Double> questionsMark = (List<Double>) questionsDoc.getOrDefault(
                    "marks", new ArrayList<Double>()
            );

            if (questionsMark.size() != questions.size())
                return JSON_NOT_UNKNOWN;

            boolean useFromDatabase = (boolean) quiz.getOrDefault("database", true);
            List<Document> questionsList = createQuizQuestionsList(questions, questionsMark, useFromDatabase);

            List<Binary> questionStats = null;
            if (quiz.containsKey("question_stat")) {
                questionStats = quiz.getList("question_stat", Binary.class);
                if (questionStats.size() != questionsMark.size())
                    questionStats = null;
            }

            JSONArray questionsJSONArr = Utilities.convertList(
                    questionsList, true, true,
                    true, true, false, useFromDatabase
            );

            if (questionStats != null) {
                for (int i = 0; i < questionsJSONArr.length(); i++) {

                    JSONObject jsonObject = questionsJSONArr.getJSONObject(i);

                    byte[] bytes = questionStats.get(i).getData();
                    jsonObject
                            .put("oldCorrect", bytes[1] & 0xff)
                            .put("oldIncorrect", bytes[2] & 0xff)
                            .put("oldWhite", bytes[0] & 0xff);
                }
            }

            return generateSuccessMsg(questionsJSONArr);

        } catch (Exception x) {
            System.out.println(x.getMessage());
            return null;
        }
    }


    public static ByteArrayInputStream getKarnameReportExcel(Common db, boolean isAdmin,
                                                             ObjectId userId, ObjectId quizId) {

        try {
            Document quiz = hasAccess(db, isAdmin ? null : userId, quizId);

            if (
                    !quiz.containsKey("report_status") ||
                            !quiz.containsKey("ranking_list") ||
                            !quiz.getString("report_status").equalsIgnoreCase("ready")
            )
                return null;

            JSONArray jsonArray = new JSONArray();
            ArrayList<ObjectId> userIds = new ArrayList<>();

            for (Document doc : quiz.getList("ranking_list", Document.class))
                userIds.add(doc.getObjectId("_id"));

            ArrayList<Document> studentsInfo = userRepository.findByIds(
                    userIds, true
            );

            List<Document> studentResults = quiz.getList("students", Document.class);

            HashMap<ObjectId, String> stateNames = new HashMap<>();
            int k = 0;

            List<String> header = new ArrayList<>() {
                {
                    add("نام");
                    add("رتبه کل");
                    add("استان");
                    add("شهر");
                    add("مدرسه");
                    add("تراز");
                    add("رتبه در استان");
                    add("رتبه در شهر");
                    add("تعداد کل درست");
                    add("تعداد کل نادرست");
                    add("تعداد کل نزده");
                    add("آمار دروس");
                }
            };

            for (Document doc : quiz.getList("ranking_list", Document.class)) {

                Document studentResult = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                        studentResults, "_id", doc.getObjectId("_id")
                );
                if (studentResult == null)
                    continue;

                Object[] stat = QuizAbstract.decodeFormatGeneral(doc.get("stat", Binary.class).getData());

                JSONObject jsonObject = new JSONObject()
                        .put("نام", studentsInfo.get(k).getString("first_name") + " " + studentsInfo.get(k).getString("last_name"))
                        .put("تراز", stat[0])
                        .put("رتبه در شهر", stat[3])
                        .put("رتبه در استان", stat[2])
                        .put("رتبه کل", stat[1]);

                JSONArray lessonsStats = new JSONArray();

                int totalCorrects = 0;
                int totalInCorrects = 0;
                int totalWhites = 0;

                for (Document lessonStat : studentResult.getList("lessons", Document.class)) {
                    Object[] lessonStats = QuizAbstract.decode(lessonStat.get("stat", Binary.class).getData());
                    lessonsStats.put(
                            new JSONObject()
                                    .put("نام", lessonStat.getString("name"))
                                    .put("تعداد نزده", lessonStats[1])
                                    .put("تعداد درست", lessonStats[2])
                                    .put("تعداد نادرست", lessonStats[3])
                                    .put("درصد", lessonStats[4])
                    );

                    totalCorrects += (int) lessonStats[2];
                    totalInCorrects += (int) lessonStats[3];
                    totalWhites += (int) lessonStats[1];

                }

                jsonObject.put("آمار دروس", lessonsStats);

                if (!studentsInfo.get(k).containsKey("city") ||
                        studentsInfo.get(k).get("city") == null) {
                    jsonObject.put("استان", "نامشخص");
                    jsonObject.put("شهر", "نامشخص");
                } else {

                    ObjectId cityId = studentsInfo.get(k).get("city", Document.class).getObjectId("_id");

                    if (stateNames.containsKey(cityId))
                        jsonObject.put("استان", stateNames.get(cityId));
                    else {
                        Document city = cityRepository.findById(cityId);
                        Document state = stateRepository.findById(city.getObjectId("state_id"));
                        stateNames.put(cityId, state.getString("name"));
                        jsonObject.put("استان", stateNames.get(cityId));
                    }

                    jsonObject.put("شهر", studentsInfo.get(k).get("city", Document.class).getString("name"));
                }

                if (
                        !studentsInfo.get(k).containsKey("school") ||
                                studentsInfo.get(k).get("school") == null
                )
                    jsonObject.put("مدرسه", "آیریسک");
                else
                    jsonObject.put("مدرسه", studentsInfo.get(k).get("school", Document.class).getString("name"));

                jsonObject.put("تعداد کل درست", totalCorrects);
                jsonObject.put("تعداد کل نادرست", totalInCorrects);
                jsonObject.put("تعداد کل نزده", totalWhites);

                jsonArray.put(jsonObject);
                k++;
            }

            return Excel.write2(jsonArray, header);

        } catch (InvalidFieldsException e) {
            return null;
        }

    }

    public static String getKarnameReport(Common db, boolean isAdmin,
                                          ObjectId userId, ObjectId quizId) {

        try {
            Document quiz = hasAccess(db, isAdmin ? null : userId, quizId);

            if (
                    !quiz.containsKey("report_status") ||
                            !quiz.containsKey("ranking_list") ||
                            !quiz.getString("report_status").equalsIgnoreCase("ready")
            )
                return generateErr("زمان رویت نتایج هنوز فرانرسیده است.");

            JSONArray jsonArray = new JSONArray();
            ArrayList<ObjectId> userIds = new ArrayList<>();

            for (Document doc : quiz.getList("ranking_list", Document.class))
                userIds.add(doc.getObjectId("_id"));

            ArrayList<Document> studentsInfo = userRepository.findByIds(
                    userIds, true
            );

            List<Document> studentResults = quiz.getList("students", Document.class);

            HashMap<ObjectId, String> stateNames = new HashMap<>();
            int k = 0;

            for (Document doc : quiz.getList("ranking_list", Document.class)) {

                Document studentResult = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                        studentResults, "_id", doc.getObjectId("_id")
                );
                if (studentResult == null)
                    continue;

                Object[] stat = QuizAbstract.decodeFormatGeneral(doc.get("stat", Binary.class).getData());

                JSONObject jsonObject = new JSONObject()
                        .put("id", doc.getObjectId("_id").toString())
                        .put("name", studentsInfo.get(k).getString("first_name") + " " + studentsInfo.get(k).getString("last_name"))
                        .put("taraz", stat[0])
                        .put("cityRank", stat[3])
                        .put("stateRank", stat[2])
                        .put("rank", stat[1]);

                JSONArray lessonsStats = new JSONArray();

                int totalCorrects = 0;
                int totalInCorrects = 0;
                int totalWhites = 0;

                for (Document lessonStat : studentResult.getList("lessons", Document.class)) {
                    Object[] lessonStats = QuizAbstract.decode(lessonStat.get("stat", Binary.class).getData());
                    lessonsStats.put(
                            new JSONObject()
                                    .put("name", lessonStat.getString("name"))
                                    .put("percent", lessonStats[4])
                                    .put("whites", lessonStats[1])
                                    .put("corrects", lessonStats[2])
                                    .put("inCorrects", lessonStats[3])
                    );

                    totalCorrects += (int) lessonStats[2];
                    totalInCorrects += (int) lessonStats[3];
                    totalWhites += (int) lessonStats[1];

                }

                jsonObject.put("lessonsStats", lessonsStats);

                if (!studentsInfo.get(k).containsKey("city") ||
                        studentsInfo.get(k).get("city") == null) {
                    jsonObject.put("state", "نامشخص");
                    jsonObject.put("city", "نامشخص");
                } else {

                    ObjectId cityId = studentsInfo.get(k).get("city", Document.class).getObjectId("_id");

                    if (stateNames.containsKey(cityId))
                        jsonObject.put("state", stateNames.get(cityId));
                    else {
                        Document city = cityRepository.findById(cityId);
                        Document state = stateRepository.findById(city.getObjectId("state_id"));
                        stateNames.put(cityId, state.getString("name"));
                        jsonObject.put("state", stateNames.get(cityId));
                    }

                    jsonObject.put("city", studentsInfo.get(k).get("city", Document.class).getString("name"));
                }

                if (
                        !studentsInfo.get(k).containsKey("school") ||
                                studentsInfo.get(k).get("school") == null
                )
                    jsonObject.put("school", "آیریسک");
                else
                    jsonObject.put("school", studentsInfo.get(k).get("school", Document.class).getString("name"));

                jsonObject.put("totalCorrects", totalCorrects);
                jsonObject.put("totalInCorrects", totalInCorrects);
                jsonObject.put("totalWhites", totalWhites);

                jsonArray.put(jsonObject);
                k++;
            }

            return generateSuccessMsg(jsonArray);
        } catch (InvalidFieldsException e) {
            return generateErr(e.getMessage());
        }

    }


    @SuppressWarnings("unchecked")
    public static String getAuthorReport(SeparatedQuizRepository db, ObjectId quizId) {

        ImmutableExamMetadata quiz = db.immutableMetadata(quizId);
        ExamReportData report = db.report(quizId, new Document("question_stat", 1).append("report_status", 1));
        if (quiz == null)
            return JSON_NOT_VALID_ID;

        JSONArray data = new JSONArray();
        HashMap<String, ArrayList<Integer>> authorPercents = new HashMap<>();

        List<Object> questionIds = quiz.getQuestions().getIds();
        ArrayList<Document> questions = questionRepository.findByIds(questionIds, true, null);

        if (questions == null)
            return JSON_NOT_UNKNOWN;

        List<Binary> questionStats = null;
        if (report.getQuestionStat() != null) {
            questionStats = (List<Binary>) report.getQuestionStat();

            if (questionStats.size() != questions.size())
                questionStats = null;
        }

        int k = 0;
        for (Document itr : questions) {
            String author = itr.getString("author");
            ArrayList<Integer> tmp;
            if (authorPercents.containsKey(author))
                tmp = authorPercents.get(author);
            else
                tmp = new ArrayList<>();

            if (questionStats != null) {
                byte[] stats = questionStats.get(k).getData();
                int percent = (stats[1] * 100) / (stats[0] + stats[1] + stats[2]);
                tmp.add(percent);
            } else
                tmp.add(0);

            authorPercents.put(author, tmp);
            k++;
        }

        for (String author : authorPercents.keySet()) {

            ArrayList<Integer> allPercent = authorPercents.get(author);

            int sum = 0;
            for (int itr : allPercent) {
                sum += itr;
            }

            data.put(new JSONObject()
                    .put("label", author)
                    .put("count", allPercent.size())
                    .put("avg", sum / allPercent.size())
            );
        }

        return generateSuccessMsg(data);
    }

    @SuppressWarnings("unchecked")
    public static String A1(SeparatedQuizRepository db, ObjectId userId, ObjectId quizId) {
        try {
            ImmutableExamMetadata quiz = hasImmutableMetadataAccess(db, userId, quizId);
            ExamReportData report = db.report(quizId, new Document("question_stat", 1).append("report_status", 1));

            long curr = System.currentTimeMillis();
            if (
                    (quiz.getEnd() != null && quiz.getEnd() > curr) ||
                            report == null ||
                            report.getReportStatus() != ExamReportStatus.READY
            )
                return JSON_NOT_ACCESS;

            List<Object> questionIds = quiz.getQuestions().getIds();
            List<Number> marks = quiz.getQuestions().getMarks();
            if (questionIds == null || marks == null || marks.size() != questionIds.size())
                return JSON_NOT_UNKNOWN;

            List<ObjectId> questions = questionIds.stream().map(ObjectId.class::cast).collect(Collectors.toList());
            List<Double> questionsMark = marks.stream().map(Number::doubleValue).collect(Collectors.toList());
            boolean useFromDatabase = true;
            List<Document> questionsList = createQuizQuestionsList(questions, questionsMark, useFromDatabase);

            List<Binary> questionStats = null;
            if (report.getQuestionStat() != null) {
                questionStats = (List<Binary>) report.getQuestionStat();
                if (questionStats.size() != questionsMark.size())
                    questionStats = null;
            }

            JSONArray questionsJSONArr = Utilities.convertList(
                    questionsList, true, true,
                    true, true, false, useFromDatabase
            );

            if (questionStats != null) {
                for (int i = 0; i < questionsJSONArr.length(); i++) {

                    JSONObject jsonObject = questionsJSONArr.getJSONObject(i);

                    byte[] bytes = questionStats.get(i).getData();
                    jsonObject
                            .put("oldCorrect", bytes[1] & 0xff)
                            .put("oldIncorrect", bytes[2] & 0xff)
                            .put("oldWhite", bytes[0] & 0xff);
                }
            }

            return generateSuccessMsg(questionsJSONArr);
        } catch (Exception x) {
            System.out.println(x.getMessage());
            return null;
        }
    }

    public static ByteArrayInputStream getKarnameReportExcel(SeparatedQuizRepository db, boolean isAdmin,
                                                             ObjectId userId, ObjectId quizId) {

        try {
            hasImmutableMetadataAccess(db, isAdmin ? null : userId, quizId);
            ExamRecord record = db.results(quizId);
            ExamReportData report = record.getReport();

            if (
                    report == null ||
                            report.getRankingList() == null ||
                            report.getReportStatus() != ExamReportStatus.READY
            )
                return null;

            JSONArray jsonArray = new JSONArray();
            ArrayList<ObjectId> userIds = new ArrayList<>();

            for (ExamRanking doc : report.getRankingList())
                userIds.add((ObjectId) doc.getUserId());

            ArrayList<Document> studentsInfo = userRepository.findByIds(
                    userIds, true
            );

            Map<Object, ExamStudent> studentResults = record.studentsById();

            HashMap<ObjectId, String> stateNames = new HashMap<>();
            int k = 0;

            List<String> header = new ArrayList<>() {
                {
                    add("نام");
                    add("رتبه کل");
                    add("استان");
                    add("شهر");
                    add("مدرسه");
                    add("تراز");
                    add("رتبه در استان");
                    add("رتبه در شهر");
                    add("تعداد کل درست");
                    add("تعداد کل نادرست");
                    add("تعداد کل نزده");
                    add("آمار دروس");
                }
            };

            for (ExamRanking doc : report.getRankingList()) {

                ExamStudent student = studentResults.get(doc.getUserId());
                ExamStudentResultData studentResult = student == null ? null : student.getResult();
                if (studentResult == null)
                    continue;

                Object[] stat = QuizAbstract.decodeFormatGeneral(((Binary) doc.getStat()).getData());

                JSONObject jsonObject = new JSONObject()
                        .put("نام", studentsInfo.get(k).getString("first_name") + " " + studentsInfo.get(k).getString("last_name"))
                        .put("تراز", stat[0])
                        .put("رتبه در شهر", stat[3])
                        .put("رتبه در استان", stat[2])
                        .put("رتبه کل", stat[1]);

                JSONArray lessonsStats = new JSONArray();

                int totalCorrects = 0;
                int totalInCorrects = 0;
                int totalWhites = 0;

                for (ExamStatistics lessonStat : studentResult.getLessons() == null ? Collections.<ExamStatistics>emptyList() : studentResult.getLessons()) {
                    Object[] lessonStats = QuizAbstract.decode(((Binary) lessonStat.getStat()).getData());
                    lessonsStats.put(
                            new JSONObject()
                                    .put("نام", lessonStat.getName())
                                    .put("تعداد نزده", lessonStats[1])
                                    .put("تعداد درست", lessonStats[2])
                                    .put("تعداد نادرست", lessonStats[3])
                                    .put("درصد", lessonStats[4])
                    );

                    totalCorrects += (int) lessonStats[2];
                    totalInCorrects += (int) lessonStats[3];
                    totalWhites += (int) lessonStats[1];

                }

                jsonObject.put("آمار دروس", lessonsStats);

                if (!studentsInfo.get(k).containsKey("city") ||
                        studentsInfo.get(k).get("city") == null) {
                    jsonObject.put("استان", "نامشخص");
                    jsonObject.put("شهر", "نامشخص");
                } else {

                    ObjectId cityId = studentsInfo.get(k).get("city", Document.class).getObjectId("_id");

                    if (stateNames.containsKey(cityId))
                        jsonObject.put("استان", stateNames.get(cityId));
                    else {
                        Document city = cityRepository.findById(cityId);
                        Document state = stateRepository.findById(city.getObjectId("state_id"));
                        stateNames.put(cityId, state.getString("name"));
                        jsonObject.put("استان", stateNames.get(cityId));
                    }

                    jsonObject.put("شهر", studentsInfo.get(k).get("city", Document.class).getString("name"));
                }

                if (
                        !studentsInfo.get(k).containsKey("school") ||
                                studentsInfo.get(k).get("school") == null
                )
                    jsonObject.put("مدرسه", "آیریسک");
                else
                    jsonObject.put("مدرسه", studentsInfo.get(k).get("school", Document.class).getString("name"));

                jsonObject.put("تعداد کل درست", totalCorrects);
                jsonObject.put("تعداد کل نادرست", totalInCorrects);
                jsonObject.put("تعداد کل نزده", totalWhites);

                jsonArray.put(jsonObject);
                k++;
            }

            return Excel.write2(jsonArray, header);

        } catch (InvalidFieldsException e) {
            return null;
        }

    }

    public static String getKarnameReport(SeparatedQuizRepository db, boolean isAdmin,
                                          ObjectId userId, ObjectId quizId) {

        try {
            hasImmutableMetadataAccess(db, isAdmin ? null : userId, quizId);
            ExamRecord record = db.results(quizId);
            ExamReportData report = record.getReport();

            if (
                    report == null ||
                            report.getRankingList() == null ||
                            report.getReportStatus() != ExamReportStatus.READY
            )
                return generateErr("زمان رویت نتایج هنوز فرانرسیده است.");

            JSONArray jsonArray = new JSONArray();
            ArrayList<ObjectId> userIds = new ArrayList<>();

            for (ExamRanking doc : report.getRankingList())
                userIds.add((ObjectId) doc.getUserId());

            ArrayList<Document> studentsInfo = userRepository.findByIds(
                    userIds, true
            );

            Map<Object, ExamStudent> studentResults = record.studentsById();

            HashMap<ObjectId, String> stateNames = new HashMap<>();
            int k = 0;

            for (ExamRanking doc : report.getRankingList()) {

                ExamStudent student = studentResults.get(doc.getUserId());
                ExamStudentResultData studentResult = student == null ? null : student.getResult();
                if (studentResult == null)
                    continue;

                Object[] stat = QuizAbstract.decodeFormatGeneral(((Binary) doc.getStat()).getData());

                JSONObject jsonObject = new JSONObject()
                        .put("id", doc.getUserId().toString())
                        .put("name", studentsInfo.get(k).getString("first_name") + " " + studentsInfo.get(k).getString("last_name"))
                        .put("taraz", stat[0])
                        .put("cityRank", stat[3])
                        .put("stateRank", stat[2])
                        .put("rank", stat[1]);

                JSONArray lessonsStats = new JSONArray();

                int totalCorrects = 0;
                int totalInCorrects = 0;
                int totalWhites = 0;

                for (ExamStatistics lessonStat : studentResult.getLessons() == null ? Collections.<ExamStatistics>emptyList() : studentResult.getLessons()) {
                    Object[] lessonStats = QuizAbstract.decode(((Binary) lessonStat.getStat()).getData());
                    lessonsStats.put(
                            new JSONObject()
                                    .put("name", lessonStat.getName())
                                    .put("percent", lessonStats[4])
                                    .put("whites", lessonStats[1])
                                    .put("corrects", lessonStats[2])
                                    .put("inCorrects", lessonStats[3])
                    );

                    totalCorrects += (int) lessonStats[2];
                    totalInCorrects += (int) lessonStats[3];
                    totalWhites += (int) lessonStats[1];

                }

                jsonObject.put("lessonsStats", lessonsStats);

                if (!studentsInfo.get(k).containsKey("city") ||
                        studentsInfo.get(k).get("city") == null) {
                    jsonObject.put("state", "نامشخص");
                    jsonObject.put("city", "نامشخص");
                } else {

                    ObjectId cityId = studentsInfo.get(k).get("city", Document.class).getObjectId("_id");

                    if (stateNames.containsKey(cityId))
                        jsonObject.put("state", stateNames.get(cityId));
                    else {
                        Document city = cityRepository.findById(cityId);
                        Document state = stateRepository.findById(city.getObjectId("state_id"));
                        stateNames.put(cityId, state.getString("name"));
                        jsonObject.put("state", stateNames.get(cityId));
                    }

                    jsonObject.put("city", studentsInfo.get(k).get("city", Document.class).getString("name"));
                }

                if (
                        !studentsInfo.get(k).containsKey("school") ||
                                studentsInfo.get(k).get("school") == null
                )
                    jsonObject.put("school", "آیریسک");
                else
                    jsonObject.put("school", studentsInfo.get(k).get("school", Document.class).getString("name"));

                jsonObject.put("totalCorrects", totalCorrects);
                jsonObject.put("totalInCorrects", totalInCorrects);
                jsonObject.put("totalWhites", totalWhites);

                jsonArray.put(jsonObject);
                k++;
            }

            return generateSuccessMsg(jsonArray);
        } catch (InvalidFieldsException e) {
            return generateErr(e.getMessage());
        }

    }

    public static String getParticipantReport(SeparatedQuizRepository db, ObjectId quizId, Document user) {
        ExamRecord record = db.attempts(quizId);
        if (record == null) return JSON_NOT_VALID_ID;
        ArrayList<ObjectId> ids = new ArrayList<>();
        Map<Object, ExamStudent> students = record.studentsById();
        for (ExamStudent student : record.getStudents()) ids.add((ObjectId) student.getId());
        ArrayList<Document> profiles = filterStudentsWithAccess(ids, user);
        if (profiles == null || profiles.isEmpty()) return JSON_NOT_ACCESS;
        JSONArray rows = new JSONArray();
        for (Document profile : profiles) {
            ExamStudent student = students.get(profile.get("_id"));
            if (student == null) continue;
            rows.put(new JSONObject().put("id", student.getId()).put("name", profile.getString("first_name") + " " + profile.getString("last_name"))
                    .put("startAt", student.getAttempt().getStartAt() == null ? "" : getSolarDate(student.getAttempt().getStartAt()))
                    .put("finishAt", student.getAttempt().getFinishAt() == null ? "" : getSolarDate(student.getAttempt().getFinishAt())));
        }
        return generateSuccessMsg(rows);
    }
}
