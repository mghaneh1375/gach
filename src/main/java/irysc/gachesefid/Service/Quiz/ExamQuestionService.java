package irysc.gachesefid.Service.Quiz;

import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.WriteModel;
import irysc.gachesefid.Controllers.Quiz.Utility;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.QuestionType;
import irysc.gachesefid.Service.Quiz.model.AddQuestionToQuizResult;
import irysc.gachesefid.entity.QuestionEntity;
import irysc.gachesefid.entity.quiz.separated.StorageModel;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import irysc.gachesefid.entity.quiz.separated.ExamQuestions;
import org.bson.Document;
import org.bson.types.Binary;
import java.util.ArrayList;
import java.util.List;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Updates.set;
import static irysc.gachesefid.Main.GachesefidApplication.questionRepository;
import static irysc.gachesefid.Utility.Utility.batchRowErr;

public final class ExamQuestionService {
    private ExamQuestionService() { }

    public static AddQuestionToQuizResult add(SeparatedQuizRepository repository, ImmutableExamMetadata metadata, List<QuestionEntity> candidates) {
        ExamQuestions questions = metadata.getQuestions() == null ? new ExamQuestions() : StorageModel.fromMap(metadata.getQuestions().toMap(), ExamQuestions.class);
        if (questions.getMarks() == null) questions.setMarks(new ArrayList<>());
        if (questions.getIds() == null) questions.setIds(new ArrayList<>());
        byte[] answers = questions.getAnswers() == null ? new byte[0] : ((Binary) questions.getAnswers()).getData();
        List<WriteModel<Document>> usage = new ArrayList<>();
        AddQuestionToQuizResult result = new AddQuestionToQuizResult();
        int row = 0;
        for (QuestionEntity question : candidates) {
            row++;
            if (QuestionType.TASHRIHI.getName().equalsIgnoreCase(question.getKindQuestion())) {
                result.getErrors().add(batchRowErr(row, "نوع سوال نباید تشریحی باشد"));
                continue;
            }
            question.incUsed();
            usage.add(new UpdateOneModel<>(eq("_id", question.getId()), set("used", question.getUsed())));
            questions.getMarks().add(question.getMark());
            questions.getIds().add(question.getId());
            answers = Utility.addAnswerToByteArr(answers, question.getKindQuestion(),
                    QuestionType.TEST.getName().equalsIgnoreCase(question.getKindQuestion()) ?
                            new PairValue(question.getChoicesCount(), question.getAnswer()) : question.getAnswer());
        }
        if (!usage.isEmpty()) {
            questions.setAnswers(new Binary(answers));
            repository.updateSettings(metadata.getId(), new Document("questions", questions.toMap()), "duration_sum");
            questionRepository.bulkWrite(usage);
        }
        return result;
    }
}
