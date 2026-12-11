package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;
import java.util.List;

@Getter
@Setter
public class ExamCorrector extends StorageModel implements ExamCorrectorView {
    @JsonProperty("_id")
    private Object id;
    @JsonProperty("user_id")
    private Object userId;
    @JsonProperty("questions")
    private List<Object> questions;
    @JsonProperty("students")
    private List<Object> students;
}
