package irysc.gachesefid.entity.quiz.separated;

import lombok.Getter;
import lombok.Setter;
import java.util.*;

@Getter
@Setter
public class ExamStudent {
    private Object id;
    private ExamRegistrationData registration = new ExamRegistrationData();
    private ExamAttemptData attempt = new ExamAttemptData();
    private ExamStudentResultData result = new ExamStudentResultData();
    private ExamFeedbackData feedback = new ExamFeedbackData();

    public ExamStudent copy() {
        ExamStudent copy = new ExamStudent();
        copy.id = id;
        copy.registration = StorageModel.copy(registration);
        copy.attempt = StorageModel.copy(attempt);
        copy.result = StorageModel.copy(result);
        copy.feedback = StorageModel.copy(feedback);
        return copy;
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof ExamStudent)) return false;
        ExamStudent student = (ExamStudent) other;
        return Objects.equals(id, student.id) && Objects.equals(registration, student.registration) &&
            Objects.equals(attempt, student.attempt) && Objects.equals(result, student.result) && Objects.equals(feedback, student.feedback);
    }
    @Override public int hashCode() { return Objects.hash(id, registration, attempt, result, feedback); }
}
