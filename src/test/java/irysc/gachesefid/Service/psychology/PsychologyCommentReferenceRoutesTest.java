package irysc.gachesefid.Service.psychology;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import irysc.gachesefid.Controllers.CommentController;
import irysc.gachesefid.Models.CommentSection;
import irysc.gachesefid.Routes.API.CommentAPIRoutes;
import irysc.gachesefid.Routes.API.PublicCommentAPIRoutes;
import irysc.gachesefid.Routes.ErrorHandler;
import javax.servlet.http.HttpServletRequest;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PsychologyCommentReferenceRoutesTest {

    private final ObjectId user = new ObjectId();
    private CommentController comments;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        comments = mock(CommentController.class);
        CommentAPIRoutes routes = new CommentAPIRoutes(comments) {
            @Override
            protected ObjectId getUserId(HttpServletRequest request) {
                return user;
            }
        };
        mvc = MockMvcBuilders.standaloneSetup(routes, new PublicCommentAPIRoutes())
            .setControllerAdvice(new ErrorHandler())
            .build();
    }

    @Test
    void commentEndpointsRejectExamCodesAsReferenceIds() throws Exception {
        mvc.perform(
            post("/comment/manage/write/GHQ/psychology")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"نظر آزمایشی\"}")
        ).andExpect(status().isBadRequest());
        mvc.perform(get("/comment/public/getComments/GHQ/psychology/1")).andExpect(status().isBadRequest());
        mvc.perform(get("/comment/public/getCommentsCount/GHQ/psychology")).andExpect(status().isBadRequest());
        verifyNoInteractions(comments);
    }

    @Test
    void commentCreationPassesTheExamObjectIdDirectlyToTheController() throws Exception {
        ObjectId examId = new ObjectId();
        String section = CommentSection.PSYCHOLOGY.getName();
        when(comments.writeComment(user, examId, section, "نظر آزمایشی")).thenReturn("{\"status\":\"ok\"}");
        mvc.perform(
            post("/comment/manage/write/{refId}/{section}", examId.toHexString(), section)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"نظر آزمایشی\"}")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ok"));
        verify(comments).writeComment(user, examId, section, "نظر آزمایشی");
    }
}
