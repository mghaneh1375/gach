package irysc.gachesefid.Service.psychology;

import com.fasterxml.jackson.databind.ObjectMapper;
import irysc.gachesefid.Dto.psychology.PsychologySettingsRequest;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class PsychologyFixtures {

    private PsychologyFixtures() {}

    static PsychologyService service() {
        return new PsychologyService(new PsychologyMedia(), new PsychologyLookup(), new PsychologyInterpretation());
    }

    static PsychologySettingsRequest settings(JSONObject input) throws Exception {
        return new ObjectMapper().readValue(input.toString(), PsychologySettingsRequest.class);
    }

    static JSONObject bundle() throws Exception {
        try (InputStream in = PsychologyFixtures.class.getResourceAsStream("/psychology/exams-v1.json")) {
            return new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
