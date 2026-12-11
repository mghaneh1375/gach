package irysc.gachesefid.entity.quiz.separated;

import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.LaunchMode;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Collections;

/** A shared snapshot with no mutation API or exposed mutable storage values. */
public final class ImmutableExamMetadata extends ImmutableStorageModel implements ExamMetadataView {
    private final KindQuiz mode;
    private final LaunchMode launchMode;
    private final ImmutableExamQuestions questions;
    private final List<ImmutableExamCorrector> correctors;

    private ImmutableExamMetadata(ExamMetadata metadata) {
        super(metadata.toMap());
        mode = metadata.getMode();
        launchMode = metadata.getLaunchMode();
        validateId(value("_id"));
        validateId(value("created_by"));
        validateIds(value("removed_questions"));
        Map<String, ?> questionFields = value("questions");
        questions = questionFields == null ? null : ImmutableExamQuestions.from(questionFields);
        List<Map<String, ?>> correctorFields = value("correctors");
        if (correctorFields == null) correctors = null;
        else {
            List<ImmutableExamCorrector> values = new ArrayList<>();
            for (Map<String, ?> corrector : correctorFields) values.add(corrector == null ? null : ImmutableExamCorrector.from(corrector));
            correctors = Collections.unmodifiableList(values);
        }
    }

    public static ImmutableExamMetadata from(ExamMetadata metadata) {
        return new ImmutableExamMetadata(metadata);
    }

    public ExamMetadata mutableCopy() {
        return mutableCopy(ExamMetadata.class);
    }

    @Override public Object getId() { return value("_id"); }
    @Override public String getTitle() { return value("title"); }
    @Override public String getReportVersion() { return value("report_version"); }
    @Override public Integer getRegistered() { return value("registered"); }
    @Override public Number getRate() { return value("rate"); }
    @Override public Integer getRateCount() { return value("rate_count"); }
    @Override public ImmutableExamQuestions getQuestions() { return questions; }
    @Override public Boolean getVisibility() { return value("visibility"); }
    @Override public Long getStart() { return value("start"); }
    @Override public Long getEnd() { return value("end"); }
    @Override public Integer getDuration() { return value("duration"); }
    @Override public KindQuiz getMode() { return mode; }
    @Override public Boolean getPdfQuiz() { return value("pdf_quiz"); }
    @Override public Integer getPrice() { return value("price"); }
    @Override public Object getCreatedBy() { return value("created_by"); }
    @Override public Long getCreatedAt() { return value("created_at"); }
    @Override public List<String> getTags() { return value("tags"); }
    @Override public List<String> getAttaches() { return value("attaches"); }
    @Override public List<Object> getRemovedQuestions() { return value("removed_questions"); }
    @Override public Long getStartRegistry() { return value("start_registry"); }
    @Override public Long getEndRegistry() { return value("end_registry"); }
    @Override public LaunchMode getLaunchMode() { return launchMode; }
    @Override public Integer getPriority() { return value("priority"); }
    @Override public Boolean getShowResultsAfterCorrection() { return value("show_results_after_correction"); }
    @Override public Boolean getShowResultsAfterCorrectionNotLoginUsers() { return value("show_results_after_correction_not_login_users"); }
    @Override public Boolean getRegistrable() { return value("is_registrable"); }
    @Override public Boolean getUploadable() { return value("is_uploadable"); }
    @Override public Boolean getQrNeeded() { return value("is_q_r_needed"); }
    @Override public Integer getQuestionCount() { return value("q_no"); }
    @Override public String getQuestionFile() { return value("question_file"); }
    @Override public Boolean getMinusMark() { return value("minus_mark"); }
    @Override public Boolean getPermute() { return value("permute"); }
    @Override public Boolean getBackEnabled() { return value("back_en"); }
    @Override public Integer getCapacity() { return value("capacity"); }
    @Override public String getDescription() { return value("description"); }
    @Override public Integer getTopStudentsCount() { return value("top_students_count"); }
    @Override public String getDescriptionBefore() { return value("desc"); }
    @Override public String getDescriptionAfter() { return value("desc_after"); }
    @Override public Integer getDurationSum() { return value("duration_sum"); }
    @Override public Integer getChoicesCount() { return value("choices_count"); }
    @Override public List<ImmutableExamCorrector> getCorrectors() { return correctors; }
    @Override public Boolean getCropped() { return value("cropped"); }
    @Override public Object getLogs() { return detachedValue("logs"); }
}
