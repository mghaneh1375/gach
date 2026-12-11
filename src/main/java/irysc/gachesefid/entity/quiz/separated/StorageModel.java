package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.ObjectMapper;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.Models.LaunchMode;
import org.bson.types.Binary;
import java.lang.reflect.*;
import java.util.*;

/** Lossless mapping between storage documents and typed models, including missing vs null. */
public abstract class StorageModel {
    private static final ObjectMapper storageMapper = ExamStorageMapper.create();
    private static final ClassValue<List<Field>> mappedFields = new ClassValue<List<Field>>() {
        @Override protected List<Field> computeValue(Class<?> type) {
            List<Field> fields = new ArrayList<>();
            for (Field field : type.getDeclaredFields()) if (field.getAnnotation(JsonProperty.class) != null) {
                field.setAccessible(true);
                fields.add(field);
            }
            return Collections.unmodifiableList(fields);
        }
    };
    private final Map<String, Object> additionalFields = new LinkedHashMap<>();
    private final Set<String> presentFields = new HashSet<>();

    @JsonAnySetter
    final void retainAdditionalField(String name, Object value) { additionalFields.put(name, value); }

    final void markPresent(String name) { presentFields.add(name); }

    public static Set<String> fieldNames(Class<? extends StorageModel> type) {
        Set<String> names = new HashSet<>();
        for (Field field : mappedFields.get(type)) {
            JsonProperty property = field.getAnnotation(JsonProperty.class);
            if (property != null) names.add(property.value());
        }
        return names;
    }

    public static <T extends StorageModel> T fromMap(Map<String, ?> values, Class<T> type) {
        return storageMapper.convertValue(copyMap(values), type);
    }

    public final Map<String, Object> toMap() {
        Map<String, Object> values = copyMap(additionalFields);
        try {
            for (Field field : mappedFields.get(getClass())) {
                JsonProperty property = field.getAnnotation(JsonProperty.class);
                if (property == null) continue;
                Object value = field.get(this);
                if (value != null || presentFields.contains(property.value())) values.put(property.value(), copyValue(value));
            }
            return values;
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("تبدیل اطلاعات آزمون برای ذخیره‌سازی ناموفق بود.", failure);
        }
    }

    public final void unset(String name) {
        try {
            for (Field field : mappedFields.get(getClass()))
                if (field.getAnnotation(JsonProperty.class).value().equals(name)) field.set(this, null);
            additionalFields.remove(name);
            presentFields.remove(name);
        } catch (IllegalAccessException failure) { throw new IllegalStateException(failure); }
    }

    @SuppressWarnings("unchecked")
    public static <T extends StorageModel> T copy(T model) {
        return (T) fromMap(model.toMap(), model.getClass());
    }

    public static Map<String, Object> copyMap(Map<String, ?> values) {
        Map<String, Object> result = new LinkedHashMap<>();
        values.forEach((key, value) -> result.put(key, copyValue(value)));
        return result;
    }

    @SuppressWarnings("unchecked")
    static Object copyValue(Object value) {
        if (value instanceof ExamReportStatus) return value.toString();
        if (value instanceof KindQuiz) return ((KindQuiz) value).getName();
        if (value instanceof LaunchMode) return ((LaunchMode) value).getName();
        if (value instanceof ExamAnswers) return ((ExamAnswers) value).toStored();
        if (value instanceof StorageModel) return ((StorageModel) value).toMap();
        if (value instanceof Map) return copyMap((Map<String, ?>) value);
        if (value instanceof List) {
            List<Object> result = new ArrayList<>();
            for (Object item : (List<?>) value) result.add(copyValue(item));
            return result;
        }
        if (value instanceof byte[]) return new Binary(((byte[]) value).clone());
        if (value instanceof Binary) return new Binary(((Binary) value).getType(), ((Binary) value).getData().clone());
        if (value instanceof Date) return new Date(((Date) value).getTime());
        return value;
    }

    public static <T extends StorageModel> T mergeChanges(T before, T after, T current) {
        return mergeChangesIgnoring(before, after, current, Collections.emptySet());
    }

    protected static <T extends StorageModel> T mergeChangesIgnoring(T before, T after, T current, Set<String> ignored) {
        Map<String, Object> merged = current.toMap();
        Map<String, Object> old = before.toMap(), next = after.toMap();
        ignored.forEach(old::remove); ignored.forEach(next::remove);
        merge(old, next, merged);
        @SuppressWarnings("unchecked") T result = (T) fromMap(merged, current.getClass());
        return result;
    }

    @SuppressWarnings("unchecked")
    private static void merge(Map<String, Object> before, Map<String, Object> after, Map<String, Object> current) {
        Set<String> keys = new HashSet<>(before.keySet()); keys.addAll(after.keySet());
        for (String key : keys) {
            if (key.equals("_id")) continue;
            Object old = before.get(key), next = after.get(key), now = current.get(key);
            if (Objects.equals(old, next) && before.containsKey(key) == after.containsKey(key)) continue;
            if (old instanceof Map && next instanceof Map && now instanceof Map) {
                merge((Map<String, Object>) old, (Map<String, Object>) next, (Map<String, Object>) now);
            } else {
                if (!Objects.equals(old, now) || before.containsKey(key) != current.containsKey(key))
                    throw new ConcurrentModificationException("اطلاعات آزمون تغییر کرده است. لطفاً دوباره تلاش کنید.");
                if (after.containsKey(key)) current.put(key, next); else current.remove(key);
            }
        }
    }

    @Override public final boolean equals(Object other) {
        return other != null && getClass() == other.getClass() && toMap().equals(((StorageModel) other).toMap());
    }
    @Override public final int hashCode() { return toMap().hashCode(); }
}
