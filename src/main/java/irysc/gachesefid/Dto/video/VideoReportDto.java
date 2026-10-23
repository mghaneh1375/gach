package irysc.gachesefid.Dto.video;

import com.fasterxml.jackson.annotation.JsonInclude;
import irysc.gachesefid.entity.video.VideoEntity;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;


@Data
@NoArgsConstructor
public class VideoReportDto {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<VideoEntity> topVideos;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<VideoEntity> mostSeenVideos;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<TopVideoDto> mostSeenVideosInLastWeek;
}
