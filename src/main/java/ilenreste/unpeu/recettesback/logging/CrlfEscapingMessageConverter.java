package ilenreste.unpeu.recettesback.logging;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * The {@code %m} of every log line, with its line breaks escaped: a carriage return becomes {@code \r} and a line
 * feed {@code \n}, written out as two characters.
 * <p>
 * A log message can carry what a member typed (an ingredient's name, a recipe's title in an exception message). With
 * the raw line feed, a name such as {@code "x\n2026-12-13T00:00:00Z INFO fake line"} wrote a second, forged line into
 * the log (security audit SEC-009, CWE-117). Escaping in the layout rather than at each call covers every logger,
 * Spring's and the libraries' included, with no call to forget. A backslash is left as it is: the escape only has to
 * make a forged line impossible, not be reversible.
 * <p>
 * Registered as {@code m}, {@code msg} and {@code message} in {@code logback-spring.xml}, so Spring Boot's default
 * pattern keeps its shape. The stack trace of an exception ({@code %wEx}) stays on several lines, as it has to.
 */
public class CrlfEscapingMessageConverter extends MessageConverter {

    @Override
    public String convert(ILoggingEvent event) {
        return escape(super.convert(event));
    }

    static String escape(String message) {
        if (message == null || (message.indexOf('\n') < 0 && message.indexOf('\r') < 0)) {
            return message;
        }
        return message.replace("\r", "\\r").replace("\n", "\\n");
    }
}
