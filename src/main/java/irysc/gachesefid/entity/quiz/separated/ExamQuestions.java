package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;
import java.util.List;

@Getter
@Setter
public class ExamQuestions extends StorageModel implements ExamQuestionsView {
    @JsonProperty("_ids")
    private List<Object> ids;
    @JsonProperty("answers")
    // Encoded choice answers or the existing PDF list of answer indexes.
    private Object answers;
    @JsonProperty("marks")
    private List<Number> marks;
    @JsonProperty("uploadable_list")
    private List<Boolean> uploadableList;
    @JsonProperty("choices_counts")
    private List<Integer> choicesCounts;
    @JsonProperty("subjects")
    private List<Object> subjects;
}
