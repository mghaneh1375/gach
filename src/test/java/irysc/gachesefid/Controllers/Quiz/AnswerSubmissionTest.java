package irysc.gachesefid.Controllers.Quiz;

import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.entity.quiz.separated.*;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnswerSubmissionTest {
    private IRYSCQuizRepository repository;
    private ExamRecord record;
    private final ObjectId exam = new ObjectId(), user = new ObjectId();

    @BeforeEach void setup() {
        repository = mock(IRYSCQuizRepository.class);
        record = new ExamRecord();
        record.getMetadata().setId(exam);
        record.getMetadata().setVisibility(true);
        record.getMetadata().setDuration(60);
        ExamQuestions questions = new ExamQuestions();
        questions.setAnswers(new Binary(new byte[] {0, 65, 66, -1}));
        record.getMetadata().setQuestions(questions);
        ExamStudent student = new ExamStudent();
        student.setId(user);
        record.setStudents(new ArrayList<>(List.of(student)));
        when(repository.attempt(exam, user)).thenAnswer(call -> record.copy());
        doAnswer(call -> {
            record.getStudents().get(0).setAttempt(StorageModel.copy(call.getArgument(1)));
            return null;
        }).when(repository).saveAttempt(any(), any());
    }

    private JSONObject request(long revision, String id) throws Exception {
        return new JSONObject().put("baseRevision", revision).put("requestId", id);
    }

    private JSONObject submit(JSONObject request) throws Exception {
        return new JSONObject(ExamAttemptController.storeAnswers(repository, exam, user, new JSONArray("[1,2]"), request));
    }

    @Test void requiresRevisionAndRejectsStaleSubmissions() throws Exception {
        assertEquals("INVALID_SUBMISSION", submit(new JSONObject()).getString("code"));
        assertNull(record.getStudents().get(0).getAttempt().getAnswersRevision());
        assertTrue(submit(request(0, "first")).getBoolean("saved"));
        assertEquals(1L, record.getStudents().get(0).getAttempt().getAnswersRevision());
        assertEquals("CONFLICT", submit(request(0, "stale")).getString("code"));
        assertEquals("INVALID_SUBMISSION", submit(new JSONObject()).getString("code"));
    }

    @Test void duplicateRequestIsAcknowledgedWithoutIncrementingRevision() throws Exception {
        JSONObject request = request(0, "same");
        assertTrue(submit(request).getBoolean("saved"));
        JSONObject duplicate = submit(request);
        assertTrue(duplicate.getBoolean("saved"));
        assertEquals(1L, duplicate.getLong("revision"));
        assertEquals(1L, record.getStudents().get(0).getAttempt().getAnswersRevision());
        verify(repository, times(1)).saveAttempt(any(), any());
    }

    @Test void fractionalAndMissingRevisionsAreRejected() throws Exception {
        assertEquals("INVALID_SUBMISSION", submit(request(0, "bad").put("baseRevision", 0.5)).getString("code"));
        verify(repository, never()).saveAttempt(any(), any());
    }

    @Test void olderRequestConflictsAfterANewerSave() throws Exception {
        assertTrue(submit(request(0, "first")).getBoolean("saved"));
        assertTrue(submit(request(1, "second")).getBoolean("saved"));
        JSONObject response = submit(request(0, "first"));
        assertEquals("CONFLICT", response.getString("code"));
        assertTrue(response.getString("msg").contains("پاسخ‌ها"));
        assertEquals(2L, record.getStudents().get(0).getAttempt().getAnswersRevision());
    }

    @Test void requestIdMustBeAString() throws Exception {
        JSONObject response = submit(request(0, "unused").put("requestId", 42));
        assertEquals("INVALID_SUBMISSION", response.getString("code"));
        assertTrue(response.getString("msg").contains("شناسه"));
        assertNull(record.getStudents().get(0).getAttempt().getAnswersRevision());
    }
}
