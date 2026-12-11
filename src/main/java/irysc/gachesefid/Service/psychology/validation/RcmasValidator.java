package irysc.gachesefid.Service.psychology.validation;

import java.util.Arrays;
import org.json.JSONObject;

final class RcmasValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        int total = 0;
        JSONObject dimensions = new JSONObject();
        int lie = 0,
            focus = 0,
            sensitivity = 0,
            physical = 0;
        for (int j = 0; j < answers.length; j++) if (answers[j] == 1) {
            int q = j + 1;
            total++;
            if (q % 4 == 0) lie++;
            if (Arrays.asList(3, 11, 15, 23, 27, 31, 35).contains(q)) focus++;
            if (Arrays.asList(2, 6, 7, 10, 14, 18, 22, 26, 30, 34, 37).contains(q)) sensitivity++;
            if (Arrays.asList(1, 5, 9, 13, 17, 19, 21, 25, 29, 33).contains(q)) physical++;
        }
        dimensions.put("اعتبار پاسخ", lie).put("تمرکز", focus).put("حساسیت", sensitivity).put("جسمانی", physical);
        return new JSONObject()
            .put("total", total)
            .put("dimensions", dimensions)
            .put(
                "flags",
                new JSONObject()
                    .put("neededAttention", total >= 19)
                    .put("responseValidity", lie >= 6)
                    .put("focus", focus >= 4)
                    .put("sensitivity", sensitivity >= 7)
                    .put("physical", physical >= 6)
            )
            .put("preview", true);
    }
}
