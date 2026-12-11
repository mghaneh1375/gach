package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ExamStatistics extends StorageModel {
    @JsonProperty("stat")
    private Object stat;
    @JsonProperty("_id")
    private Object id;
    @JsonProperty("name")
    private String name;
    @JsonProperty("avg")
    private Number avg;
    @JsonProperty("max")
    private Number max;
    @JsonProperty("min")
    private Number min;
    @JsonProperty("score")
    private Number score;
}
