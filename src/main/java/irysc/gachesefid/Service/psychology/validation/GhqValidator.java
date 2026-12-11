package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONObject;

final class GhqValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONObject result = TotalValidator.calculate(answers);
        JSONObject dimensions = result.getJSONObject("dimensions");
        String[] names = { "نشانه‌های جسمانی", "اضطراب و خواب", "کارکرد اجتماعی", "نشانه‌های افسردگی" };
        for (int i = 0; i < answers.length; i++) {
            String name = names[i / 7];
            dimensions.put(name, dimensions.optInt(name) + answers[i] - 1);
        }
        return result;
    }
}
