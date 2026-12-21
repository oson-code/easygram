package uz.osoncode.easygram.mock;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.ArrayList;
import java.util.List;

/**
 * Mock server settings ({@code mock.*}).
 *
 * @param maxLongPollSeconds upper bound for a {@code getUpdates} long-poll wait
 * @param webhook            webhook delivery settings
 */
@ConfigurationProperties("mock")
public record MockProperties(
        @DefaultValue("50") int maxLongPollSeconds,
        @DefaultValue Webhook webhook) {

    /**
     * @param urlRewrites  comma-separated {@code prefix->replacement} pairs applied to a registered
     *                     webhook URL before delivery (Telegram requires https; local bots listen on http)
     * @param maxAttempts  delivery attempts per update before it is dropped
     * @param retryDelayMs delay between delivery attempts
     */
    public record Webhook(
            @DefaultValue("") String urlRewrites,
            @DefaultValue("3") int maxAttempts,
            @DefaultValue("500") long retryDelayMs) {

        /** Applies the first matching rewrite rule to {@code url}. */
        public String rewrite(String url) {
            for (String[] rule : rules()) {
                if (url.startsWith(rule[0])) {
                    return rule[1] + url.substring(rule[0].length());
                }
            }
            return url;
        }

        private List<String[]> rules() {
            List<String[]> rules = new ArrayList<>();
            for (String pair : urlRewrites.split(",")) {
                int arrow = pair.indexOf("->");
                if (arrow > 0) {
                    rules.add(new String[]{pair.substring(0, arrow).trim(), pair.substring(arrow + 2).trim()});
                }
            }
            return rules;
        }
    }
}
