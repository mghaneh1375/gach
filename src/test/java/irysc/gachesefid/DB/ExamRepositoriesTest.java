package irysc.gachesefid.DB;

import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.Access;
import irysc.gachesefid.Routes.API.ReportAPIRoutes;
import irysc.gachesefid.Routes.API.Quiz.QuizAPIRoutes;
import irysc.gachesefid.Routes.API.Quiz.StudentQuizAPIRoutes;
import irysc.gachesefid.entity.quiz.separated.ExamMetadata;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import static irysc.gachesefid.DB.ExamRepositories.examRepository;
import static irysc.gachesefid.DB.ExamRepositories.separatedExam;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExamRepositoriesTest {
    private IRYSCQuizRepository previousIRYSC, irysc;
    private OpenQuizRepository previousOpen, open;
    private SchoolQuizRepository previousSchool, school;

    @BeforeEach
    void setup() {
        previousIRYSC = GachesefidApplication.iryscQuizRepository;
        previousOpen = GachesefidApplication.openQuizRepository;
        previousSchool = GachesefidApplication.schoolQuizRepository;
        GachesefidApplication.iryscQuizRepository = irysc = mock(IRYSCQuizRepository.class);
        GachesefidApplication.openQuizRepository = open = mock(OpenQuizRepository.class);
        GachesefidApplication.schoolQuizRepository = school = mock(SchoolQuizRepository.class);
    }

    @AfterEach
    void restore() {
        GachesefidApplication.iryscQuizRepository = previousIRYSC;
        GachesefidApplication.openQuizRepository = previousOpen;
        GachesefidApplication.schoolQuizRepository = previousSchool;
    }

    @Test
    void classificationAndResolutionAreCaseInsensitiveAndAgreeForEveryExamType() {
        for (AllKindQuiz type : AllKindQuiz.values()) {
            boolean supported = type == AllKindQuiz.IRYSC || type == AllKindQuiz.OPEN;
            assertEquals(supported, separatedExam(type.name()));
            assertEquals(supported, separatedExam(type.name().toLowerCase(Locale.ROOT)));
            if (!supported) assertThrows(IllegalArgumentException.class, () -> examRepository(type.getName()));
        }
        assertSame(irysc, examRepository("iRySc"));
        assertSame(open, examRepository("OpEn"));
    }

    @Test
    void invalidModesDoNotResolveToAnotherRepository() {
        for (String mode : new String[] {null, "", "unknown", "pdf", "school_pdf"}) {
            assertFalse(separatedExam(mode));
            assertThrows(IllegalArgumentException.class, () -> examRepository(mode));
        }
    }

    @Test
    void registryUsesTheApplicationInstancesAfterInitializationAndReplacement() {
        GachesefidApplication.iryscQuizRepository = null;
        assertTrue(separatedExam("irysc"));
        GachesefidApplication.iryscQuizRepository = irysc;
        assertSame(irysc, examRepository("irysc"));
        IRYSCQuizRepository replacement = mock(IRYSCQuizRepository.class);
        GachesefidApplication.iryscQuizRepository = replacement;
        assertSame(replacement, examRepository("IRYSC"));
    }

    @Test
    void studentLaunchAndAnswerSheetRoutesDispatchToTheRegisteredRepository() throws Exception {
        ObjectId exam = new ObjectId(), user = new ObjectId();
        StudentRoutes routes = new StudentRoutes(user);
        routes.launch(null, "iRySc", exam, null);
        routes.launch(null, "OpEn", exam, null);
        routes.getMyAnswerSheet(null, "IRYSC", exam);
        routes.getMyAnswerSheet(null, "open", exam);
        verify(irysc).attempt(exam, user);
        verify(open).attempt(exam, user);
        verify(irysc).answerSheet(exam, user);
        verify(open).answerSheet(exam, user);
        verifyNoInteractions(school);
    }

    @Test
    void stateReportsUseSeparatedReadersAndPreserveTheSchoolFallback() {
        ObjectId exam = new ObjectId();
        ReportAPIRoutes routes = new ReportAPIRoutes();
        routes.getStateReport("IRYSC", exam);
        routes.getStateReport("OpEn", exam);
        routes.getStateReport("school", exam);
        verify(irysc).report(eq(exam), any(Bson.class));
        verify(open).report(eq(exam), any(Bson.class));
        verify(school).findById(exam);
    }

    @Test
    void managementListsPreserveTheDifferentOpenAndScheduledDateFilters() throws Exception {
        ManagementRoutes admin = new ManagementRoutes(new ObjectId(), List.of(Access.ADMIN.getName()));
        admin.getAll(null, "OPEN", null, null, 100L, 200L, 50L, 90L);
        admin.getAll(null, "irysc", null, null, 100L, 200L, 50L, 90L);
        verify(open).summaries(isNull(), any(Bson.class), any(Bson.class), eq(0), eq(0));
        verify(irysc).summaries(notNull(), any(Bson.class), any(Bson.class), eq(0), eq(0));
        verifyNoInteractions(school);
    }

    @Test
    void participantPurchaseRoutesPreserveOwnerAndAdminAccessChecks() throws Exception {
        ObjectId exam = new ObjectId(), owner = new ObjectId(), viewer = new ObjectId();
        ExamMetadata metadata = new ExamMetadata();
        metadata.setId(exam);
        metadata.setCreatedBy(owner);
        when(open.immutableMetadata(exam)).thenReturn(ImmutableExamMetadata.from(metadata));
        when(open.purchases(exam)).thenReturn(List.of());
        ManagementRoutes student = new ManagementRoutes(viewer, List.of(Access.STUDENT.getName()));
        assertEquals("nok", new JSONObject(student.participantPurchases(null, exam, "OPEN")).getString("status"));
        verify(open, never()).purchases(exam);
        ManagementRoutes admin = new ManagementRoutes(viewer, List.of(Access.ADMIN.getName()));
        assertEquals("ok", new JSONObject(admin.participantPurchases(null, exam, "open")).getString("status"));
        verify(open).purchases(exam);
        verifyNoInteractions(irysc, school);
    }

    private static final class StudentRoutes extends StudentQuizAPIRoutes {
        private final ObjectId user;
        StudentRoutes(ObjectId user) { this.user = user; }
        @Override protected ObjectId getUserId(HttpServletRequest request) { return user; }
    }

    private static final class ManagementRoutes extends QuizAPIRoutes {
        private final ObjectId user;
        private final List<String> accesses;
        ManagementRoutes(ObjectId user, List<String> accesses) { this.user = user; this.accesses = accesses; }
        @Override protected UserTokenInfo getUserTokenInfo(HttpServletRequest request) { return new UserTokenInfo(user, accesses); }
    }
}
