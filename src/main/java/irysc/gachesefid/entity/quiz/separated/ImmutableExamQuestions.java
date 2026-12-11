package irysc.gachesefid.entity.quiz.separated;

import java.util.List;
import java.util.Map;

/** A shared snapshot with no mutation API or exposed mutable storage values. */
public final class ImmutableExamQuestions extends ImmutableStorageModel implements ExamQuestionsView {

    private ImmutableExamQuestions(Map<String, ?> fields) {
        super(fields);
        validateIds(value("_ids"));
        validateIds(value("subjects"));
    }

    static ImmutableExamQuestions from(Map<String, ?> fields) { return new ImmutableExamQuestions(fields); }

    @Override public List<Object> getIds() { return value("_ids"); }
    @Override public Object getAnswers() { return detachedValue("answers"); }
    @Override public List<Number> getMarks() { return value("marks"); }
    @Override public List<Boolean> getUploadableList() { return value("uploadable_list"); }
    @Override public List<Integer> getChoicesCounts() { return value("choices_counts"); }
    @Override public List<Object> getSubjects() { return value("subjects"); }
}
