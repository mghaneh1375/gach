package irysc.gachesefid.Service.psychology;

import static org.junit.jupiter.api.Assertions.*;

import irysc.gachesefid.Models.PsychologyExam;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.bson.Document;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class PsychologyCompletedExamsTest {

    private final PsychologyService service = PsychologyFixtures.service();
    private static final List<PsychologyExam> RAVEN = List.of(
        PsychologyExam.STANDARD_RAVEN,
        PsychologyExam.CHILD_RAVEN,
        PsychologyExam.ADVANCED_RAVEN
    );

    private List<Object> items(JSONArray array) throws Exception {
        List<Object> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) result.add(array.get(i));
        return result;
    }

    private JSONObject exam(PsychologyExam type) throws Exception {
        for (Object item : items(PsychologyFixtures.bundle().getJSONArray("exams"))) {
            JSONObject exam = (JSONObject) item;
            if (type.getCode().equals(exam.getString("id"))) return exam;
        }
        throw new IllegalArgumentException(type.getCode());
    }

    private JSONObject ravenAnswers(JSONObject exam, int correct, boolean correctPractice) throws Exception {
        JSONObject keys = new JSONObject();
        for (Object item : items(exam.getJSONObject("rules").getJSONArray("keys"))) {
            JSONArray row = (JSONArray) item;
            keys.put(String.valueOf(row.getInt(0)), row.getInt(1));
        }
        JSONObject answers = new JSONObject();
        int scored = 0;
        for (Object item : items(exam.getJSONArray("questions"))) {
            JSONObject question = (JSONObject) item;
            String id = question.getString("id");
            int expected = keys.getInt(id);
            boolean right = question.optBoolean("practice") ? correctPractice : scored++ < correct;
            answers.put(id, right ? expected : expected == 1 ? 2 : 1);
        }
        return answers;
    }

    @Test
    void everyRavenQuestionHasItsOriginalImageAndCorrectChoiceCount() throws Exception {
        int count = 0;
        for (PsychologyExam type : RAVEN) {
            JSONObject exam = exam(type);
            Document definition = Document.parse(exam.toString());
            for (Object item : items(exam.getJSONArray("questions"))) {
                JSONObject question = (JSONObject) item;
                byte[] image = service.questionImage(definition, question.getString("id"));
                assertNotNull(ImageIO.read(new ByteArrayInputStream(image)), type + ":" + question.getString("id"));
                count++;
            }
            assertThrows(ResponseStatusException.class, () -> service.questionImage(definition, "../1"));
        }
        assertEquals(144, count);
        JSONObject standard = exam(PsychologyExam.STANDARD_RAVEN);
        assertEquals(6, standard.getJSONArray("questions").getJSONObject(23).getJSONArray("choices").length());
        assertEquals(8, standard.getJSONArray("questions").getJSONObject(24).getJSONArray("choices").length());
        JSONArray advanced = exam(PsychologyExam.ADVANCED_RAVEN).getJSONArray("questions");
        assertEquals("raven/pro/pre/12.png", advanced.getJSONObject(11).getString("image"));
        assertTrue(advanced.getJSONObject(11).getBoolean("practice"));
        assertEquals("raven/pro/1.png", advanced.getJSONObject(12).getString("image"));
        assertFalse(advanced.getJSONObject(12).getBoolean("practice"));
        assertEquals("raven/pro/36.png", advanced.getJSONObject(47).getString("image"));
    }

    @Test
    void ravenCoversEverySupportedAgeAndReachableRawScore() throws Exception {
        for (PsychologyExam type : RAVEN) {
            JSONObject exam = exam(type),
                range = exam.getJSONObject("ageRange");
            int maximum = type == PsychologyExam.STANDARD_RAVEN ? 60 : 36;
            for (int age = range.getInt("min"); age <= range.getInt("max"); age++) {
                for (int correct = 0; correct <= maximum; correct++) {
                    JSONObject result = service.validate(
                        exam,
                        new JSONObject().put("age", age).put("answers", ravenAnswers(exam, correct, true))
                    );
                    assertEquals(correct, result.getInt("total"));
                    assertEquals(maximum, result.getInt("scoredQuestionCount"));
                    assertEquals(
                        type == PsychologyExam.ADVANCED_RAVEN ? 12 : 0,
                        result.getInt("practiceQuestionCount")
                    );
                    assertEquals(age, result.getInt("age"));
                    assertEquals(
                        exam
                            .getJSONObject("rules")
                            .getJSONObject("norms")
                            .getJSONArray(String.valueOf(age))
                            .getInt(correct),
                        result.getJSONObject("dimensions").getInt("هوش‌بهر")
                    );
                }
            }
        }
    }

    @Test
    void advancedPracticeCannotIncreaseOrDecreaseTheScore() throws Exception {
        JSONObject exam = exam(PsychologyExam.ADVANCED_RAVEN);
        for (int correct : List.of(0, 1, 18, 35, 36)) {
            JSONObject right = service.validate(
                exam,
                new JSONObject().put("age", 12).put("answers", ravenAnswers(exam, correct, true))
            );
            JSONObject wrong = service.validate(
                exam,
                new JSONObject().put("age", 12).put("answers", ravenAnswers(exam, correct, false))
            );
            assertEquals(right.toString(), wrong.toString());
        }
    }

    @Test
    void ravenRequiresAnIntegerAgeWithinItsActualConversionTables() throws Exception {
        JSONObject exam = exam(PsychologyExam.CHILD_RAVEN),
            answers = ravenAnswers(exam, 36, true);
        assertThrows(ResponseStatusException.class, () ->
            service.validate(exam, new JSONObject().put("answers", answers))
        );
        for (Object age : List.of("9", 9.5, 6, 12, 999))
            assertThrows(ResponseStatusException.class, () ->
                service.validate(exam, new JSONObject().put("age", age).put("answers", answers))
            );
        for (int age : List.of(7, 11))
            assertEquals(
                36,
                service.validate(exam, new JSONObject().put("age", age).put("answers", answers)).getInt("total")
            );
        JSONObject standard = exam(PsychologyExam.STANDARD_RAVEN),
            invalid = ravenAnswers(standard, 0, false).put("1", 7);
        assertThrows(ResponseStatusException.class, () ->
            service.validate(standard, new JSONObject().put("age", 9).put("answers", invalid))
        );
    }

    @Test
    void beckSubscalesAssignEachQuestionExactlyOnce() throws Exception {
        JSONObject exam = exam(PsychologyExam.BECK_DEPRESSION);
        Set<Integer> emotional = Set.of(1, 4, 5, 7, 10, 11, 12, 17),
            cognitive = Set.of(2, 3, 6, 8, 9, 13, 14, 19);
        for (int selected = 1; selected <= 21; selected++) {
            JSONObject answers = new JSONObject();
            for (int q = 1; q <= 21; q++) answers.put(String.valueOf(q), q == selected ? 4 : 1);
            JSONObject result = service.validate(exam, new JSONObject().put("answers", answers)),
                dimensions = result.getJSONObject("dimensions");
            assertEquals(3, result.getInt("total"));
            assertEquals(emotional.contains(selected) ? 3 : 0, dimensions.getInt("هیجانی"));
            assertEquals(cognitive.contains(selected) ? 3 : 0, dimensions.getInt("شناختی"));
            assertEquals(
                !emotional.contains(selected) && !cognitive.contains(selected) ? 3 : 0,
                dimensions.getInt("جسمانی")
            );
        }
        JSONObject answers = new JSONObject();
        for (int q = 1; q <= 21; q++) answers.put(String.valueOf(q), 4);
        JSONObject result = service.validate(exam, new JSONObject().put("answers", answers));
        assertEquals(63, result.getInt("total"));
        assertEquals(24, result.getJSONObject("dimensions").getInt("هیجانی"));
        assertEquals(24, result.getJSONObject("dimensions").getInt("شناختی"));
        assertEquals(15, result.getJSONObject("dimensions").getInt("جسمانی"));
    }

    @Test
    void beckKeepsTheSourceTotalBoundaries() throws Exception {
        JSONObject exam = exam(PsychologyExam.BECK_DEPRESSION);
        Map<Integer, String> cases = Map.of(
            0,
            "کم",
            10,
            "کم",
            11,
            "آستانه",
            13,
            "آستانه",
            14,
            "خفیف",
            19,
            "خفیف",
            20,
            "متوسط",
            28,
            "متوسط",
            29,
            "شدید",
            63,
            "شدید"
        );
        for (Map.Entry<Integer, String> test : cases.entrySet()) {
            JSONObject answers = new JSONObject();
            int remaining = test.getKey();
            for (int q = 1; q <= 21; q++) {
                int score = Math.min(3, remaining);
                answers.put(String.valueOf(q), score + 1);
                remaining -= score;
            }
            JSONObject result = service.validate(exam, new JSONObject().put("answers", answers));
            assertEquals(test.getKey().intValue(), result.getInt("total"));
            assertTrue(result.getString("interpretation").contains(test.getValue()));
        }
    }
}
