package irysc.gachesefid.Dto.psychology;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import irysc.gachesefid.Dto.Deserializer.StrictBooleanDeserializer;
import irysc.gachesefid.Dto.Deserializer.StrictIntegerDeserializer;
import irysc.gachesefid.Dto.Deserializer.StrictStringDeserializer;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Editable settings only; read-only metadata echoed by existing clients is ignored. */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PsychologySettingsRequest {

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String slug;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String digest;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String introduction;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String seoTitle;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String metaDescription;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String coverAlt;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String bannerAlt;

    @Min(0)
    @Max(200000000)
    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictIntegerDeserializer.class)
    private Integer price;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictBooleanDeserializer.class)
    private Boolean visibility;

    @Valid
    @JsonSetter(nulls = Nulls.FAIL)
    private List<@NotNull FaqEntry> faq;

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FaqEntry {

        @NotBlank
        @JsonDeserialize(using = StrictStringDeserializer.class)
        private String question;

        @NotBlank
        @JsonDeserialize(using = StrictStringDeserializer.class)
        private String answer;

        @JsonSetter(nulls = Nulls.FAIL)
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
        private Integer priority;
    }
}
