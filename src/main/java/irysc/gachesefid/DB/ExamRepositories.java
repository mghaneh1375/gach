package irysc.gachesefid.DB;

import irysc.gachesefid.Models.AllKindQuiz;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import static irysc.gachesefid.Main.GachesefidApplication.iryscQuizRepository;
import static irysc.gachesefid.Main.GachesefidApplication.openQuizRepository;

public final class ExamRepositories {
    private static final Map<AllKindQuiz, Supplier<SeparatedQuizRepository>> REPOSITORIES = Map.of(
            AllKindQuiz.IRYSC, () -> iryscQuizRepository,
            AllKindQuiz.OPEN, () -> openQuizRepository
    );

    private ExamRepositories() { }

    public static boolean separatedExam(String mode) { return repositorySupplier(mode) != null; }

    public static SeparatedQuizRepository examRepository(String mode) {
        Supplier<SeparatedQuizRepository> repository = repositorySupplier(mode);
        if (repository == null) throw new IllegalArgumentException("نوع آزمون معتبر نیست.");
        return repository.get();
    }

    private static Supplier<SeparatedQuizRepository> repositorySupplier(String mode) {
        if (mode == null) return null;
        try { return REPOSITORIES.get(AllKindQuiz.valueOf(mode.toUpperCase(Locale.ROOT))); }
        catch (IllegalArgumentException invalidMode) { return null; }
    }
}
