package uz.osoncode.easygram.core.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.bind.annotation.BotEditedMessage;
import uz.osoncode.easygram.core.bind.annotation.BotTextValue;
import uz.osoncode.easygram.core.handler.BotHandlerLoader;
import uz.osoncode.easygram.core.stereotype.BotController;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for argument resolution and dynamic-callback routing edge cases.
 */
class BotArgumentResolverFixesIntegrationTest {

    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("easygram.token=test-token")
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class))
            .withUserConfiguration(ResolverController.class);

    @BeforeEach
    void reset() {
        EVENTS.clear();
    }

    @Test
    void messageAndTextValue_areResolvedForEditedMessages() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            IntegrationTestSupport.dispatch(ctx, IntegrationTestSupport.editedMessageUpdate("edited text", 1L));
            assertThat(EVENTS).containsExactly("edited:edited text:edited text");
        });
    }

    @BotController
    public static class ResolverController {

        @BotEditedMessage
        public void onEdited(Message message, @BotTextValue String text) {
            EVENTS.add("edited:" + message.getText() + ":" + text);
        }
    }
}
