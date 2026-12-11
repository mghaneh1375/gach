package irysc.gachesefid.Models;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

public enum KindQuiz {

    OPEN, REGULAR, HYBRID, ONLINE, TASHRIHI;

    @JsonCreator
    public static KindQuiz fromValue(String value) {
        return value == null ? null : valueOf(value.toUpperCase(Locale.ROOT));
    }

    @JsonValue
    public String getName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
