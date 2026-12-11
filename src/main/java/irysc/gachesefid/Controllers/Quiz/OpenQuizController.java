package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Dto.Quiz.ExamResponses;
import irysc.gachesefid.entity.quiz.separated.ExamSummary;
import irysc.gachesefid.entity.quiz.separated.ExamQuestions;
import irysc.gachesefid.entity.quiz.separated.ExamMetadata;
import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Controllers.Quiz.Utility.checkFields;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;

import com.mongodb.client.model.Sorts;
import irysc.gachesefid.Exception.InvalidFieldsException;
import java.util.*;
import java.util.regex.Pattern;

import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

public class OpenQuizController {

    private static final String[] mandatoryFields = {
            "price", "priority"
    };

    private static final String[] forbiddenFields = {
            "startRegistry", "start",
            "end", "launchMode", "showResultsAfterCorrection",
            "topStudentsGiftCoin", "topStudentsGiftMoney",
            "topStudentsCount", "paperTheme", "database",
            "maxTeams", "perTeam", "maxTry", "shouldComplete",
    };

    private static final String[] forbiddenTransferFields = {
            "start_registry", "start", "_id",
            "end", "end_registry", "show_results_after_correction", "launch_mode",
            "show_results_after_correction_not_login_users",
            "permute", "visibility", "back_en", "mysql_id", "created_by",
            "created_at", "top_students_count", "students", "registered",
            "ranking_list", "report_status", "general_stat", "question_stat",
            "isRegistrable", "isUploadable", "kind",
            "is_registrable", "is_uploadable",
    };

    private static final String[] forbiddenCopyFields = {
            "rate", "rate_count", "removed_questions",
            "questions", "last_build_at", "last_finished_at",
            "title",
    };

    public static String create(ObjectId userId, JSONObject jsonObject) {
        try {
            checkFields(mandatoryFields, forbiddenFields, jsonObject);
            ExamMetadata metadata = QuizController.createMetadata(userId, jsonObject);
            openQuizRepository.create(metadata);
            return generateSuccessMsg("quiz", ExamResponses.quiz(metadata, AllKindQuiz.OPEN, null, false, true, false, false));

        } catch (InvalidFieldsException e) {
            return irysc.gachesefid.Utility.Utility.generateErr(e.getMessage());
        }
    }

    public static String createFromIRYSCQuiz(ObjectId quizId) {
        ImmutableExamMetadata quiz = iryscQuizRepository.immutableMetadata(quizId);
        if (quiz == null) return JSON_NOT_VALID_ID;
        ExamMetadata copied = quiz.mutableCopy();
        for (String key : forbiddenTransferFields) copied.unset(key);
        copied.unset("report_version");
        copied.setCreatedAt(System.currentTimeMillis());
        copied.setRegistered(0);
        copied.setVisibility(true);
        openQuizRepository.create(copied);
        return JSON_OK;
    }

    public static String copy(ObjectId userId, ObjectId quizId, JSONObject data) {
        ImmutableExamMetadata quiz = openQuizRepository.immutableMetadata(quizId);
        if (quiz == null) return JSON_NOT_VALID_ID;
        ExamMetadata copied = quiz.mutableCopy();
        for (String key : forbiddenTransferFields) copied.unset(key);
        for (String key : forbiddenCopyFields) copied.unset(key);
        copied.unset("report_version");
        copied.setCreatedAt(System.currentTimeMillis());
        copied.setRegistered(0);
        copied.setQuestions(new ExamQuestions());
        copied.setTitle(data.getString("title"));
        copied.setCreatedBy(userId);
        if (data.has("description")) copied.setDescription(data.getString("description"));
        copied.setVisibility(true);
        openQuizRepository.create(copied);
        return JSON_OK;
    }

    public static String getAllForAdmin(String tag, Integer pageIndex, Integer pageSize, String key) {
        List<Bson> filters = new ArrayList<>();
        filters.add(exists("_id"));
        if(tag != null) {
            filters.add(regex("tag", Pattern.compile(Pattern.quote(tag), Pattern.CASE_INSENSITIVE)));
        }
        if(key != null) {
            filters.add(regex("title", Pattern.compile(Pattern.quote(key), Pattern.CASE_INSENSITIVE)));
        }

        List<ExamSummary> quizzes = openQuizRepository.summaries(and(filters), QUIZ_DIGEST, Sorts.ascending("created_at"),
                pageIndex != null && pageSize != null ? (pageIndex - 1) * pageSize : 0,
                pageIndex != null && pageSize != null ? pageSize : 0);
        JSONArray jsonArray = new JSONArray();
        quizzes.forEach(summary -> jsonArray.put(ExamResponses.quiz(summary.getMetadata(), AllKindQuiz.OPEN,
                summary.getReportStatus(), true, true, false, false)));
        return generateSuccessMsg(
            new JSONObject()
                .put("items", jsonArray)
                .put("tags", new JSONArray(openQuizRepository.tags()))
        );
    }
}
