package irysc.gachesefid.Dto.Quiz;

import irysc.gachesefid.entity.quiz.separated.ExamFeedbackData;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ExamRating {
    private final Object userId;
    private final ExamFeedbackData feedback;
}
