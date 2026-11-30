package ilenreste.unpeu.recettesback.validation;

import lombok.extern.log4j.Log4j2;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * For an {@code Integer} of a request body that has to be written as one.
 * <p>
 * Left to itself Jackson is lenient: it truncates {@code 12.5} to {@code 12}, which stores a number nobody typed, and
 * reads {@code ""} or {@code "null"} as no value at all, which an object may take for an instruction to remove. Bean
 * validation only ever sees the result. This accepts a JSON integer and nothing else ({@code null} never reaches a
 * deserializer), so anything else is an unreadable body: a 400 on REST, a tool error on MCP.
 * <p>
 * An annotation on the one property rather than a mapper setting, because REST and the MCP tools deserialize with two
 * different mappers and only the property is common to both.
 */
@Log4j2
public class WholeNumberDeserializer extends ValueDeserializer<Integer> {

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
            log.debug("Refusing a value that is not written as a whole number");
            return context.reportInputMismatch(Integer.class, "A whole number is expected");
        }
        return parser.getIntValue();
    }
}
