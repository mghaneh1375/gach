package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;
import java.util.List;

@Getter
@Setter
public class ExamReportData extends StorageModel {
    @JsonProperty("ranking_list")
    private List<ExamRanking> rankingList;
    @JsonProperty("report_status")
    private ExamReportStatus reportStatus;
    @JsonProperty("general_stat")
    private ExamGeneralStatistics generalStat;
    @JsonProperty("question_stat")
    // Encoded per-question statistics; retain historical representations unchanged.
    private Object questionStat;
    @JsonProperty("last_build_at")
    private Long lastBuildAt;
    @JsonProperty("last_finished_at")
    private Long lastFinishedAt;

}
