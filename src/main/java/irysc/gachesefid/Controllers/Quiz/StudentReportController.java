package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.entity.quiz.separated.ExamReportStatus;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_VALID_ID;

import java.util.function.Function;

import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Dto.Quiz.ExamResponses;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.entity.quiz.separated.ExamReportData;
import irysc.gachesefid.entity.quiz.separated.ExamRecord;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;

import static irysc.gachesefid.Controllers.Quiz.Utility.hasProtectedAccess;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Main.GachesefidApplication.stateRepository;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_ACCESS;
import static irysc.gachesefid.Utility.Utility.generateErr;
import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;

import irysc.gachesefid.DB.Common;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Models.KindQuiz;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

public class StudentReportController {


    public static String getRanking(SeparatedQuizRepository repository, boolean isAdmin, ObjectId userId, ObjectId quizId) {
        ImmutableExamMetadata metadata = repository.immutableMetadata(quizId);
        if (metadata == null) return JSON_NOT_VALID_ID;
        if (!isAdmin) {
            if (!Boolean.TRUE.equals(metadata.getVisibility())) {
                return JSON_NOT_ACCESS;
            }
            if (Boolean.FALSE.equals(metadata.getShowResultsAfterCorrection())) {
                return generateErr("زمان رویت نتایج آزمون هنوز فرا نرسیده است.");
            }
            ExamRecord record = repository.attempt(quizId, userId);
            if (record.getStudents().isEmpty()) {
                return JSON_NOT_ACCESS;
            }
            Long start = record.getStudents().get(0).getAttempt().getStartAt();
            if (start == null || ExamResponses.duration(metadata) - (System.currentTimeMillis() - start) / 1000 > 0)
                return generateErr("هنوز زمان مشاهده نتایج فرا نرسیده است.");
        }

        Document fields = new Document("ranking_list", new Document("$slice", 5))
                .append("report_status", 1)
                .append("last_build_at", 1)
                .append("last_finished_at", 1);

        ExamReportData report = repository.report(quizId, fields);
        if (report.getRankingList() == null ||
                report.getReportStatus() != ExamReportStatus.READY
        ) {
            return generateErr("زمان رویت نتایج آزمون هنوز فرا نرسیده است.");
        }

        if (!isAdmin &&
                repository.type() == AllKindQuiz.OPEN && (
                report.getLastBuildAt() == null || (
                        report.getLastFinishedAt() != null &&
                                report.getLastBuildAt() < report.getLastFinishedAt()
                )
        )) {
            String rebuilt = QuizController.createTaraz(repository, null, quizId);
            if ("nok".equals(new JSONObject(rebuilt).optString("status"))) {
                return rebuilt;
            }

            report = repository.report(quizId, fields);
        }

        boolean tashrihi = metadata.getMode() == KindQuiz.TASHRIHI;
        double totalMark = tashrihi &&
                metadata.getQuestions() != null &&
                metadata.getQuestions().getMarks() != null
                ? metadata.getQuestions().getMarks().stream().mapToDouble(Number::doubleValue).sum()
                : 0;

        return ranking(report.getRankingList(), rank -> (ObjectId) rank.getUserId(), rank -> ((Binary) rank.getStat()).getData(), tashrihi, totalMark);
    }

    public static String getRanking(
            Common db, boolean isAdmin,
            ObjectId userId, ObjectId quizId
    ) {
        try {
            Document quiz = hasProtectedAccess(db, isAdmin ? null : userId, quizId);

            if (
                    !quiz.containsKey("report_status") ||
                            !quiz.containsKey("ranking_list") ||
                            !quiz.getString("report_status").equalsIgnoreCase("ready")
            )
                return generateErr("زمان رویت نتایج آزمون هنوز فرا نرسیده است.");

            if (!isAdmin &&
                    !((boolean) quiz.getOrDefault("show_results_after_correction", true)))
                return generateErr("زمان رویت نتایج آزمون هنوز فرا نرسیده است.");

            double totalQuizMark = 0;
            if (quiz.getOrDefault("mode", "regular").toString().equalsIgnoreCase(KindQuiz.TASHRIHI.getName())) {
                List<Double> marks = quiz.get("questions", Document.class).getList("marks", Double.class);

                for (Double mark : marks)
                    totalQuizMark += mark;
            }

            return ranking(quiz.getList("ranking_list", Document.class), row -> row.getObjectId("_id"),
                    row -> row.get("stat", Binary.class).getData(), "tashrihi".equals(quiz.getString("mode")), totalQuizMark);
        } catch (InvalidFieldsException e) {
            return JSON_NOT_ACCESS;
        }
    }

    private static <T> String ranking(List<T> ranks, Function<T, ObjectId> identity, Function<T, byte[]> statistics, boolean tashrihi, double totalMark) {
        List<T> rankings = ranks.subList(0, Math.min(5, ranks.size()));
        JSONArray jsonArray = new JSONArray();

        ArrayList<ObjectId> userIds = new ArrayList<>();

        for (T doc : rankings)
            userIds.add(identity.apply(doc));

        ArrayList<Document> studentsInfo = userRepository.findByIds(
                userIds, true
        );

        HashMap<ObjectId, String> stateNames = new HashMap<>();
        int k = 0;
        int counter = 0;

        for (T doc : rankings) {
            if (counter >= 5)
                break;

            Object[] stat = tashrihi ?
                    QuizAbstract.decodeFormatGeneralTashrihi(statistics.apply(doc))
                    : QuizAbstract.decodeFormatGeneral(statistics.apply(doc));

            JSONObject jsonObject = new JSONObject()
                    .put("id", identity.apply(doc).toString())
                    .put("name", studentsInfo.get(k).getString("first_name") + " " + studentsInfo.get(k).getString("last_name"))
                    .put("taraz", stat[0])
                    .put("cityRank", stat[3])
                    .put("stateRank", stat[2])
                    .put("rank", stat[1]);

            if (tashrihi) {
                jsonObject.put("mark", stat[4]);
                jsonObject.put("totalMark", totalMark);
            }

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

            jsonArray.put(jsonObject);
            k++;
            counter++;
        }

        return generateSuccessMsg(jsonArray
        );
    }

}
