package irysc.gachesefid.Dto.Quiz;

import irysc.gachesefid.Controllers.Quiz.QuizAbstract;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.Document;
import org.bson.types.Binary;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.DecimalFormat;
import java.util.*;
import static irysc.gachesefid.Utility.Utility.simpleFillJSONWithUser;

public final class ExamReportResponses {
    private ExamReportResponses() { }

    private static Map<Object, ExamStatistics> index(List<ExamStatistics> statistics) {
        Map<Object, ExamStatistics> index = new HashMap<>();
        for (ExamStatistics item : statistics) index.putIfAbsent(item.getId(), item);
        return index;
    }

    public static JSONObject student(ExamMetadata quiz, ExamStudentResultData student, ExamGeneralStatistics generalStats,
                                     ExamRanking studentGeneralStat, Document studentDoc, Document config, int totalQuizzes) {
            DecimalFormat df_obj = new DecimalFormat("#.##");

            JSONObject data = new JSONObject();
            JSONArray lessons = new JSONArray();



            Map<Object, ExamStatistics> subjectsGeneralStats = index(generalStats.getSubjects());
            Map<Object, ExamStatistics> lessonsGeneralStats = index(generalStats.getLessons());

            int totalCorrect = 0;
            boolean isTashrihi = quiz.getMode() == KindQuiz.TASHRIHI;

            for (ExamStatistics doc : student.getLessons()) {

                ExamStatistics generalStat = lessonsGeneralStats.get(doc.getId());

                Object[] stats = isTashrihi ?
                        QuizAbstract.decodeTashrihi(((Binary) doc.getStat()).getData()) :
                        QuizAbstract.decode(((Binary) doc.getStat()).getData());

                JSONObject jsonObject;

                if (isTashrihi) {
                    jsonObject = new JSONObject()
                            .put("name", doc.getName())
                            .put("taraz", stats[0])
                            .put("percent", stats[1])
                            .put("countryRank", stats[2])
                            .put("stateRank", stats[3])
                            .put("cityRank", stats[4])
                            .put("schoolRank", stats[5])
                            .put("mark", stats[6])
                            .put("totalMark", stats[7])
                            .put("total", stats[8])
                            .put("avg", df_obj.format(generalStat.getAvg()))
                            .put("max", df_obj.format(generalStat.getMax()))
                            .put("min", df_obj.format(generalStat.getMin()));

                } else {
                    totalCorrect += (int) stats[2];

                    jsonObject = new JSONObject()
                            .put("name", doc.getName())
                            .put("taraz", stats[0])
                            .put("whites", stats[1])
                            .put("corrects", stats[2])
                            .put("incorrects", stats[3])
                            .put("total", (int) stats[1] + (int) stats[2] + (int) stats[3])
                            .put("percent", stats[4])
                            .put("countryRank", stats[5])
                            .put("stateRank", stats[6])
                            .put("cityRank", stats[7])
                            .put("schoolRank", stats[8])
                            .put("avg", df_obj.format(generalStat.getAvg()))
                            .put("max", df_obj.format(generalStat.getMax()))
                            .put("min", df_obj.format(generalStat.getMin()));
                }

                lessons.put(jsonObject);
            }

            JSONArray subjects = new JSONArray();
            for (ExamStatistics doc : student.getSubjects()) {

                ExamStatistics generalStat = subjectsGeneralStats.get(doc.getId());

                Object[] stats = isTashrihi ?
                        QuizAbstract.decodeTashrihi(((Binary) doc.getStat()).getData()) :
                        QuizAbstract.decode(((Binary) doc.getStat()).getData());

                JSONObject jsonObject;

                if (isTashrihi) {
                    jsonObject = new JSONObject()
                            .put("name", doc.getName())
                            .put("taraz", stats[0])
                            .put("percent", stats[1])
                            .put("countryRank", stats[2])
                            .put("stateRank", stats[3])
                            .put("cityRank", stats[4])
                            .put("schoolRank", stats[5])
                            .put("mark", stats[6])
                            .put("totalMark", stats[7])
                            .put("total", stats[8])
                            .put("avg", df_obj.format(generalStat.getAvg()))
                            .put("max", df_obj.format(generalStat.getMax()))
                            .put("min", df_obj.format(generalStat.getMin()));
                } else {
                    jsonObject = new JSONObject()
                            .put("name", doc.getName())
                            .put("taraz", stats[0])
                            .put("whites", stats[1])
                            .put("corrects", stats[2])
                            .put("incorrects", stats[3])
                            .put("percent", stats[4])
                            .put("countryRank", stats[5])
                            .put("stateRank", stats[6])
                            .put("cityRank", stats[7])
                            .put("schoolRank", stats[8])
                            .put("total", (int) stats[1] + (int) stats[2] + (int) stats[3])
                            .put("avg", df_obj.format(generalStat.getAvg()))
                            .put("max", df_obj.format(generalStat.getMax()))
                            .put("min", df_obj.format(generalStat.getMin()));
                }

                subjects.put(jsonObject);
            }

            data.put("lessons", lessons);
            data.put("subjects", subjects);
            data.put("totalCorrects", totalCorrect);
            data.put("totalQuizzes", totalQuizzes);

            Object[] stat = QuizAbstract.decodeFormatGeneral(
                    ((Binary) studentGeneralStat.getStat()).getData()
            );

            JSONObject jsonObject = new JSONObject()
                    .put("taraz", stat[0])
                    .put("cityRank", stat[3])
                    .put("stateRank", stat[2])
                    .put("countryRank", stat[1]);

            data.put("rank", jsonObject);
            data.put("quizName", quiz.getTitle());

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

            simpleFillJSONWithUser(data, studentDoc);

            return data;
    }
}
