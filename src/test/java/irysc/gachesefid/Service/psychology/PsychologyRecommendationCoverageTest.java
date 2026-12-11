package irysc.gachesefid.Service.psychology;

import static org.junit.jupiter.api.Assertions.*;

import irysc.gachesefid.Models.PsychologyExam;
import irysc.gachesefid.Service.psychology.validation.PsychologyExamValidators;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class PsychologyRecommendationCoverageTest {

    @Test
    void thousandsOfProfilesReachTheExpandedLibraryWithStableSuitableSelections() throws Exception {
        PsychologyInterpretation renderer = new PsychologyInterpretation();
        JSONObject catalog = new JSONObject(Files.readString(Path.of("src/main/resources/psychology/student-exploration-v1.json")));
        Map<String, JSONObject> definitions = new HashMap<>();
        JSONArray imported = PsychologyFixtures.bundle().getJSONArray("exams");
        for (int i = 0; i < imported.length(); i++) definitions.put(imported.getJSONObject(i).getString("id"), imported.getJSONObject(i));
        Map<String, Set<String>> used = new TreeMap<>();
        Set<String> combinations = new HashSet<>();
        Random random = new Random(20261113);
        PsychologyExam[] exams = PsychologyExam.values();
        for (int sample = 0; sample < 4096; sample++) {
            String code = exams[sample % exams.length].getCode();
            JSONObject exam = definitions.get(code);
            JSONArray questions = exam.getJSONArray("questions");
            int[] answers = new int[questions.length()];
            int pattern = sample / exams.length;
            for (int q = 0; q < answers.length; q++) {
                JSONArray choices = questions.getJSONObject(q).getJSONArray("choices");
                int choice = pattern % 16 == 0 ? 0 : pattern % 16 == 1 ? choices.length() - 1 : random.nextInt(choices.length());
                answers[q] = choices.getJSONObject(choice).getInt("value");
            }
            Integer age = null;
            if (exam.has("ageRange")) {
                JSONObject range = exam.getJSONObject("ageRange");
                age = range.getInt("min") + random.nextInt(range.getInt("max") - range.getInt("min") + 1);
            }
            JSONObject scores = PsychologyExamValidators.resolve(exam).validate(exam, answers, age);
            JSONObject dimensions = scores.getJSONObject("dimensions");
            String original = scores.toString();
            JSONObject result = renderer.render(exam, scores);
            JSONArray recommendations = result.getJSONObject("report").getJSONArray("recommendations");
            assertTrue(recommendations.length() >= 3, code);
            Set<String> ids = new HashSet<>();
            List<String> combination = new ArrayList<>();
            for (int i = 0; i < recommendations.length(); i++) {
                JSONObject item = recommendations.getJSONObject(i);
                String id = item.getString("id");
                assertTrue(ids.add(id), "Duplicate recommendation: " + id);
                used.computeIfAbsent(item.getString("kind"), ignored -> new TreeSet<>()).add(id);
                combination.add(id);
                assertFalse(item.getString("action").isBlank());
                assertFalse(item.getString("reason").contains("{"));
                JSONArray stages = item.getJSONArray("stages");
                Set<String> stageNames = new HashSet<>();
                for (int j = 0; j < stages.length(); j++) stageNames.add(stages.getString(j));
                if (code.equals("childRaven")) assertTrue(stageNames.contains("primary"), id);
                else if (!scores.has("age")) assertTrue(stageNames.containsAll(List.of("middle", "high")), id);
            }
            combinations.add(String.join(",", combination));
            assertEquals(original, scores.toString());
            if (sample % 128 == 0) {
                JSONObject reversed = new JSONObject();
                List<String> names = new ArrayList<>();
                dimensions.keys().forEachRemaining(name -> names.add((String) name));
                Collections.reverse(names);
                for (String name : names) reversed.put(name, dimensions.get(name));
                JSONObject reordered = new JSONObject(scores.toString()).put("dimensions", reversed);
                assertEquals(recommendations.toString(), renderer.render(exam, reordered).getJSONObject("report").getJSONArray("recommendations").toString());
            }
        }
        JSONObject report = new JSONObject().put("generatedAnswerProfileCount", 4096).put("distinctRecommendationCombinations", combinations.size());
        for (Map.Entry<String, Set<String>> entry : used.entrySet()) report.put(entry.getKey(), new JSONArray(entry.getValue()));
        Files.writeString(Path.of("target/psychology-recommendation-coverage.json"), report.toString(2), StandardCharsets.UTF_8);
        Map<String, Integer> expectedCounts = new HashMap<>();
        JSONArray resources = catalog.getJSONArray("resources");
        for (int i = 0; i < resources.length(); i++) expectedCounts.merge(resources.getJSONObject(i).getString("kind"), 1, Integer::sum);
        expectedCounts.put("activity", catalog.getJSONArray("activities").length());
        for (Map.Entry<String, Integer> expected : expectedCounts.entrySet()) assertEquals(expected.getValue().intValue(), used.get(expected.getKey()).size(), "Unreachable " + expected.getKey() + " entries: " + report);
        assertTrue(combinations.size() >= 750, "Only " + combinations.size() + " combinations reached");
    }

    @Test
    void hollandInterestsAndMbtiPreferencesSelectRelevantTopics() throws Exception {
        PsychologyInterpretation renderer = new PsychologyInterpretation();
        JSONObject technical = new JSONObject().put("dimensions", new JSONObject().put("واقع‌گرا", 30).put("جستجوگر", 20).put("هنری", 1));
        JSONArray recommendations = renderer.render(new JSONObject().put("id", "haland"), technical).getJSONObject("report").getJSONArray("recommendations");
        for (int i = 0; i < recommendations.length(); i++) assertTrue(Set.of("technical", "analytical").contains(recommendations.getJSONObject(i).getString("topic")));
        JSONObject artistic = new JSONObject().put("dimensions", new JSONObject().put("واقع‌گرا", 1).put("جستجوگر", 20).put("هنری", 30));
        assertNotEquals(recommendations.toString(), renderer.render(new JSONObject().put("id", "haland"), artistic).getJSONObject("report").getJSONArray("recommendations").toString());
        JSONObject type = new JSONObject().put("type", "INTJ").put("dimensions", new JSONObject());
        recommendations = renderer.render(new JSONObject().put("id", "MBTI"), type).getJSONObject("report").getJSONArray("recommendations");
        for (int i = 0; i < recommendations.length(); i++) assertTrue(Set.of("selfworth", "creative", "analytical", "organization").contains(recommendations.getJSONObject(i).getString("topic")));
    }

    @Test
    void higherSymptomReportsAvoidSensitiveWorks() throws Exception {
        PsychologyInterpretation renderer = new PsychologyInterpretation();
        for (String code : List.of("beckDepression", "beckAnxiety", "CDI", "GHQ", "cannor", "RCMAS")) {
            int start = code.equals("GHQ") ? 64 : code.equals("cannor") ? 51 : code.equals("CDI") ? 20 : code.equals("RCMAS") ? 19 : 30;
            for (int total = start; total < start + 5; total++) {
                JSONObject scores = new JSONObject().put("total", total).put("dimensions", new JSONObject());
                JSONArray recommendations = renderer.render(new JSONObject().put("id", code), scores).getJSONObject("report").getJSONArray("recommendations");
                for (int i = 0; i < recommendations.length(); i++) assertFalse(recommendations.getJSONObject(i).optBoolean("sensitive"));
            }
        }
    }
}
