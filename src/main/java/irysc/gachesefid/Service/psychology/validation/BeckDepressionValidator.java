package irysc.gachesefid.Service.psychology.validation;

import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class BeckDepressionValidator implements PsychologyExamValidator {

    @Override
    public JSONObject validate(JSONObject exam, int[] answers, Integer age) {
        JSONObject rules = exam.getJSONObject("rules");
        Set<Integer> emotionalItems = new HashSet<>(),
            cognitiveItems = new HashSet<>();
        JSONArray emotionalRules = rules.getJSONArray("emotional"),
            cognitiveRules = rules.getJSONArray("recognition");
        for (int i = 0; i < emotionalRules.length(); i++) emotionalItems.add(emotionalRules.getInt(i));
        for (int i = 0; i < cognitiveRules.length(); i++) cognitiveItems.add(cognitiveRules.getInt(i));
        JSONArray questions = exam.getJSONArray("questions");
        int total = 0,
            emotional = 0,
            cognitive = 0,
            physical = 0;
        for (int i = 0; i < answers.length; i++) {
            int value = answers[i] - 1;
            int number = Integer.parseInt(questions.getJSONObject(i).getString("id"));
            total += value;
            if (emotionalItems.contains(number)) emotional += value;
            else if (cognitiveItems.contains(number)) cognitive += value;
            else physical += value;
        }
        return new JSONObject()
            .put("total", total)
            .put(
                "dimensions",
                new JSONObject().put("هیجانی", emotional).put("شناختی", cognitive).put("جسمانی", physical)
            )
            .put("preview", true);
    }
}
