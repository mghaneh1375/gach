package irysc.gachesefid.Service.psychology;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import irysc.gachesefid.Dto.psychology.PsychologySettingsRequest;
import irysc.gachesefid.Routes.API.Admin.AdminPsychologyAPIRoutes;
import irysc.gachesefid.Routes.API.PsychologyRoutes;
import irysc.gachesefid.Routes.ErrorHandler;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PsychologyRequestValidationTest {

    private PsychologyService service;
    private PsychologyCheckout checkout;
    private MockMvc mvc;
    private final ObjectId user = new ObjectId();

    @BeforeEach
    void setup() {
        service = mock(PsychologyService.class);
        checkout = mock(PsychologyCheckout.class);
        PsychologyRoutes student = new PsychologyRoutes(service, checkout) {
            @Override
            protected ObjectId getUserId(HttpServletRequest request) {
                return user;
            }
        };
        mvc = MockMvcBuilders.standaloneSetup(student, new AdminPsychologyAPIRoutes(service))
            .setControllerAdvice(new ErrorHandler())
            .build();
    }

    @Test
    void mineAndAttemptRoutesBindObjectIdsAndUseTheTokenUser() throws Exception {
        ObjectId attemptId = new ObjectId("507f1f77bcf86cd799439011");
        doReturn(new JSONArray()).when(service).mine(user);
        doReturn(new JSONObject().put("id", attemptId.toHexString())).when(service).attempt(attemptId, user);
        doReturn(new JSONObject().put("status", "complete"))
            .when(service)
            .saveAnswers(eq(attemptId), eq(user), any(JSONObject.class), eq(true));
        mvc.perform(get("/psychology/mine")).andExpect(status().isOk()).andExpect(jsonPath("$.data").isArray());
        mvc.perform(get("/psychology/attempts/{id}", attemptId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(attemptId.toHexString()));
        mvc.perform(
            post("/psychology/attempts/{id}/complete", attemptId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answers\":{\"1\":1}}")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("complete"));
        verify(service).mine(user);
        verify(service).attempt(attemptId, user);
        verify(service).saveAnswers(eq(attemptId), eq(user), any(JSONObject.class), eq(true));
    }

    @Test
    void ratingIsRequiredAndMustBeAnIntegerFromOneToFive() throws Exception {
        for (String body : List.of(
            "{}",
            "{\"rate\":null}",
            "{\"rate\":0}",
            "{\"rate\":6}",
            "{\"rate\":3.5}",
            "{\"rate\":\"3\"}",
            "{\"rate\":true}",
            "{\"rate\":2147483648}"
        )) {
            mvc.perform(
                put("/psychology/exams/GHQ/rate").contentType(MediaType.APPLICATION_JSON).content(body)
            ).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service, checkout);
        doReturn(new JSONObject().put("rate", 4)).when(service).rate("GHQ", user, 4);
        mvc.perform(put("/psychology/exams/GHQ/rate").contentType(MediaType.APPLICATION_JSON).content("{\"rate\":4.0}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.rate").value(4));
        verify(service).rate("GHQ", user, 4);
    }

    @Test
    void checkoutDeclaresOptionalFieldsWithoutChangingEmptyCodeOrWalletDefaults() throws Exception {
        for (String body : List.of(
            "{\"off\":123}",
            "{\"off\":null}",
            "{\"useWallet\":\"true\"}",
            "{\"useWallet\":0}",
            "{\"useWallet\":null}",
            "{\"age\":9.5}",
            "{\"age\":\"9\"}",
            "{\"age\":null}"
        )) {
            mvc.perform(
                post("/psychology/exams/GHQ/checkout").contentType(MediaType.APPLICATION_JSON).content(body)
            ).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service, checkout);
        doReturn("{\"status\":\"ok\",\"data\":{}}").when(checkout).buy(eq("GHQ"), eq(user), any(JSONObject.class));
        mvc.perform(
            post("/psychology/exams/GHQ/checkout").contentType(MediaType.APPLICATION_JSON).content("{}")
        ).andExpect(status().isOk());
        mvc.perform(
            post("/psychology/exams/GHQ/checkout")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"off\":\"\",\"useWallet\":false,\"age\":9}")
        ).andExpect(status().isOk());
        ArgumentCaptor<JSONObject> input = ArgumentCaptor.forClass(JSONObject.class);
        verify(checkout, times(2)).buy(eq("GHQ"), eq(user), input.capture());
        assertEquals(0, input.getAllValues().get(0).length());
        assertEquals("", input.getAllValues().get(1).getString("off"));
        assertFalse(input.getAllValues().get(1).getBoolean("useWallet"));
        assertEquals(9, input.getAllValues().get(1).getInt("age"));
    }

    @Test
    void saveAndCompleteRequireAnAnswerMapWithIntegerValues() throws Exception {
        for (String path : List.of("answers", "complete")) {
            for (String body : List.of(
                "{}",
                "{\"answers\":null}",
                "{\"answers\":[]}",
                "{\"answers\":{\"1\":null}}",
                "{\"answers\":{\"1\":1.5}}",
                "{\"answers\":{\"1\":\"1\"}}",
                "{\"answers\":{\"1\":true}}",
                "{\"answers\":{\"\":1}}"
            )) {
                mvc.perform(
                    (path.equals("answers")
                        ? put("/psychology/attempts/507f1f77bcf86cd799439011/answers")
                        : post("/psychology/attempts/507f1f77bcf86cd799439011/complete")
                    )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                ).andExpect(status().isBadRequest());
            }
        }
        verifyNoInteractions(service, checkout);
        doReturn(new JSONObject())
            .when(service)
            .saveAnswers(eq(new ObjectId("507f1f77bcf86cd799439011")), eq(user), any(JSONObject.class), anyBoolean());
        mvc.perform(
            put("/psychology/attempts/507f1f77bcf86cd799439011/answers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answers\":{\"1\":-1,\"2\":1.0}}")
        ).andExpect(status().isOk());
        mvc.perform(
            post("/psychology/attempts/507f1f77bcf86cd799439011/complete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answers\":{}}")
        ).andExpect(status().isOk());
        ArgumentCaptor<JSONObject> input = ArgumentCaptor.forClass(JSONObject.class);
        verify(service).saveAnswers(eq(new ObjectId("507f1f77bcf86cd799439011")), eq(user), input.capture(), eq(false));
        assertEquals(-1, input.getValue().getInt("1"));
        assertEquals(1, input.getValue().getInt("2"));
        verify(service).saveAnswers(
            eq(new ObjectId("507f1f77bcf86cd799439011")),
            eq(user),
            any(JSONObject.class),
            eq(true)
        );
    }

    @Test
    void adminPreviewRequiresAnswersAndAcceptsOnlyAnIntegerAge() throws Exception {
        for (String body : List.of("{}", "{\"age\":9}", "{\"answers\":[]}", "{\"answers\":{\"1\":1},\"age\":9.2}")) {
            mvc.perform(
                post("/admin/psychology/childRaven/preview").contentType(MediaType.APPLICATION_JSON).content(body)
            ).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service, checkout);
        doReturn(new JSONObject()).when(service).preview(eq("childRaven"), any(JSONObject.class));
        mvc.perform(
            post("/admin/psychology/childRaven/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answers\":{\"1\":1},\"age\":9}")
        ).andExpect(status().isOk());
        ArgumentCaptor<JSONObject> input = ArgumentCaptor.forClass(JSONObject.class);
        verify(service).preview(eq("childRaven"), input.capture());
        assertEquals(9, input.getValue().getInt("age"));
        assertEquals(1, input.getValue().getJSONObject("answers").getInt("1"));
    }

    @Test
    void settingsValidatePriceAndNestedFaqFieldsBeforeCallingService() throws Exception {
        for (String body : List.of(
            "{\"price\":-1}",
            "{\"price\":200000001}",
            "{\"price\":12.5}",
            "{\"price\":\"12\"}",
            "{\"price\":null}",
            "{\"visibility\":\"false\"}",
            "{\"digest\":3}",
            "{\"faq\":{}}",
            "{\"faq\":[null]}",
            "{\"faq\":[{}]}",
            "{\"faq\":[{\"question\":\" \",\"answer\":\"answer\"}]}",
            "{\"faq\":[{\"question\":\"question\",\"answer\":\"answer\",\"priority\":1.5}]}"
        )) {
            mvc.perform(
                put("/admin/psychology/GHQ/settings").contentType(MediaType.APPLICATION_JSON).content(body)
            ).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service, checkout);
    }

    @Test
    void settingsKeepPartialUpdatesEmptyTextAndExistingAdminMetadataEchoCompatible() throws Exception {
        doReturn(new JSONObject()).when(service).save(eq("GHQ"), any(PsychologySettingsRequest.class));
        mvc.perform(
            put("/admin/psychology/GHQ/settings")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"digest\":\"\",\"introduction\":\"\",\"price\":0,\"visibility\":false,\"id\":\"GHQ\",\"rateCount\":4,\"faq\":[{\"question\":\"question\",\"answer\":\"answer\",\"visibility\":false,\"priority\":0}]}"
                )
        ).andExpect(status().isOk());
        mvc.perform(
            put("/admin/psychology/GHQ/settings").contentType(MediaType.APPLICATION_JSON).content("{}")
        ).andExpect(status().isOk());
        ArgumentCaptor<PsychologySettingsRequest> input = ArgumentCaptor.forClass(PsychologySettingsRequest.class);
        verify(service, times(2)).save(eq("GHQ"), input.capture());
        PsychologySettingsRequest settings = input.getAllValues().get(0);
        assertEquals("", settings.getDigest());
        assertFalse(settings.getVisibility());
        assertEquals(0, settings.getPrice());
        assertNull(settings.getSlug());
        assertEquals(0, settings.getFaq().get(0).getPriority());
        assertEquals(new PsychologySettingsRequest(), input.getAllValues().get(1));
    }

    @Test
    void malformedJsonIsRejectedByBindingWithoutReachingBusinessLogic() throws Exception {
        for (String body : List.of("not-json", "[]", "null"))
            mvc.perform(
                put("/psychology/exams/GHQ/rate").contentType(MediaType.APPLICATION_JSON).content(body)
            ).andExpect(status().isBadRequest());
        verifyNoInteractions(service, checkout);
    }
}
