package irysc.gachesefid.entity.quiz.separated;

import java.util.List;
import java.util.Map;

/** A shared snapshot with no mutation API or exposed mutable storage values. */
public final class ImmutableExamCorrector extends ImmutableStorageModel implements ExamCorrectorView {

    private ImmutableExamCorrector(Map<String, ?> fields) {
        super(fields);
        validateId(value("_id"));
        validateId(value("user_id"));
        validateIds(value("questions"));
        validateIds(value("students"));
    }

    static ImmutableExamCorrector from(Map<String, ?> fields) { return new ImmutableExamCorrector(fields); }

    @Override public Object getId() { return value("_id"); }
    @Override public Object getUserId() { return value("user_id"); }
    @Override public List<Object> getQuestions() { return value("questions"); }
    @Override public List<Object> getStudents() { return value("students"); }
}
