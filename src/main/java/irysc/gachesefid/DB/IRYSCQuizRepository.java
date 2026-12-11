package irysc.gachesefid.DB;

import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.Service.Quiz.ExamReadCache;
import java.util.List;
import org.bson.Document;


public class IRYSCQuizRepository extends SeparatedQuizRepository {

    public static final String FOLDER = "irysc_quizzes";

    public IRYSCQuizRepository(ExamReadCache cache) {
        super(AllKindQuiz.IRYSC, cache);
    }



}
