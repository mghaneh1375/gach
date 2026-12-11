package irysc.gachesefid.entity.quiz.separated;

import java.util.List;

/** Read-only metadata contract shared by persisted models and immutable snapshots. */
public interface ExamCorrectorView {
    Object getId();
    Object getUserId();
    List<Object> getQuestions();
    List<Object> getStudents();
}
