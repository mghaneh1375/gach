package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;
import java.util.List;

@Getter
@Setter
public class ExamGeneralStatistics extends StorageModel {
    @JsonProperty("lessons")
    private List<ExamStatistics> lessons;
    @JsonProperty("subjects")
    private List<ExamStatistics> subjects;
}
