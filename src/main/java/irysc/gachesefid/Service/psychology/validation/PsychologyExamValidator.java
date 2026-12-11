package irysc.gachesefid.Service.psychology.validation;

import irysc.gachesefid.Service.psychology.PsychologyInterpretation;
import org.json.JSONObject;

public interface PsychologyExamValidator {
    JSONObject validate(JSONObject exam, int[] answers, Integer age);

    default JSONObject interpret(JSONObject exam, JSONObject scores, PsychologyInterpretation catalog) {
        return catalog.render(exam, scores);
    }
}
