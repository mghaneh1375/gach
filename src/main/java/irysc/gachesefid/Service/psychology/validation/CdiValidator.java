package irysc.gachesefid.Service.psychology.validation;

import java.util.List;
import org.json.JSONObject;

final class CdiValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        return PointsRuleValidator.calculate(
            exam,
            answers,
            List.of("kholgh", "poch", "bein", "lezat", "ezat")
        );
    }
}
