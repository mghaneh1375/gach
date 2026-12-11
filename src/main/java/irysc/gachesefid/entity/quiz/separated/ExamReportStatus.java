package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

public enum ExamReportStatus {
    NOT_READY, READY;

    @JsonCreator
    public static ExamReportStatus fromValue(String value) {
        return value == null ? null : valueOf(value.toUpperCase(Locale.ROOT));
    }

    @JsonValue
    @Override public String toString() { return name().toLowerCase(Locale.ROOT); }
}
