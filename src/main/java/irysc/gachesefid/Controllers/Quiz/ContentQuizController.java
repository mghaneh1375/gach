package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Models.AllKindQuiz;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.*;

public class ContentQuizController extends QuizAbstract {

    // endRegistry consider as optional field

    // topStudentsGiftCoin or topStudentsGiftMoney or topStudentsCount
    // are optional and can inherit from config
//"duration",

    private final static String[] mandatoryFields = {"title"};

    private final static String[] forbiddenFields = {
            "paperTheme", "database", "startRegistry", "start", "price",
            "end", "launchMode", "showResultsAfterCorrection", "ranking",
            "showResultsAfterCorrectionNotLoginUsers", "capacity",
            "topStudentsGiftCoin", "topStudentsGiftMoney", "topStudentsCount",
            "showResultsAfterCorrectionNotLoginUsers", "permute", "backEn"
    };

    public static String create(ObjectId userId, JSONObject jsonObject) {

        try {

            Utility.checkFields(mandatoryFields, forbiddenFields, jsonObject);
            jsonObject.put("mode", "regular");
            Document newDoc = QuizController.store(userId, jsonObject, "irysc");
            contentQuizRepository.insertOne(newDoc);

            return irysc.gachesefid.Utility.Utility.generateSuccessMsg(
                    "quiz", new ContentQuizController()
                            .convertDocToJSON(newDoc, false, true,
                                    false, false
                            )
            );

        } catch (InvalidFieldsException e) {
            return irysc.gachesefid.Utility.Utility.generateErr(
                    e.getMessage()
            );
        }

    }



    @Override
    JSONObject convertDocToJSON(Document quiz, boolean isDigest,
                                boolean isAdmin, boolean afterBuy, boolean isDescNeeded) {

        JSONObject jsonObject = new JSONObject()
                .put("title", quiz.getString("title"))
                .put("generalMode", AllKindQuiz.CONTENT.getName())
                .put("mode", quiz.getOrDefault("mode", "regular").toString())
                .put("tags", quiz.getList("tags", String.class))
                .put("id", quiz.getObjectId("_id").toString());

        int questionsCount = 0;
        try {
            questionsCount = quiz.get("questions", Document.class)
                    .getList("_ids", ObjectId.class).size();
        } catch (Exception ignore) {
        }

//        if (afterBuy) {
//            long curr = System.currentTimeMillis();

//            if (quiz.getLong("end") < curr) {
//                boolean canSeeResult = quiz.getBoolean("show_results_after_correction") &&
//                        quiz.containsKey("report_status") &&
//                        quiz.getString("report_status").equalsIgnoreCase("ready");
//
//                if(canSeeResult)
//                    jsonObject.put("status", "finished")
//                            .put("questionsCount", questionsCount);
//                else
//                    jsonObject.put("status", "waitForResult")
//                            .put("questionsCount", questionsCount);
//            }
//            else if (quiz.getLong("start") <= curr &&
//                    quiz.getLong("end") > curr
//            ) {
//                jsonObject
//                        .put("status", "inProgress")
//                        .put("duration", calcLen(quiz))
//                        .put("questionsCount", questionsCount);
//            }
//            else
//                jsonObject.put("status", "notStart");
//
//        }

        if (isAdmin) {
            jsonObject
                    .put("studentsCount", quiz.getInteger("registered"))
                    .put("questionsCount", questionsCount);
        }

        if(!isDigest || isDescNeeded)
            jsonObject
                    .put("description", quiz.getOrDefault("description", ""));

        if (!isDigest) {

            if(isAdmin) {
                JSONArray attaches = new JSONArray();
                if(quiz.containsKey("attaches")) {
                    for (String attach : quiz.getList("attaches", String.class))
                        attaches.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + attach);
                }

                jsonObject.put("lenMode", quiz.containsKey("duration") ? "custom" : "question");
                if(quiz.containsKey("duration"))
                    jsonObject.put("len", quiz.getInteger("duration"));

                jsonObject.put("minusMark", quiz.getOrDefault("minus_mark", false));
                jsonObject.put("backEn", quiz.getOrDefault("back_en", false));
                jsonObject.put("permute", quiz.getOrDefault("permute", false));

                jsonObject.put("descBefore", quiz.getOrDefault("desc", ""));
                jsonObject.put("descAfter", quiz.getOrDefault("desc_after", ""));
                jsonObject.put("attaches", attaches);
            }
        }

        return jsonObject;
    }

    @Override
    public List<Document> registry(ObjectId studentId, String phone,
                                   String mail, List<ObjectId> quizIds,
                                   int paid, ObjectId transactionId, String stdName
    ) {
        return null;
    }

    @Override
    void quit(Document student, Document quiz) {

        List<Document> students = quiz.getList("students", Document.class);
        int idx = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyValIdx(
                students, "_id", student.getObjectId("_id")
        );

        if (idx == -1)
            return;

        students.remove(idx);

        // todo: send notif
    }
}
