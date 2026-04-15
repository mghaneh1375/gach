package irysc.gachesefid.Dto.video;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class VideoCommentDto {
    @NotBlank
    @Size(min = 5, max = 1000, message = "متن نظر باید حداقل 5 و حداکثر 1000 کاراکتر باشد")
    private String comment;
}
