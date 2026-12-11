package irysc.gachesefid.Service.psychology.validation;

import org.json.JSONObject;

final class GardnerValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONObject dimensions = new JSONObject();
        String[] names = {
            "کلامی",
            "منطقی و ریاضی",
            "فضایی",
            "بدنی",
            "بین‌فردی",
            "درون‌فردی",
            "موسیقایی",
            "طبیعت‌گرا",
        };
        for (int i = 0; i < answers.length; i++) {
            dimensions.put(
                    names[i % 8],
                    dimensions.optInt(names[i % 8]) + answers[i]
            );
        }
        return new JSONObject()
            .put("dimensions", dimensions)
            .put("preview", true);
    }
}
