package ilenreste.unpeu.recettesback.services.recipes;

import org.springframework.util.StringUtils;

import java.util.regex.Pattern;

/** The programs that say who they are: search engines, link previews, scripts, monitoring. See docs/visits.md. */
final class KnownRobots {

    private static final Pattern NAMES = Pattern.compile(
            "bot|crawl|spider|slurp|preview|facebookexternalhit|whatsapp|embedly|headless|lighthouse|monitor|uptime"
                    + "|pingdom|curl|wget|python|okhttp|go-http-client|java/|java-http-client|apache-httpclient|axios"
                    + "|node-fetch|postman|insomnia|scrapy",
            Pattern.CASE_INSENSITIVE);

    private KnownRobots() {
    }

    /** A browser always sends its name, so no name is a robot too. */
    static boolean matches(String userAgent) {
        return !StringUtils.hasText(userAgent) || NAMES.matcher(userAgent).find();
    }
}
