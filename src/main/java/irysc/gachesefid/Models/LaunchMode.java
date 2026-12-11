package irysc.gachesefid.Models;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

public enum LaunchMode {

    ONLINE, PHYSICAL, HYBRID;

    @JsonCreator
    public static LaunchMode fromValue(String value) {
        return value == null ? null : valueOf(value.toUpperCase(Locale.ROOT));
    }

    @JsonValue
    public String getName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
