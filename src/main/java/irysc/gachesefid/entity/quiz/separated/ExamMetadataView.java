package irysc.gachesefid.entity.quiz.separated;

import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.LaunchMode;
import java.util.List;

/** Read-only metadata contract shared by persisted models and immutable snapshots. */
public interface ExamMetadataView {
    Object getId();
    String getTitle();
    String getReportVersion();
    Integer getRegistered();
    Number getRate();
    Integer getRateCount();
    ExamQuestionsView getQuestions();
    Boolean getVisibility();
    Long getStart();
    Long getEnd();
    Integer getDuration();
    KindQuiz getMode();
    Boolean getPdfQuiz();
    Integer getPrice();
    Object getCreatedBy();
    Long getCreatedAt();
    List<String> getTags();
    List<String> getAttaches();
    List<Object> getRemovedQuestions();
    Long getStartRegistry();
    Long getEndRegistry();
    LaunchMode getLaunchMode();
    Integer getPriority();
    Boolean getShowResultsAfterCorrection();
    Boolean getShowResultsAfterCorrectionNotLoginUsers();
    Boolean getRegistrable();
    Boolean getUploadable();
    Boolean getQrNeeded();
    Integer getQuestionCount();
    String getQuestionFile();
    Boolean getMinusMark();
    Boolean getPermute();
    Boolean getBackEnabled();
    Integer getCapacity();
    String getDescription();
    Integer getTopStudentsCount();
    String getDescriptionBefore();
    String getDescriptionAfter();
    Integer getDurationSum();
    Integer getChoicesCount();
    List<? extends ExamCorrectorView> getCorrectors();
    Boolean getCropped();
    Object getLogs();
}
