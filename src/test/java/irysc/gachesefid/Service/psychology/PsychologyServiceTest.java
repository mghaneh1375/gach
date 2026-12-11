package irysc.gachesefid.Service.psychology;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import irysc.gachesefid.Dto.psychology.PsychologySettingsRequest;
import irysc.gachesefid.Models.PsychologyExam;
import irysc.gachesefid.Routes.API.Admin.AdminPsychologyAPIRoutes;
import irysc.gachesefid.Utility.Utility;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

class PsychologyServiceTest {

    private final PsychologyService psychologyService = PsychologyFixtures.service();

    Set<String> keys(JSONObject object) {
        Set<String> result = new HashSet<>();
        object.keys().forEachRemaining(k -> result.add((String) k));
        return result;
    }

    JSONObject exam(String id) throws Exception {
        JSONArray exams = PsychologyFixtures.bundle().getJSONArray("exams");
        for (int i = 0; i < exams.length(); i++) if (
            exams.getJSONObject(i).getString("id").equals(id)
        ) return exams.getJSONObject(i);
        throw new IllegalArgumentException(id);
    }

    @Test
    void enumCodesMatchEveryImportedExamAndResolveWithoutCaseSensitivity() throws Exception {
        Set<String> codes = new HashSet<>();
        for (PsychologyExam type : PsychologyExam.values()) {
            assertTrue(codes.add(type.getCode()));
            assertEquals(type, PsychologyExam.fromCode(type.getCode()).orElseThrow());
            assertEquals(type, PsychologyExam.fromCode(type.getCode().toUpperCase(Locale.ROOT)).orElseThrow());
        }
        JSONArray definitions = PsychologyFixtures.bundle().getJSONArray("exams");
        assertEquals(definitions.length(), codes.size());
        for (int i = 0; i < definitions.length(); i++) assertTrue(
            codes.remove(definitions.getJSONObject(i).getString("id"))
        );
        assertTrue(codes.isEmpty());
        assertTrue(PsychologyExam.fromCode("futureExam").isEmpty());
        assertTrue(PsychologyExam.fromCode(null).isEmpty());
    }

    @Test
    void importedQuestionsAreCompleteAndUnique() throws Exception {
        JSONArray exams = PsychologyFixtures.bundle().getJSONArray("exams");
        Set<String> ids = new HashSet<>();
        assertEquals(18, exams.length());
        assertEquals(4, exam(PsychologyExam.CUSTOM.getCode()).getInt("questionCount"));
        assertTrue(
            exam(PsychologyExam.CUSTOM.getCode())
                .getJSONArray("questions")
                .getJSONObject(0)
                .getString("text")
                .contains("رشته تحصیلی")
        );
        for (int i = 0; i < exams.length(); i++) {
            JSONObject e = exams.getJSONObject(i);
            assertTrue(ids.add(e.getString("id")));
            JSONArray qs = e.getJSONArray("questions");
            assertEquals(e.getInt("questionCount"), qs.length());
            Set<String> qids = new HashSet<>();
            for (int j = 0; j < qs.length(); j++) {
                JSONObject q = qs.getJSONObject(j);
                assertTrue(qids.add(q.getString("id")));
                assertTrue(q.getJSONArray("choices").length() > 0);
            }
        }
    }

    @Test
    void matchesOriginalPhpScoringLoops() throws Exception {
        JSONArray fixtures;
        try (InputStream in = getClass().getResourceAsStream("/psychology-golden.json")) {
            fixtures = new JSONArray(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        for (int i = 0; i < fixtures.length(); i++) {
            JSONObject f = fixtures.getJSONObject(i),
                result = psychologyService.validate(
                    exam(f.getString("id")),
                    new JSONObject().put("answers", f.getJSONObject("answers"))
                ),
                expected = f.getJSONObject("expected");
            if (expected.has("mark")) assertEquals(expected.getInt("mark"), result.getInt("total"), f.getString("id"));
            List<Integer> actual = new ArrayList<>();
            JSONObject dimensions = result.getJSONObject("dimensions");
            for (String k : keys(dimensions)) actual.add(dimensions.getInt(k));
            Collections.sort(actual);
            List<Integer> want = new ArrayList<>();
            for (String k : keys(expected))
                if (!k.equals("mark")) {
                    if (expected.opt(k) instanceof JSONArray) {
                        JSONArray arr = expected.getJSONArray(k);
                        for (int j = 0; j < arr.length(); j++) want.add(arr.getInt(j));
                    } else want.add(expected.getInt(k));
                }
            Collections.sort(want);
            assertEquals(want, actual, f.getString("id"));
        }
    }

    @Test
    void rejectsIncompleteAndInvalidAnswers() throws Exception {
        JSONObject e = exam(PsychologyExam.GHQ.getCode());
        assertThrows(ResponseStatusException.class, () -> psychologyService.validate(e, new JSONObject()));
        JSONObject answers = new JSONObject();
        for (int i = 1; i <= 28; i++) answers.put(String.valueOf(i), 1);
        answers.put("1", 1.5);
        assertThrows(ResponseStatusException.class, () ->
            psychologyService.validate(e, new JSONObject().put("answers", answers))
        );
        answers.put("1", 6);
        assertThrows(ResponseStatusException.class, () ->
            psychologyService.validate(e, new JSONObject().put("answers", answers))
        );
        JSONObject raven = exam(PsychologyExam.CHILD_RAVEN.getCode());
        assertThrows(ResponseStatusException.class, () -> psychologyService.validate(raven, new JSONObject()));
    }

    @Test
    void mbtiTieAndNeoAllChoicesHaveRules() throws Exception {
        JSONObject mbti = exam(PsychologyExam.MBTI.getCode()),
            answers = new JSONObject();
        JSONArray qs = mbti.getJSONArray("questions");
        for (int i = 0; i < qs.length(); i++) answers.put(qs.getJSONObject(i).getString("id"), 1);
        JSONObject result = psychologyService.validate(mbti, new JSONObject().put("answers", answers));
        assertEquals(4, result.getString("type").length());
        JSONObject neo = exam(PsychologyExam.NEO.getCode());
        JSONArray rules = neo.getJSONObject("rules").getJSONArray("marks");
        for (int i = 0; i < neo.getJSONArray("questions").length(); i++) for (int choice = 1; choice <= 5; choice++) {
            int id = Integer.parseInt(neo.getJSONArray("questions").getJSONObject(i).getString("id"));
            boolean found = false;
            for (int j = 0; j < rules.length(); j++) if (
                rules.getJSONArray(j).getInt(1) == id && rules.getJSONArray(j).getInt(3) == choice
            ) found = true;
            assertTrue(found, "Missing NEO rule for " + id + ":" + choice);
        }
    }

    JSONObject constantAnswers(JSONObject exam, int value) throws Exception {
        JSONObject answers = new JSONObject();
        JSONArray qs = exam.getJSONArray("questions");
        for (int i = 0; i < qs.length(); i++) answers.put(qs.getJSONObject(i).getString("id"), value);
        return new JSONObject().put("answers", answers);
    }

    @Test
    void hollandTiesAndChildAnxietyThresholds() throws Exception {
        JSONObject holland = exam(PsychologyExam.HOLLAND.getCode());
        JSONObject none = psychologyService.validate(holland, constantAnswers(holland, -1));
        assertEquals(6.0, none.getJSONObject("education").getDouble("علوم ریاضی"), 0.00001);
        assertEquals(5.0, none.getJSONObject("education").getDouble("صنعت"), 0.00001);
        JSONObject all = psychologyService.validate(holland, constantAnswers(holland, 1));
        assertEquals(none.getJSONObject("education").toString(), all.getJSONObject("education").toString());
        JSONObject child = exam(PsychologyExam.RCMAS.getCode());
        JSONObject no = psychologyService.validate(child, constantAnswers(child, -1));
        assertEquals(0, no.getInt("total"));
        assertFalse(no.getJSONObject("flags").getBoolean("neededAttention"));
        JSONObject yes = psychologyService.validate(child, constantAnswers(child, 1));
        assertEquals(37, yes.getInt("total"));
        assertTrue(yes.getJSONObject("flags").getBoolean("responseValidity"));
    }

    @Test
    void movedAdminRoutesBindRequestsAndDelegateToServices() throws Exception {
        PsychologyService service = mock(PsychologyService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AdminPsychologyAPIRoutes(service)).build();
        String id = PsychologyExam.GHQ.getCode();
        doReturn(new JSONObject().put("price", 500)).when(service).metadata(id, true);
        doReturn(new JSONObject().put("price", 600)).when(service).save(eq(id), any(PsychologySettingsRequest.class));
        doReturn(new JSONObject().put("total", 0)).when(service).reports(id, "complete", "student", 2, 10L, 20L);
        doReturn(new JSONObject().put("id", "attempt")).when(service).report(new ObjectId("507f1f77bcf86cd799439011"));
        doReturn(true).when(service).removeMedia(id, "cover");
        doReturn(id + ":cover")
            .when(service)
            .uploadMedia(eq(id), eq("cover"), any(MultipartFile.class));
        doReturn(
            ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(new byte[] { 1, 2 })
        )
            .when(service)
            .adminQuestionImage(id, "1");
        mvc.perform(get("/admin/psychology/{id}/settings", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.price").value(500));
        mvc.perform(
            put("/admin/psychology/{id}/settings", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"price\":600}")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.price").value(600));
        mvc.perform(
            get("/admin/psychology/{id}/participants", id)
                .param("status", "complete")
                .param("user", "student")
                .param("page", "2")
                .param("from", "10")
                .param("to", "20")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get("/admin/psychology/attempts/{key}", "507f1f77bcf86cd799439011"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value("attempt"));
        mvc.perform(delete("/admin/psychology/{id}/media/cover", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").value(true));
        mvc.perform(
            multipart("/admin/psychology/{id}/media/cover", id).file(
                new MockMultipartFile("file", "cover.png", "image/png", new byte[] { 1, 2 })
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").value(id + ":cover"));
        mvc.perform(get("/admin/psychology/{id}/questions/1/image", id))
            .andExpect(status().isOk())
            .andExpect(content().bytes(new byte[] { 1, 2 }));
        verify(service).reports(id, "complete", "student", 2, 10L, 20L);
        verify(service).uploadMedia(eq(id), eq("cover"), any(MultipartFile.class));
    }

    @Test
    void standardResponseOverloadPreservesEnvelope() throws Exception {
        JSONObject body = new JSONObject().put("rows", new JSONArray()).put("total", 0);
        JSONObject previous = new JSONObject(Utility.generateSuccessMsg("data", body));
        JSONObject current = new JSONObject(Utility.generateSuccessMsg(body));
        assertEquals(previous.toString(), current.toString());
    }
}
