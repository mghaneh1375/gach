package irysc.gachesefid.Service.psychology.validation;

import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class RavenValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        if (age == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "سن شرکت‌کننده را وارد کنید");
        JSONObject rules = exam.getJSONObject("rules");
        Map<String, Integer> keys = new HashMap<>();
        JSONArray keyRows = rules.getJSONArray("keys");
        for (int i = 0; i < keyRows.length(); i++) {
            JSONArray row = keyRows.getJSONArray(i);
            keys.put(String.valueOf(row.getInt(0)), row.getInt(1));
        }
        JSONArray questions = exam.getJSONArray("questions");
        int correct = 0,
            scored = 0,
            practice = 0;
        for (int i = 0; i < answers.length; i++) {
            JSONObject question = questions.getJSONObject(i);
            if (question.optBoolean("practice", false)) {
                practice++;
                continue;
            }
            scored++;
            if (answers[i] == keys.get(question.getString("id"))) correct++;
        }
        int iq = rules.getJSONObject("norms").getJSONArray(String.valueOf(age)).getInt(correct);
        return new JSONObject()
            .put("total", correct)
            .put("scoredQuestionCount", scored)
            .put("practiceQuestionCount", practice)
            .put("age", age)
            .put("dimensions", new JSONObject().put("هوش‌بهر", iq))
            .put("preview", true);
    }
}
