package irysc.gachesefid.Dto.psychology;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import irysc.gachesefid.Dto.Deserializer.StrictIntegerDeserializer;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PsychologyRatingRequest {

    @NotNull
    @Min(1)
    @Max(5)
    @JsonDeserialize(using = StrictIntegerDeserializer.class)
    private Integer rate;
}
