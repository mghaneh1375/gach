package irysc.gachesefid.DB;

import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Service.Quiz.ExamReadCache;


import static irysc.gachesefid.Utility.StaticValues.ONE_MONTH_MIL_SEC;


public class OpenQuizRepository extends SeparatedQuizRepository {

    public OpenQuizRepository(ExamReadCache cache) {
        super(AllKindQuiz.OPEN, cache);
    }



    public int countIndividualRegistrationsLastMonth() {
        return GachesefidApplication.examStorage.countRegistrationsSince(AllKindQuiz.OPEN, System.currentTimeMillis() - ONE_MONTH_MIL_SEC);
    }
}
