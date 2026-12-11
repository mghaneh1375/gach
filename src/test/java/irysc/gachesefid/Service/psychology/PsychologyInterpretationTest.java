package irysc.gachesefid.Service.psychology;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class PsychologyInterpretationTest {

    private final PsychologyInterpretation catalog = new PsychologyInterpretation();

    @Test
    void everyExamHasDetailedReportsAndSuitableRecommendations() throws Exception {
        JSONArray exams = PsychologyFixtures.bundle().getJSONArray("exams");
        for (int i = 0; i < exams.length(); i++) {
            JSONObject exam = exams.getJSONObject(i);
            for (boolean last : new boolean[] { false, true }) {
                JSONObject answers = new JSONObject();
                JSONArray questions = exam.getJSONArray("questions");
                for (int q = 0; q < questions.length(); q++) {
                    JSONObject question = questions.getJSONObject(q);
                    JSONArray choices = question.getJSONArray("choices");
                    answers.put(question.getString("id"), choices.getJSONObject(last ? choices.length() - 1 : 0).getInt("value"));
                }
                JSONObject request = new JSONObject().put("answers", answers);
                if (exam.has("ageRange")) request.put("age", exam.getJSONObject("ageRange").getInt("min"));
                JSONObject result = PsychologyFixtures.service().validate(exam, request);
                assertTrue(result.getString("interpretation").length() > 100, exam.getString("id"));
                JSONObject report = result.getJSONObject("report");
                assertEquals(3, report.getJSONArray("nextSteps").length());
                JSONArray recommendations = report.getJSONArray("recommendations");
                assertTrue(recommendations.length() >= 3 && recommendations.length() <= 5, exam.getString("id") + ":" + recommendations.length());
                for (int r = 0; r < recommendations.length(); r++) {
                    JSONObject resource = recommendations.getJSONObject(r);
                    assertFalse(resource.getString("action").isBlank());
                    assertFalse(resource.getString("reason").isBlank());
                }
                assertFalse(result.getString("interpretation").contains("{total}"));
            }
        }
    }

    @Test
    void neoPatternsChangeExplanationsAndStepsWithoutInventingNorms() throws Exception {
        JSONObject exam = new JSONObject().put("id", "neo");
        JSONObject a = catalog.render(exam, new JSONObject().put("dimensions", new JSONObject().put("N", 30).put("C", 5)));
        JSONObject b = catalog.render(exam, new JSONObject().put("dimensions", new JSONObject().put("N", 5).put("C", 30)));
        assertNotEquals(a.getString("interpretation"), b.getString("interpretation"));
        assertNotEquals(a.getJSONObject("report").getJSONArray("nextSteps").toString(), b.getJSONObject("report").getJSONArray("nextSteps").toString());
        assertTrue(a.getString("interpretation").contains("حساسیت"));
        assertEquals(30, a.getJSONObject("dimensions").getInt("N"));
    }

    @Test
    void existingBandsHaveDistinctContentAtEveryBoundary() throws Exception {
        Object[][] cases = { {"beckDepression", new int[] {10, 13, 19, 28}}, {"beckAnxiety", new int[] {7, 15, 25}},
            {"CDI", new int[] {8, 19}}, {"GHQ", new int[] {21, 42, 63}}, {"cannor", new int[] {20, 30, 40, 50}},
            {"hermans", new int[] {64}}, {"RCMAS", new int[] {18}} };
        for (Object[] row : cases) for (int boundary : (int[]) row[1]) {
            JSONObject exam = new JSONObject().put("id", row[0]);
            JSONObject before = catalog.render(exam, new JSONObject().put("total", boundary));
            JSONObject after = catalog.render(exam, new JSONObject().put("total", boundary + 1));
            assertNotEquals(before.getString("interpretation"), after.getString("interpretation"), row[0].toString());
        }
    }

    @Test
    void oldReportsUseCurrentContentWithoutMutatingScoresOrCatalog() throws Exception {
        JSONObject saved = new JSONObject().put("total", 20).put("dimensions", new JSONObject())
            .put("interpretation", "old text").put("notes", new JSONArray().put("old note"));
        String original = saved.toString();
        JSONObject exam = new JSONObject().put("id", "beckDepression");
        JSONObject first = catalog.render(exam, saved);
        Field field = PsychologyInterpretation.class.getDeclaredField("catalog");
        field.setAccessible(true);
        JSONObject source = (JSONObject) field.get(catalog);
        source.getJSONObject("interpretations").getJSONObject("beckDepression").put("intro", "متن تازه");
        JSONObject second = catalog.render(exam, saved);
        assertNotEquals(first.getString("interpretation"), second.getString("interpretation"));
        assertEquals(original, saved.toString());
        assertEquals(20, second.getInt("total"));
        first.getJSONObject("report").getJSONArray("recommendations").getJSONObject(0).put("title", "changed");
        assertFalse(catalog.render(exam, saved).toString().contains("changed"));
        assertFalse(catalog.facts(second).has("interpretation"));
        assertFalse(catalog.facts(second).has("notes"));
        assertFalse(catalog.facts(second).has("report"));
    }

    @Test
    void validityWarningsAndMbtiTiesAreExplained() throws Exception {
        JSONObject result = catalog.render(new JSONObject().put("id", "RCMAS"), new JSONObject().put("total", 20)
            .put("flags", new JSONObject().put("responseValidity", true)));
        assertTrue(result.getString("interpretation").startsWith("پاسخ‌ها نشانه‌ای"));
        JSONObject mbti = catalog.render(new JSONObject().put("id", "MBTI"), new JSONObject().put("type", "INFP")
            .put("dimensions", new JSONObject().put("I", 3).put("E", 3)));
        assertTrue(mbti.getJSONArray("notes").toString().contains("برابر"));
    }

    @Test
    void legacyRavenUsesSnapshotPracticeMetadataAndDoesNotInventAnAge() throws Exception {
        JSONObject exam = new JSONObject().put("id", "proRaven").put("questions", new JSONArray()
            .put(new JSONObject().put("practice", true)).put(new JSONObject()));
        JSONObject rendered = catalog.render(exam, new JSONObject().put("total", 1)
            .put("dimensions", new JSONObject().put("هوش‌بهر", 100)));
        assertTrue(rendered.getString("interpretation").contains("از 1 سؤال"));
        assertTrue(rendered.getString("interpretation").contains("سن ثبت‌شده ثبت نشده"));
        assertTrue(rendered.getJSONArray("notes").toString().contains("تمرینی"));
    }

    @Test
    void differentAnxietyBandsOfferDifferentRecommendations() throws Exception {
        JSONObject exam = new JSONObject().put("id", "beckAnxiety");
        JSONObject low = catalog.render(exam, new JSONObject().put("total", 0));
        JSONObject high = catalog.render(exam, new JSONObject().put("total", 40));
        assertNotEquals(low.getJSONObject("report").getJSONArray("recommendations").toString(),
            high.getJSONObject("report").getJSONArray("recommendations").toString());
    }

    @Test
    void catalogRejectsMissingExamsAndBrokenReferences() throws Exception {
        Field field = PsychologyInterpretation.class.getDeclaredField("catalog");
        field.setAccessible(true);
        JSONObject source = (JSONObject) field.get(catalog);
        Method validate = PsychologyInterpretation.class.getDeclaredMethod("validateCatalog");
        validate.setAccessible(true);
        source.getJSONObject("presets").getJSONObject("maintain").getJSONArray("books").put("missing-book");
        assertThrows(ReflectiveOperationException.class, () -> validate.invoke(catalog));
        source.getJSONObject("interpretations").remove("childRaven");
        assertThrows(ReflectiveOperationException.class, () -> validate.invoke(catalog));
    }
}
