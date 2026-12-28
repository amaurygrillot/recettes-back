package ilenreste.unpeu.recettesback.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.OutputStreamAppender;
import ch.qos.logback.core.joran.spi.JoranException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security audit SEC-009 (CWE-117): what a member typed must not be able to write a second, forged line into the log.
 */
class CrlfEscapingMessageConverterTest {

    private static final String FORGED = "x\n2026-12-13T00:00:00Z  INFO 1 --- [main] fake : forged line\r\nend";

    @Test
    void escapesLineBreaks_andLeavesEverythingElse() {
        assertThat(CrlfEscapingMessageConverter.escape(FORGED))
                .isEqualTo("x\\n2026-12-13T00:00:00Z  INFO 1 --- [main] fake : forged line\\r\\nend")
                .doesNotContain("\n", "\r");
        assertThat(CrlfEscapingMessageConverter.escape("Created ingredient Farine")).isEqualTo("Created ingredient Farine");
        assertThat(CrlfEscapingMessageConverter.escape(null)).isNull();
    }

    /**
     * The converter only helps if the configuration the application starts with uses it: this loads
     * {@code logback-spring.xml} as Logback does and formats a message carrying a forged line with the console
     * appender's own layout.
     */
    @Test
    void theApplicationsConsolePattern_writesAForgedLineOnTheSameLine() throws JoranException {
        LoggerContext context = new LoggerContext();
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        configurator.doConfigure(getClass().getResource("/logback-spring.xml"));
        Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
        OutputStreamAppender<?> console = (OutputStreamAppender<?>) root.getAppender("CONSOLE");
        PatternLayoutEncoder encoder = (PatternLayoutEncoder) console.getEncoder();

        LoggingEvent event = new LoggingEvent(getClass().getName(), root, Level.INFO,
                "Created ingredient {}", null, new Object[]{FORGED});
        String line = new String(encoder.encode(event), StandardCharsets.UTF_8);

        assertThat(line).contains("Created ingredient x\\n2026-12-13T00:00:00Z");
        // One line, ended by the pattern's own %n.
        assertThat(line.stripTrailing()).doesNotContain("\n", "\r");
        context.stop();
    }
}
