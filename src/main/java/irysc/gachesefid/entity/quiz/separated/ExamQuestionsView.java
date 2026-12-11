package irysc.gachesefid.entity.quiz.separated;

import java.util.List;

/** Read-only metadata contract shared by persisted models and immutable snapshots. */
public interface ExamQuestionsView {
    List<Object> getIds();
    Object getAnswers();
    List<Number> getMarks();
    List<Boolean> getUploadableList();
    List<Integer> getChoicesCounts();
    List<Object> getSubjects();
}
