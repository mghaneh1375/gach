package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONArray;
import org.json.JSONObject;

final class NeoValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONArray questions = exam.getJSONArray("questions");
        JSONObject dimensions = new JSONObject();
        JSONObject rules = exam.getJSONObject("rules");
        JSONArray marks = rules.getJSONArray("marks");
        for (int i = 0; i < answers.length; i++) for (int j = 0; j < marks.length(); j++) {
            JSONArray r = marks.getJSONArray(j);
            if (
                r.getInt(1) == Integer.parseInt(questions.getJSONObject(i).getString("id")) && r.getInt(3) == answers[i]
            ) {
                String name = rules.getJSONObject("factors").getString(String.valueOf(r.getInt(2)));
                dimensions.put(name, dimensions.optInt(name) + r.getInt(4));
            }
        }
        return new JSONObject()
            .put("dimensions", dimensions)
            .put("preview", true);
    }
}
