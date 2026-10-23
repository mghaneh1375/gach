package irysc.gachesefid.Dto.video;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.validation.annotation.Validated;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Validated
public class UploadCompleteRequest {
    @NotNull
    @Max(200)
    @Min(1)
    private Integer totalChunks;
    @NotNull
    private boolean visibility;
}
