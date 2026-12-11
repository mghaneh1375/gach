package irysc.gachesefid.entity.quiz.separated;

import lombok.Getter;
import lombok.Setter;
import java.util.*;

@Getter
@Setter
public class ExamRecord {
    private ExamMetadata metadata = new ExamMetadata();
    private ExamReportData report = new ExamReportData();
    private List<ExamStudent> students = new ArrayList<>();
    public ExamRecord copy() {
        ExamRecord copy = new ExamRecord();
        copy.metadata = StorageModel.copy(metadata);
        copy.report = StorageModel.copy(report);
        for (ExamStudent student : students) copy.students.add(student.copy());
        return copy;
    }

    public Map<Object, ExamStudent> studentsById() {
        Map<Object, ExamStudent> result = new LinkedHashMap<>();
        for (ExamStudent student : students) if (student.getId() == null || result.put(student.getId(), student) != null)
            throw new ConcurrentModificationException("اطلاعات ثبت‌نام آزمون معتبر نیست.");
        return result;
    }
}
