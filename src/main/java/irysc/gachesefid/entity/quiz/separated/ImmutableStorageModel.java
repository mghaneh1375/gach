package irysc.gachesefid.entity.quiz.separated;

import org.bson.BsonTimestamp;
import org.bson.types.Binary;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Owns its storage values; mutable BSON leaves are returned only as defensive copies. */
abstract class ImmutableStorageModel {
    private final Map<String, Object> fields;

    ImmutableStorageModel(Map<String, ?> fields) { this.fields = freezeMap(fields); }

    @SuppressWarnings("unchecked")
    final <T> T value(String field) { return (T) fields.get(field); }

    final Object detachedValue(String field) { return StorageModel.copyValue(fields.get(field)); }

    public final boolean hasField(String field) { return fields.containsKey(field); }

    public final Map<String, Object> toMap() { return StorageModel.copyMap(fields); }

    final <T extends StorageModel> T mutableCopy(Class<T> type) { return StorageModel.fromMap(fields, type); }

    static void validateId(Object id) {
        if (id != null && !(id instanceof String) && !(id instanceof ObjectId))
            throw new IllegalArgumentException("نوع شناسه آزمون معتبر نیست.");
    }

    static void validateIds(List<?> ids) {
        if (ids != null) ids.forEach(ImmutableStorageModel::validateId);
    }

    private static Map<String, Object> freezeMap(Map<String, ?> source) {
        Map<String, Object> fields = new LinkedHashMap<>();
        source.forEach((key, value) -> fields.put(key, freeze(value)));
        return Collections.unmodifiableMap(fields);
    }

    @SuppressWarnings("unchecked")
    private static Object freeze(Object value) {
        if (value == null || value instanceof String || value instanceof Boolean || value instanceof ObjectId ||
                value instanceof Decimal128 || value instanceof BsonTimestamp || value instanceof Byte || value instanceof Short || value instanceof Integer ||
                value instanceof Long || value instanceof Float || value instanceof Double || value instanceof BigDecimal || value instanceof BigInteger)
            return value;
        if (value instanceof Map) return freezeMap((Map<String, ?>) value);
        if (value instanceof List) {
            List<Object> values = new ArrayList<>();
            for (Object item : (List<?>) value) values.add(freeze(item));
            return Collections.unmodifiableList(values);
        }
        if (value instanceof Binary) return new Binary(((Binary) value).getType(), ((Binary) value).getData().clone());
        if (value instanceof byte[]) return new Binary(((byte[]) value).clone());
        if (value instanceof Date) return new Date(((Date) value).getTime());
        if (value instanceof Number) return new BigDecimal(value.toString());
        throw new IllegalArgumentException("نوع داده متادیتای آزمون پشتیبانی نمی‌شود: " + value.getClass().getSimpleName());
    }
}
