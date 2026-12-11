package irysc.gachesefid.Dto.Quiz;

import lombok.AllArgsConstructor;
import lombok.Getter;
import java.util.List;

@Getter
@AllArgsConstructor
public class ExamParticipantPage {
    private final List<ExamParticipant> rows;
    private final long total;
    private final long registered;
}
