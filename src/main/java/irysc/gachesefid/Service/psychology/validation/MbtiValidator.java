package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONArray;
import org.json.JSONObject;

final class MbtiValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONObject rules = exam.getJSONObject("rules"),
            factors = new JSONObject();
        for (String f : new String[] { "I", "E", "N", "S", "F", "T", "P", "J" }) factors.put(f, 0);
        for (int i = 0; i < answers.length; i++) {
            JSONArray r = rules.getJSONObject("marks").getJSONArray(String.valueOf(i + 1));
            String f = r.getJSONArray(1).getString(answers[i] - 1);
            factors.put(f, factors.getInt(f) + r.getJSONArray(0).getInt(answers[i] - 1));
        }
        String type = "";
        for (String pair : new String[] { "IE", "NS", "FT", "PJ" })
            type +=
                factors.getInt(pair.substring(0, 1)) >= factors.getInt(pair.substring(1))
                    ? pair.charAt(0)
                    : pair.charAt(1);
        return new JSONObject()
            .put("dimensions", factors)
            .put("type", type)
            .put("preview", true);
    }
}
