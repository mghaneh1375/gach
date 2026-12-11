package irysc.gachesefid.Dto.Quiz;

import irysc.gachesefid.entity.quiz.separated.ExamRegistrationData;
import irysc.gachesefid.entity.quiz.separated.ExamFeedbackData;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.bson.Document;

@Getter
@AllArgsConstructor
public class ExamParticipant {
    private final Object userId;
    private final ExamRegistrationData registration;
    private final ExamFeedbackData feedback;
    private final Document user;
    private final boolean hasAnswers;
}
