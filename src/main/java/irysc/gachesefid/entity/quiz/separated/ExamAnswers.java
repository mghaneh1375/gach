package irysc.gachesefid.entity.quiz.separated;

import lombok.Getter;
import org.bson.types.Binary;
import java.util.*;

/** Existing answer formats: encoded choice/PDF bytes or per-question essay/file answers. */
@Getter
public final class ExamAnswers {
    private Binary encodedAnswers;
    private List<ExamTashrihiAnswer> tashrihiAnswers;

    private ExamAnswers() {}

    public static ExamAnswers encoded(byte[] bytes) {
        ExamAnswers answers = new ExamAnswers();
        answers.encodedAnswers = new Binary(bytes.clone());
        return answers;
    }

    public static ExamAnswers tashrihi(List<ExamTashrihiAnswer> rows) {
        ExamAnswers answers = new ExamAnswers();
        answers.tashrihiAnswers = new ArrayList<>();
        for (ExamTashrihiAnswer row : rows) answers.tashrihiAnswers.add(StorageModel.copy(row));
        return answers;
    }

    @SuppressWarnings("unchecked")
    static ExamAnswers fromStored(Object value) {
        if (value == null) return null;
        ExamAnswers answers = new ExamAnswers();
        if (value instanceof Binary || value instanceof byte[]) answers.encodedAnswers = (Binary) StorageModel.copyValue(value);
        else if (value instanceof List && ((List<?>) value).stream().allMatch(item -> item instanceof Map)) {
            answers.tashrihiAnswers = new ArrayList<>();
            for (Object answer : (List<?>) value)
                answers.tashrihiAnswers.add(StorageModel.fromMap((Map<String, ?>) answer, ExamTashrihiAnswer.class));
        } else throw new IllegalArgumentException("فرمت پاسخ‌های آزمون معتبر نیست.");
        return answers;
    }

    Object toStored() {
        if (encodedAnswers != null) return StorageModel.copyValue(encodedAnswers);
        List<Map<String, Object>> values = new ArrayList<>();
        for (ExamTashrihiAnswer answer : tashrihiAnswers) values.add(answer.toMap());
        return values;
    }
}
