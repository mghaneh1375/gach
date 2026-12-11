package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONObject;

final class LassiValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        return PointsRuleValidator.calculate(exam, answers, PointsRuleValidator.DEFAULT_COMPONENT_KEYS);
    }
}
