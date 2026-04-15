package irysc.gachesefid.Dto.video;

import irysc.gachesefid.Service.admin.model.VideoOrderBy;
import irysc.gachesefid.Validator.EnumFieldValidator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.validation.annotation.Validated;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Validated
public class VideoFilterDto {
    @Size(min = 3, max = 100)
    private String tag;
    @Size(min = 3, max = 100)
    private String author;
    @Size(min = 3, max = 100)
    private String title;
    private Boolean visibility;
    private Boolean special;
    private Boolean justBookmarked;
    @NotNull
    @Min(0)
    @Max(10000)
    private int pageIndex;
    @NotNull
    private boolean needTotalSize;
    @NotNull
    @EnumFieldValidator
    private VideoOrderBy orderBy;
}
