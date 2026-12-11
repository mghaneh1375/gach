package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ExamAnswerFile extends StorageModel {
    @JsonProperty("filename")
    private String filename;
    @JsonProperty("status")
    private String status;
    @JsonProperty("created_at")
    private Long createdAt;
    @JsonProperty("response_at")
    private Long responseAt;
    @JsonProperty("msg")
    private String message;
}
