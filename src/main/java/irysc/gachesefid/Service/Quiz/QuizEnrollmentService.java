package irysc.gachesefid.Service.Quiz;

import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;

import static irysc.gachesefid.Utility.StaticValues.SERVER;
import static irysc.gachesefid.Utility.Utility.sendMail;

public final class QuizEnrollmentService {
    private QuizEnrollmentService() {
    }

    public static List<Document> registry(
            SeparatedQuizRepository repository, KindQuiz mode, ObjectId studentId,
            String mail, List<ObjectId> quizIds, int paid, ObjectId transactionId, String name
    ) {
        List<ImmutableExamMetadata> candidates = new ArrayList<>();
        int totalPrice = 0;
        for (ObjectId quizId : quizIds) {
            ImmutableExamMetadata quiz = repository.immutableMetadata(quizId);
            if (quiz == null ||
                    (mode != null && mode != (quiz.getMode() == null ? KindQuiz.REGULAR : quiz.getMode())) ||
                    repository.isEnrolled(quizId, studentId)) continue;
            candidates.add(quiz);
            totalPrice += quiz.getPrice();
        }
        double discount = totalPrice == 0 ? 1.0 : Math.max((totalPrice - paid) * 1.0 / totalPrice, 0);
        List<Document> added = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (ImmutableExamMetadata quiz : candidates) {
            int amount = (int) ((1.0 - discount) * quiz.getPrice());
            if (!repository.register((ObjectId) quiz.getId(), studentId, amount, now)) continue;
            added.add(new Document("_id", studentId).append("paid", amount).append("register_at", now));
            if (transactionId != null && mail != null)
                new Thread(() -> sendMail(mail, SERVER + "recp/" + transactionId, "successQuiz", name)).start();
        }
        return added;
    }
}
