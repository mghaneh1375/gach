package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;
import java.util.List;

@Getter
@Setter
public class ExamRegistrationData extends StorageModel {
    @JsonProperty("paid")
    private Number paid;
    @JsonProperty("register_at")
    private Long registerAt;
    @JsonProperty("team")
    private List<Object> team;
    @JsonProperty("team_name")
    private String teamName;
    @JsonProperty("can_continue")
    private Boolean canContinue;
    @JsonProperty("question_indices")
    private List<Integer> questionIndices;
    @JsonProperty("all_marked")
    private Boolean allMarked;
    @JsonProperty("total_mark")
    private Number totalMark;
    @JsonProperty("ans_files")
    private List<ExamAnswerFile> answerFiles;
}
