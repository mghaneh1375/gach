package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ExamRanking extends StorageModel {
    @JsonProperty("user_id")
    private Object userId;
    @JsonProperty("stat")
    private Object stat;
}
