package irysc.gachesefid.Service.psychology.validation;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

final class PointsRuleValidator implements PsychologyExamValidator {

    static final List<String> DEFAULT_COMPONENT_KEYS = List.of("L", "E", "P", "N");

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONObject result = calculate(exam, answers, DEFAULT_COMPONENT_KEYS);
        result.remove("total");
        return result;
    }

    static JSONObject calculate(JSONObject exam, int[] answers, List<String> componentKeys) {
        JSONObject rules = exam.getJSONObject("rules");
        JSONArray names = rules.getJSONArray("names");
        JSONArray questions = exam.getJSONArray("questions");
        int[] sums = new int[names.length()];
        int total = 0;
        for (int i = 0; i < answers.length; i++) {
            JSONObject point = rules
                .getJSONObject("points")
                .getJSONObject(questions.getJSONObject(i).getString("id"))
                .getJSONObject(String.valueOf(answers[i]));
            total += point.optInt("mark");
            for (int j = 0; j < sums.length; j++) sums[j] += point.has("marks")
                ? point.getJSONArray("marks").getInt(j)
                : point.getInt(componentKeys.get(j));
        }
        JSONObject dimensions = new JSONObject();
        for (int j = 0; j < sums.length; j++) {
            int value = sums[j];
            if (rules.has("normalization")) value = rules.getJSONArray("normalization").getJSONArray(value).getInt(j);
            dimensions.put(names.getString(j), value);
        }
        return new JSONObject()
            .put("total", total)
            .put("dimensions", dimensions)
            .put("preview", true);
    }
}
