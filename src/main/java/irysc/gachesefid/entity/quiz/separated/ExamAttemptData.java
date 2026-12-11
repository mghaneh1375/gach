package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ExamAttemptData extends StorageModel {
    @JsonProperty("answers")
    private ExamAnswers answers;
    @JsonProperty("start_at")
    private Long startAt;
    @JsonProperty("finish_at")
    private Long finishAt;
    @JsonProperty("answers_revision")
    private Number answersRevision;
    @JsonProperty("last_answer_request")
    private String lastAnswerRequest;
    @JsonProperty("last_answer_kind")
    private String lastAnswerKind;
    @JsonProperty("last_answer_question_id")
    private Object lastAnswerQuestionId;
    @JsonProperty("answer_sheet")
    private String answerSheet;
    @JsonProperty("answer_sheet_after_correction")
    private String answerSheetAfterCorrection;
}
