package irysc.gachesefid.Controllers.Ticket;

import static irysc.gachesefid.Main.GachesefidApplication.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import irysc.gachesefid.DB.PsychologyExamRepository;
import irysc.gachesefid.DB.TicketRepository;
import irysc.gachesefid.Models.Access;
import irysc.gachesefid.Models.PsychologyExam;
import irysc.gachesefid.Models.TicketSection;
import java.util.List;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PsychologyTicketTest {

    private PsychologyExamRepository previousExams;
    private TicketRepository previousTickets;
    private final ObjectId examId = new ObjectId();
    private final ObjectId ticketId = new ObjectId();
    private final ObjectId userId = new ObjectId();
    private final String code = PsychologyExam.GHQ.getCode();
    private Document exam;

    @BeforeEach
    void setup() {
        previousExams = psychologyExamRepository;
        previousTickets = ticketRepository;
        psychologyExamRepository = mock(PsychologyExamRepository.class);
        ticketRepository = mock(TicketRepository.class);
        exam = new Document("_id", examId).append("code", code).append("title", "آزمون سلامت عمومی");
        when(psychologyExamRepository.findById(examId)).thenReturn(exam);
        when(ticketRepository.insertOneWithReturnId(any(Document.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Document.class).put("_id", ticketId);
            return ticketId;
        });
    }

    @AfterEach
    void cleanup() {
        psychologyExamRepository = previousExams;
        ticketRepository = previousTickets;
    }

    private JSONObject request() throws Exception {
        return new JSONObject()
            .put("section", TicketSection.PSYCHOLOGY.getName())
            .put("title", "پشتیبانی آزمون")
            .put("description", "پرسش درباره آزمون");
    }

    private String insert(JSONObject input) {
        return TicketController.insert(List.of(Access.STUDENT.getName()), userId, input);
    }

    private Document stored(JSONObject input) throws Exception {
        JSONObject result = new JSONObject(insert(input));
        assertEquals("ok", result.getString("status"));
        assertEquals(ticketId.toHexString(), result.getJSONObject("ticket").getString("id"));
        ArgumentCaptor<Document> document = ArgumentCaptor.forClass(Document.class);
        verify(ticketRepository).insertOneWithReturnId(document.capture());
        return document.getValue();
    }

    @Test
    void objectIdReferenceIsUsedForStorageAndRendering() throws Exception {
        Document ticket = stored(request().put("refId", examId.toHexString()));
        assertEquals(examId, ticket.getObjectId("ref_id"));
        assertFalse(ticket.containsKey("exam_code"));
        assertEquals(
            exam.getString("title"),
            Utilities.fillJSON(ticket, false, false, false, true, false).getString("ref")
        );
        verify(psychologyExamRepository).findById(examId);
    }

    @Test
    void otherTicketSectionsKeepTheirObjectIdReference() throws Exception {
        ObjectId ref = new ObjectId();
        Document ticket = stored(
            request().put("section", TicketSection.CLASS.getName()).put("refId", ref.toHexString())
        );
        assertEquals(ref, ticket.getObjectId("ref_id"));
        assertFalse(ticket.containsKey("exam_code"));
        verifyNoInteractions(psychologyExamRepository);
    }

    @Test
    void psychologyTicketWithoutAnExamReferenceRemainsAllowed() throws Exception {
        Document ticket = stored(request());
        assertFalse(ticket.containsKey("ref_id"));
        assertFalse(ticket.containsKey("exam_code"));
        verifyNoInteractions(psychologyExamRepository);
    }
}
