package irysc.gachesefid.Dto.psychology;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.json.JSONObject;

/** Adapts validated requests to existing JSON services while preserving omitted optional fields. */
public abstract class PsychologyRequest {

    private static final ObjectMapper MAPPER = new ObjectMapper().setSerializationInclusion(
        JsonInclude.Include.NON_NULL
    );

    public final JSONObject toJson() {
        Map<?, ?> values = MAPPER.convertValue(this, Map.class);
        return new JSONObject(values);
    }
}
