package irysc.gachesefid.Dto.Quiz;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ExamPurchase {
    private final Number paid;
    private final Long registeredAt;
}
