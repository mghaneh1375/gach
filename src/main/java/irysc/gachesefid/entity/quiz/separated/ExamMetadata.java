package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.LaunchMode;
import lombok.Getter;
import lombok.Setter;
import java.util.Objects;
import java.util.List;

@Getter
@Setter
public class ExamMetadata extends StorageModel implements ExamMetadataView {
    @JsonProperty("_id")
    private Object id;
    @JsonProperty("title")
    private String title;
    // Backend-selected published grading generation; incomplete generations are never selected by clients.
    @JsonProperty("report_version")
    private String reportVersion;
    @JsonProperty("registered")
    private Integer registered;
    @JsonProperty("rate")
    private Number rate;
    @JsonProperty("rate_count")
    private Integer rateCount;
    @JsonProperty("questions")
    private ExamQuestions questions;
    @JsonProperty("visibility")
    private Boolean visibility;
    @JsonProperty("start")
    private Long start;
    @JsonProperty("end")
    private Long end;
    @JsonProperty("duration")
    private Integer duration;
    @JsonProperty("mode")
    private KindQuiz mode;
    @JsonProperty("pdf_quiz")
    private Boolean pdfQuiz;
    @JsonProperty("price")
    private Integer price;
    @JsonProperty("created_by")
    private Object createdBy;
    @JsonProperty("created_at")
    private Long createdAt;
    @JsonProperty("tags")
    private List<String> tags;
    @JsonProperty("attaches")
    private List<String> attaches;
    @JsonProperty("removed_questions")
    private List<Object> removedQuestions;
    @JsonProperty("start_registry")
    private Long startRegistry;
    @JsonProperty("end_registry")
    private Long endRegistry;
    @JsonProperty("launch_mode")
    private LaunchMode launchMode;
    @JsonProperty("priority")
    private Integer priority;
    @JsonProperty("show_results_after_correction")
    private Boolean showResultsAfterCorrection;
    @JsonProperty("show_results_after_correction_not_login_users")
    private Boolean showResultsAfterCorrectionNotLoginUsers;
    @JsonProperty("is_registrable")
    private Boolean registrable;
    @JsonProperty("is_uploadable")
    private Boolean uploadable;
    @JsonProperty("is_q_r_needed")
    private Boolean qrNeeded;
    @JsonProperty("q_no")
    private Integer questionCount;
    @JsonProperty("question_file")
    private String questionFile;
    @JsonProperty("minus_mark")
    private Boolean minusMark;
    @JsonProperty("permute")
    private Boolean permute;
    @JsonProperty("back_en")
    private Boolean backEnabled;

    @JsonProperty("capacity")
    private Integer capacity;
    @JsonProperty("description")
    private String description;
    @JsonProperty("top_students_count")
    private Integer topStudentsCount;
    @JsonProperty("desc")
    private String descriptionBefore;
    @JsonProperty("desc_after")
    private String descriptionAfter;
    @JsonProperty("duration_sum")
    private Integer durationSum;
    @JsonProperty("choices_count")
    private Integer choicesCount;
    @JsonProperty("correctors")
    private List<ExamCorrector> correctors;
    @JsonProperty("cropped")
    private Boolean cropped;
    @JsonProperty("logs")
    private Object logs;

    public boolean sameAnswerConfiguration(ExamMetadata other) {
        return Objects.equals(questions, other.questions) && Objects.equals(visibility, other.visibility) &&
            Objects.equals(start, other.start) && Objects.equals(end, other.end) && Objects.equals(duration, other.duration);
    }
}
