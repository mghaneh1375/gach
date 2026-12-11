package irysc.gachesefid.Service.psychology.validation;

import java.util.Set;
import org.json.JSONObject;

final class CannorValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONObject result = TotalValidator.calculate(answers);
        JSONObject dimensions = result.getJSONObject("dimensions");
        Set<Integer> fear = Set.of(1, 3, 5, 10, 14, 15);
        Set<Integer> avoidance = Set.of(4, 6, 8, 9, 11, 12, 16);
        for (int i = 0; i < answers.length; i++) {
            String name = fear.contains(i + 1) ? "ترس" : avoidance.contains(i + 1) ? "اجتناب" : "جسمانی";
            dimensions.put(name, dimensions.optInt(name) + answers[i] - 1);
        }
        return result;
    }
}
