package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONObject;

final class TotalValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        return calculate(answers);
    }

    static JSONObject calculate(int[] answers) {
        int total = 0;
        for (int answer : answers) total += answer - 1;
        return new JSONObject()
            .put("dimensions", new JSONObject())
            .put("preview", true)
            .put("total", total);
    }
}
