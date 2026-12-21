package uz.osoncode.easygram.mock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Mock Telegram Bot API server for local end-to-end tests.
 *
 * <ul>
 *   <li>{@code /bot{token}/{method}} — the Bot API, as called by the bots
 *       ({@link BotApiController}).</li>
 *   <li>{@code /mock/**} — the control API used by tests to inject updates, inspect calls and
 *       inject errors ({@link ControlController}).</li>
 * </ul>
 */
@SpringBootApplication
@EnableConfigurationProperties(MockProperties.class)
public class TelegramMockServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(TelegramMockServerApplication.class, args);
    }
}
