package irysc.gachesefid.Dto.video;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.validation.annotation.Validated;

import javax.validation.constraints.*;
import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Validated
public class SaveVideoDto {
    @NotBlank
    @Size(min = 3, max = 300, message = "عنوان باید حداقل 3 و حداکثر 300 کاراکتر باشد")
    private String title;
    @NotBlank
    @Size(min = 3, max = 300, message = "اسلاگ باید حداقل 3 و حداکثر 300 کاراکتر باشد")
    private String slug;
    @NotBlank
    @Size(min = 3, max = 100, message = "صاحب اثر باید حداقل 3 و حداکثر 100 کاراکتر باشد")
    private List<String> author;
    @Size(min = 3, max = 10000, message = "متن کپشن باید حداقل 3 و حداکثر 10000 کاراکتر باشد")
    private String caption;
    private List<String> tags;
    @NotNull
    @Min(value = 1, message = "مقدار اولویت باید بین 1 تا 1000 باشد")
    @Max(value = 1, message = "مقدار اولویت باید بین 1 تا 1000 باشد")
    private int priority;
    private String link;
    @NotNull
    private boolean visibility;
    @NotNull
    private boolean special;
}
