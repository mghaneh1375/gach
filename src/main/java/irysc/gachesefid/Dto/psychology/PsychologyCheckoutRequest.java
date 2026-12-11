package irysc.gachesefid.Dto.psychology;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import irysc.gachesefid.Dto.Deserializer.StrictBooleanDeserializer;
import irysc.gachesefid.Dto.Deserializer.StrictIntegerDeserializer;
import irysc.gachesefid.Dto.Deserializer.StrictStringDeserializer;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PsychologyCheckoutRequest extends PsychologyRequest {

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String off;

    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictBooleanDeserializer.class)
    private Boolean useWallet;

    // The service requires and bounds age only for exams with age conversion tables.
    @JsonSetter(nulls = Nulls.FAIL)
    @JsonDeserialize(using = StrictIntegerDeserializer.class)
    private Integer age;
}
