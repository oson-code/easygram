package uz.example.tracing;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import uz.osoncode.easygram.core.provider.EasygramTelegramClientProvider;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * Smoke test: verifies that the Spring Boot application context loads successfully.
 *
 * <p>The consumer bot calls {@code getMe} while it starts, so the Telegram client is replaced by a
 * stub — the test needs neither network access nor a real bot token. Kafka is not needed either:
 * the listener container only logs connection warnings while the context is up.</p>
 *
 * @since 0.0.7
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@TestPropertySource(properties = {
        "easygram.token=test-token",
        "easygram.update.transport=KAFKA_CONSUMER",
        "spring.kafka.bootstrap-servers=localhost:9092",
        "management.otlp.tracing.endpoint=http://localhost:4318/v1/traces",
        // No broker in this test: skip the startup topic check (it would wait for admin timeouts).
        "easygram.messaging.kafka.create-if-absent=false"
})
class TracingBotApplicationTest {

    @Test
    void contextLoads() {
        // No assertion needed: the test passes if the context starts without throwing.
    }

    @TestConfiguration
    static class StubTelegramClient {

        @Bean
        EasygramTelegramClientProvider stubTelegramClientProvider() throws Exception {
            TelegramClient client = mock(TelegramClient.class);
            User bot = User.builder().id(1L).firstName("Tracing Bot").userName("tracing_test_bot").isBot(true).build();
            doReturn(bot).when(client).execute(any(GetMe.class));
            return token -> client;
        }
    }
}
