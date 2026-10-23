package irysc.gachesefid.Dto.video;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import irysc.gachesefid.Dto.Serializer.LongDateSerialization;
import lombok.*;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class VideoStat {
    @JsonSerialize(using = LongDateSerialization.class)
    private long createdAt;
}
