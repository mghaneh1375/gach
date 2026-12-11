package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONObject;

final class CustomValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        return new JSONObject()
            .put("dimensions", new JSONObject())
            .put("preview", true);
    }
}
