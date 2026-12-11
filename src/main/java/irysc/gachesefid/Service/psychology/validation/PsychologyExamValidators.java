package irysc.gachesefid.Service.psychology.validation;

import irysc.gachesefid.Models.PsychologyExam;
import java.util.Map;
import java.util.Optional;
import org.json.JSONObject;

/** Registry of stateless validators; keeps rule-table precedence compatible with existing exam definitions. */
public final class PsychologyExamValidators {

    private static final Map<PsychologyExam, PsychologyExamValidator> FIXED_VALIDATORS = Map.of(
        PsychologyExam.BECK_DEPRESSION,
        new BeckDepressionValidator(),
        PsychologyExam.STANDARD_RAVEN,
        new RavenValidator(),
        PsychologyExam.CHILD_RAVEN,
        new RavenValidator(),
        PsychologyExam.ADVANCED_RAVEN,
        new RavenValidator(),
        PsychologyExam.RCMAS,
        new RcmasValidator(),
        PsychologyExam.HOLLAND,
        new HollandValidator(),
        PsychologyExam.CUSTOM,
        new CustomValidator()
    );
    private static final Map<PsychologyExam, PsychologyExamValidator> POINT_VALIDATORS = Map.of(
        PsychologyExam.CDI,
        new CdiValidator(),
        PsychologyExam.LASSI,
        new LassiValidator()
    );
    private static final Map<PsychologyExam, PsychologyExamValidator> EXAM_VALIDATORS = Map.of(
        PsychologyExam.MBTI,
        new MbtiValidator(),
        PsychologyExam.NEO,
        new NeoValidator(),
        PsychologyExam.GARDNER,
        new GardnerValidator(),
        PsychologyExam.BECK_ANXIETY,
        new BeckAnxietyValidator(),
        PsychologyExam.GHQ,
        new GhqValidator(),
        PsychologyExam.HERMANS,
        new HermansValidator(),
        PsychologyExam.CANNOR,
        new CannorValidator()
    );
    private static final PsychologyExamValidator POINTS = new PointsRuleValidator();
    private static final PsychologyExamValidator TOTAL = new TotalValidator();

    private PsychologyExamValidators() {}

    public static PsychologyExamValidator resolve(JSONObject exam) {
        String code = exam.has("code") ? exam.getString("code") : exam.getString("id");
        Optional<PsychologyExam> type = PsychologyExam.fromCode(code);
        PsychologyExamValidator validator = type.map(FIXED_VALIDATORS::get).orElse(null);
        if (validator != null) return validator;
        if (exam.has("rules") && exam.getJSONObject("rules").has("points")) return type
            .map(POINT_VALIDATORS::get)
            .orElse(POINTS);
        return type.map(EXAM_VALIDATORS::get).orElse(TOTAL);
    }
}
