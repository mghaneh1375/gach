package irysc.gachesefid.entity.quiz.separated;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ExamSummary {
    private final ExamMetadata metadata;
    private final ExamReportStatus reportStatus;
}
