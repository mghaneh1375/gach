package irysc.gachesefid.entity.quiz.separated;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.deser.BeanDeserializerBuilder;
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier;
import com.fasterxml.jackson.databind.deser.SettableBeanProperty;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.module.SimpleSerializers;
import java.io.IOException;
import java.util.*;
import java.util.function.Function;

/** Internal map-to-model conversion only; HTTP JSON uses the application's separate mapper. */
final class ExamStorageMapper {
    private ExamStorageMapper() { }

    static ObjectMapper create() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.setVisibility(PropertyAccessor.ALL, Visibility.NONE);
        mapper.disable(MapperFeature.ALLOW_COERCION_OF_SCALARS);
        SimpleModule module = new SimpleModule("exam-storage");
        module.setSerializers(new NativeSerializers());
        module.addDeserializer(String.class, scalar(String.class, null));
        module.addDeserializer(Boolean.class, scalar(Boolean.class, null));
        module.addDeserializer(Integer.class, scalar(Integer.class, Number::intValue));
        module.addDeserializer(Long.class, scalar(Long.class, Number::longValue));
        module.addDeserializer(Double.class, scalar(Double.class, Number::doubleValue));
        module.addDeserializer(Number.class, scalar(Number.class, null));
        module.addDeserializer(ExamAnswers.class, new JsonDeserializer<>() {
            @Override
            public ExamAnswers deserialize(JsonParser parser, DeserializationContext context) throws IOException {
                return ExamAnswers.fromStored(context.readValue(parser, Object.class));
            }
        });
        module.setDeserializerModifier(new BeanDeserializerModifier() {
            @Override
            public BeanDeserializerBuilder updateBuilder(DeserializationConfig config, BeanDescription bean, BeanDeserializerBuilder builder) {
                if (StorageModel.class.isAssignableFrom(bean.getBeanClass())) {
                    List<SettableBeanProperty> properties = new ArrayList<>();
                    builder.getProperties().forEachRemaining(properties::add);
                    for (SettableBeanProperty property : properties)
                        builder.addOrReplaceProperty(new PresentProperty(property), true);
                }
                return builder;
            }
        });
        return mapper.registerModule(module);
    }

    private static <T> JsonDeserializer<T> scalar(Class<T> type, Function<Number, T> numericConversion) {
        return new JsonDeserializer<T>() {
            @Override
            public T deserialize(JsonParser parser, DeserializationContext context) throws IOException {
                Object value;
                switch (parser.currentToken()) {
                    case VALUE_STRING: value = parser.getText(); break;
                    case VALUE_TRUE: value = true; break;
                    case VALUE_FALSE: value = false; break;
                    case VALUE_NUMBER_INT:
                    case VALUE_NUMBER_FLOAT: value = parser.getNumberValue(); break;
                    case VALUE_EMBEDDED_OBJECT: value = parser.getEmbeddedObject(); break;
                    default: return type.cast(context.handleUnexpectedToken(type, parser));
                }
                if (type.isInstance(value)) return type.cast(value);
                if (value instanceof Number && numericConversion != null) return numericConversion.apply((Number) value);
                return type.cast(context.handleUnexpectedToken(type, parser));
            }
        };
    }

    private static final class NativeSerializers extends SimpleSerializers {
        private final JsonSerializer<Object> embedded = new JsonSerializer<Object>() {
            @Override
            public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) throws IOException {
                // convertValue uses an in-memory token buffer: retain BSON types and numeric widths without JSON encoding.
                generator.writeEmbeddedObject(value);
            }
        };

        @Override
        public JsonSerializer<?> findSerializer(SerializationConfig config, JavaType type, BeanDescription bean) {
            Class<?> raw = type.getRawClass();
            if (raw == String.class || raw == Boolean.class || Map.class.isAssignableFrom(raw) || List.class.isAssignableFrom(raw)) return null;
            return embedded;
        }
    }

    private static final class PresentProperty extends SettableBeanProperty.Delegating {
        PresentProperty(SettableBeanProperty property) { super(property); }

        @Override
        protected SettableBeanProperty withDelegate(SettableBeanProperty property) { return new PresentProperty(property); }

        @Override
        public void deserializeAndSet(JsonParser parser, DeserializationContext context, Object instance) throws IOException {
            delegate.deserializeAndSet(parser, context, instance);
            ((StorageModel) instance).markPresent(getName());
        }

        @Override
        public Object deserializeSetAndReturn(JsonParser parser, DeserializationContext context, Object instance) throws IOException {
            Object result = delegate.deserializeSetAndReturn(parser, context, instance);
            ((StorageModel) instance).markPresent(getName());
            return result;
        }

        @Override
        public void set(Object instance, Object value) throws IOException {
            delegate.set(instance, value);
            ((StorageModel) instance).markPresent(getName());
        }

        @Override
        public Object setAndReturn(Object instance, Object value) throws IOException {
            Object result = delegate.setAndReturn(instance, value);
            ((StorageModel) instance).markPresent(getName());
            return result;
        }
    }
}
