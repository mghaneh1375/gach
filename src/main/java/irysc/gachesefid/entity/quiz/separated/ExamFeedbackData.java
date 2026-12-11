package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ExamFeedbackData extends StorageModel {
    @JsonProperty("rate")
    private Number rate;
    @JsonProperty("rate_at")
    private Long rateAt;
}
