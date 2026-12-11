package irysc.gachesefid.Dto.Deserializer;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import java.io.IOException;

/** Accepts JSON numbers with an exact integer value without truncation or string coercion. */
public class StrictIntegerDeserializer extends JsonDeserializer<Integer> {

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        if (!parser.currentToken().isNumeric()) return (Integer) context.handleUnexpectedToken(Integer.class, parser);
        try {
            return parser.getDecimalValue().intValueExact();
        } catch (ArithmeticException error) {
            throw InvalidFormatException.from(
                parser,
                "Expected an integer within the supported range",
                parser.getText(),
                Integer.class
            );
        }
    }
}
