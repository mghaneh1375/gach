package irysc.gachesefid.Service.psychology;

import static org.junit.jupiter.api.Assertions.*;

import irysc.gachesefid.Models.PsychologyExam;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** Fixtures preserve original calculations; user-facing legacy-version wording was deliberately removed. */
class PsychologyValidationCompatibilityTest {

    private final PsychologyService psychologyService = PsychologyFixtures.service();

    @Test
    void preservesCompleteResultsAcrossAllPreviewExams() throws Exception {
        Map<String, JSONObject> exams = new HashMap<>();
        JSONArray definitions = PsychologyFixtures.bundle().getJSONArray("exams");
        for (int i = 0; i < definitions.length(); i++) {
            JSONObject exam = definitions.getJSONObject(i);
            exams.put(exam.getString("id"), exam);
        }
        JSONArray fixtures;
        try (InputStream in = getClass().getResourceAsStream("/psychology-validation-compatibility.json")) {
            fixtures = new JSONArray(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        assertEquals(112, fixtures.length());
        for (int i = 0; i < fixtures.length(); i++) {
            JSONObject fixture = fixtures.getJSONObject(i);
            String id = fixture.getString("id");
            int pattern = fixture.getInt("pattern");
            JSONObject exam = exams.get(id);
            String before = exam.toString();
            JSONObject request = request(exam, pattern);
            String originalRequest = request.toString();
            assertJsonEquals(fixture.get("expected"), psychologyService.validate(exam, request), id + ":" + pattern);
            JSONObject storedDefinition = new JSONObject(exam.toString());
            storedDefinition.put("code", id);
            storedDefinition.remove("id");
            assertJsonEquals(
                fixture.get("expected"),
                psychologyService.validate(storedDefinition, request),
                id + ":" + pattern + ":code"
            );
            assertEquals(before, exam.toString(), "Validator changed the exam definition: " + id);
            assertEquals(originalRequest, request.toString(), "Validator changed the submitted answers: " + id);
        }
    }

    private JSONObject request(JSONObject exam, int pattern) throws Exception {
        JSONObject answers = new JSONObject();
        JSONArray questions = exam.getJSONArray("questions");
        Random random = new Random(1400 + pattern);
        for (int i = 0; i < questions.length(); i++) {
            JSONObject question = questions.getJSONObject(i);
            JSONArray choices = question.getJSONArray("choices");
            int index =
                pattern == 0
                    ? 0
                    : pattern == 1
                      ? choices.length() - 1
                      : pattern == 2
                        ? i % choices.length()
                        : random.nextInt(choices.length());
            answers.put(question.getString("id"), choices.getJSONObject(index).getInt("value"));
        }
        return new JSONObject().put("answers", answers);
    }

    private void assertJsonEquals(Object expected, Object actual, String path) throws Exception {
        if (expected instanceof JSONObject) {
            assertTrue(actual instanceof JSONObject, path);
            JSONObject left = new PsychologyInterpretation().facts((JSONObject) expected),
                right = new PsychologyInterpretation().facts((JSONObject) actual);
            Set<String> keys = keys(left);
            assertEquals(keys, keys(right), path);
            for (String key : keys) assertJsonEquals(left.get(key), right.get(key), path + "." + key);
        } else if (expected instanceof JSONArray) {
            assertTrue(actual instanceof JSONArray, path);
            JSONArray left = (JSONArray) expected,
                right = (JSONArray) actual;
            assertEquals(left.length(), right.length(), path);
            for (int i = 0; i < left.length(); i++) assertJsonEquals(left.get(i), right.get(i), path + "[" + i + "]");
        } else if (expected instanceof Number) {
            assertTrue(actual instanceof Number, path);
            assertEquals(((Number) expected).doubleValue(), ((Number) actual).doubleValue(), 1e-10, path);
        } else assertEquals(expected, actual, path);
    }

    private Set<String> keys(JSONObject object) {
        Set<String> keys = new HashSet<>();
        object.keys().forEachRemaining(key -> keys.add((String) key));
        return keys;
    }

    @Test
    void preservesRuleTablePrecedenceAndGenericFallbacks() throws Exception {
        JSONObject exam = new JSONObject()
            .put("id", "futureExam")
            .put(
                "questions",
                new JSONArray().put(
                    new JSONObject()
                        .put("id", "q1")
                        .put("choices", new JSONArray().put(new JSONObject().put("value", 2)))
                )
            );
        JSONObject request = new JSONObject().put("answers", new JSONObject().put("q1", 2));
        JSONObject plain = psychologyService.validate(exam, request);
        assertEquals(1, plain.getInt("total"));
        assertFalse(plain.getString("interpretation").isBlank());
        exam.put(
            "rules",
            new JSONObject()
                .put("names", new JSONArray().put("L"))
                .put(
                    "points",
                    new JSONObject().put("q1", new JSONObject().put("2", new JSONObject().put("L", 7).put("mark", 3)))
                )
        );
        for (String id : new String[] {
            "futureExam",
            PsychologyExam.MBTI.getCode(),
            PsychologyExam.NEO.getCode(),
            PsychologyExam.GHQ.getCode(),
        }) {
            exam.put("id", id);
            JSONObject result = psychologyService.validate(exam, request);
            assertEquals(7, result.getJSONObject("dimensions").getInt("L"), id);
            assertFalse(result.has("total"), id);
            assertFalse(result.has("type"), id);
        }
        exam.put("id", PsychologyExam.CUSTOM.getCode());
        JSONObject custom = psychologyService.validate(exam, request);
        assertEquals(0, custom.getJSONObject("dimensions").length());
        assertFalse(custom.has("total"));
        exam.remove("rules");
        exam.put("id", PsychologyExam.CDI.getCode());
        assertEquals(1, psychologyService.validate(exam, request).getInt("total"));
    }
}
