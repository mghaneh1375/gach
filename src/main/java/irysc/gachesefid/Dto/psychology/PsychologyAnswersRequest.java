package irysc.gachesefid.Dto.psychology;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import irysc.gachesefid.Dto.Deserializer.StrictIntegerDeserializer;
import java.util.Map;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PsychologyAnswersRequest extends PsychologyRequest {

    @NotNull
    @JsonDeserialize(contentUsing = StrictIntegerDeserializer.class)
    private Map<@NotBlank String, @NotNull Integer> answers;
}
