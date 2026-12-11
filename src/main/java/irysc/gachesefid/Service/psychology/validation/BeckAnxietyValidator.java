package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONObject;

final class BeckAnxietyValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONObject result = TotalValidator.calculate(answers);
        return result;
    }
}
