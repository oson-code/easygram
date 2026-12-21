package uz.osoncode.easygram.core.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.bind.annotation.BotCommand;
import uz.osoncode.easygram.core.bind.annotation.BotForwardChatState;
import uz.osoncode.easygram.core.bind.annotation.BotText;
import uz.osoncode.easygram.core.chatstate.BotChatState;
import uz.osoncode.easygram.core.chatstate.BotChatStateService;
import uz.osoncode.easygram.core.chatstate.InMemoryBotChatStateService;
import uz.osoncode.easygram.core.handler.BotHandlerLoader;
import uz.osoncode.easygram.core.stereotype.BotController;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for {@link BotChatState#ANY}, {@link BotForwardChatState#ANY} and duplicate
 * state values.
 */
class BotChatStateAnyIntegrationTest {

    private static final long CHAT_ID = 555L;
    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("easygram.token=test-token")
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class))
            .withUserConfiguration(RegistrationFlow.class)
            .withBean(BotChatStateService.class, () -> new InMemoryBotChatStateService());

    @BeforeEach
    void reset() {
        EVENTS.clear();
    }

    @Test
    void anyState_matchesWhenNoStateIsSet_andForwardAnyClearsState() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);   // must not reject @BotForwardChatState(ANY)
            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate("/cancel", CHAT_ID));

            assertThat(EVENTS).containsExactly("cancel");
            assertThat(ctx.getBean(BotChatStateService.class).getState(CHAT_ID)).isNull();
        });
    }

    @Test
    void anyState_overridesClassLevelState_andForwardAnyClearsState() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotChatStateService states = ctx.getBean(BotChatStateService.class);
            states.setState(CHAT_ID, "REGISTRATION");

            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate("/cancel", CHAT_ID));

            assertThat(EVENTS).containsExactly("cancel");
            assertThat(states.getState(CHAT_ID)).isNull();
        });
    }

    @Test
    void duplicateStateValues_doNotThrow() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            ctx.getBean(BotChatStateService.class).setState(CHAT_ID, "A");

            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate("dup", CHAT_ID));

            assertThat(EVENTS).containsExactly("dup");
        });
    }

    @BotController
    @BotChatState("REGISTRATION")
    public static class RegistrationFlow {

        @BotCommand("/cancel")
        @BotChatState(BotChatState.ANY)
        @BotForwardChatState(BotForwardChatState.ANY)
        public void cancel() {
            EVENTS.add("cancel");
        }

        @BotText("dup")
        @BotChatState({"A", "A"})
        public void dup() {
            EVENTS.add("dup");
        }
    }
}
