package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.Service.Quiz.QuizEnrollmentService;
import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.Models.AllKindQuiz;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import static irysc.gachesefid.Main.GachesefidApplication.openQuizRepository;
import static irysc.gachesefid.Utility.StaticValues.STATICS_SERVER;

public class OpenQuiz extends QuizAbstract {

    @Override
    public List<Document> registry(ObjectId studentId, String phone,
                                   String mail, List<ObjectId> quizIds, int paid,
                                   ObjectId transactionId, String stdName
    ) {
        return QuizEnrollmentService.registry(openQuizRepository, null, studentId, mail, quizIds, paid, transactionId, stdName);
    }

    @Override
    void quit(Document student, Document quiz) {

    }

    @Override
    public JSONObject convertDocToJSON(Document quiz, boolean isDigest, boolean isAdmin, boolean afterBuy, boolean isDescNeeded) {

        JSONObject jsonObject = new JSONObject()
                .put("title", quiz.getString("title"))
                .put("mode", quiz.getOrDefault("mode", "regular").toString())
                .put("generalMode", AllKindQuiz.OPEN.getName())
                .put("tags", quiz.getList("tags", String.class))
                .put("rate", quiz.getOrDefault("rate", 5))
                .put("visibility", quiz.getBoolean("visibility"))
                .put("reportStatus", quiz.getOrDefault("report_status", "not_ready"))
                .put("id", quiz.getObjectId("_id").toString());

        int questionsCount = 0;
        try {
            questionsCount = quiz.get("questions", Document.class)
                    .getList("_ids", ObjectId.class).size();
        } catch (Exception ignore) {
        }

        jsonObject.put("duration", calcLen(quiz))
                .put("questionsCount", questionsCount);

        if (afterBuy)
            jsonObject
                    .put("status", "inProgress");
        else
            jsonObject.put("price", quiz.get("price"));

        if (isAdmin) {
            jsonObject
                    .put("studentsCount", quiz.getInteger("registered"))
                    .put("priority", quiz.getInteger("priority"));
        }

        if(!isDigest || isDescNeeded)
            jsonObject
                    .put("description", quiz.getOrDefault("description", ""));

        if (!isDigest && isAdmin) {

            JSONArray attaches = new JSONArray();
            if(quiz.containsKey("attaches")) {
                for (String attach : quiz.getList("attaches", String.class))
                    attaches.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + attach);
            }

            jsonObject.put("lenMode", quiz.containsKey("duration") ? "custom" : "question");
            if(quiz.containsKey("duration"))
                jsonObject.put("len", quiz.getInteger("duration"));

            jsonObject.put("minusMark", quiz.getOrDefault("minus_mark", false));

            jsonObject.put("descBefore", quiz.getOrDefault("desc", ""));
            jsonObject.put("descAfter", quiz.getOrDefault("desc_after", ""));
            jsonObject.put("attaches", attaches);
        }

        return jsonObject;

    }

}
