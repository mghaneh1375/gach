package irysc.gachesefid.Service.psychology.validation;

import java.util.Set;
import org.json.JSONObject;

final class HermansValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        Set<Integer> direct = Set.of(1, 4, 9, 10, 14, 15, 16, 20, 23, 27, 28, 29);
        int total = 0;
        for (int i = 0; i < answers.length; i++) total += direct.contains(i + 1) ? answers[i] : 5 - answers[i];
        return new JSONObject()
            .put("dimensions", new JSONObject())
            .put("preview", true)
            .put("total", total);
    }
}
