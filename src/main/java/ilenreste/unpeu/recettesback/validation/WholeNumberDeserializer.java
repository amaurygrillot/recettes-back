package ilenreste.unpeu.recettesback.validation;

import lombok.extern.log4j.Log4j2;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * For an {@code Integer} of a request body that has to be sent as a whole number.
 * <p>
 * Left to itself Jackson truncates {@code 12.5} to {@code 12}, so the request succeeds and stores a number nobody
 * typed; bean validation only ever sees the truncated value. This refuses the fraction while it can still be seen, which
 * makes it an unreadable body: a 400 on REST, a tool error on MCP. Everything else is read as Jackson reads any integer.
 * <p>
 * An annotation on the one property rather than a mapper setting, because REST and the MCP tools deserialize with two
 * different mappers and only the property is common to both.
 */
@Log4j2
public class WholeNumberDeserializer extends ValueDeserializer<Integer> {

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
            log.debug("Refusing a fraction where a whole number is expected");
            return context.reportInputMismatch(Integer.class, "A whole number is expected");
        }
        return context.readValue(parser, Integer.class);
    }
}
