package irysc.gachesefid.Dto.video;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.validation.annotation.Validated;

import javax.validation.constraints.NotNull;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Validated
public class VideoLikeOrDisDto {
    @NotNull
    private boolean likeOrDislike;
}
