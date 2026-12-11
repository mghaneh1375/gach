package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ExamTashrihiAnswer extends StorageModel {
    @JsonProperty("_id")
    private Object id;
    @JsonProperty("question_id")
    private Object questionId;
    @JsonProperty("answer_at")
    private Long answerAt;
    @JsonProperty("type")
    private String type;
    @JsonProperty("answer")
    private String answer;
    @JsonProperty("mark")
    private Double mark;
    @JsonProperty("mark_desc")
    private String markDescription;
}
