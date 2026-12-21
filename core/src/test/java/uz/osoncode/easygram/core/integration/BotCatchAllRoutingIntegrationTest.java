package uz.osoncode.easygram.core.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.bind.annotation.BotCallbackQuery;
import uz.osoncode.easygram.core.bind.annotation.BotCommand;
import uz.osoncode.easygram.core.bind.annotation.BotDefaultHandler;
import uz.osoncode.easygram.core.bind.annotation.BotText;
import uz.osoncode.easygram.core.handler.BotHandlerLoader;
import uz.osoncode.easygram.core.model.BotMetadata;
import uz.osoncode.easygram.core.stereotype.BotController;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests: an empty {@code value()} on {@code @BotCommand}, {@code @BotText} and
 * {@code @BotCallbackQuery} is a catch-all that loses to specific mappings, and commands
 * addressed to another bot ({@code /start@OtherBot}) are not routed to this bot's handlers.
 */
class BotCatchAllRoutingIntegrationTest {

    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();
    private static final BotMetadata MY_BOT = BotMetadata.builder().id(1L).username("MyBot").token("t").build();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("easygram.token=test-token")
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class))
            .withUserConfiguration(CatchAllController.class);

    @BeforeEach
    void reset() {
        EVENTS.clear();
    }

    @Test
    void specificCommand_beatsCatchAllCommand() {
        assertRoutedTo("/start", "start");
    }

    @Test
    void unknownCommand_goesToCatchAllCommand() {
        assertRoutedTo("/other", "anyCommand");
    }

    @Test
    void specificText_beatsCatchAllText() {
        assertRoutedTo("hello", "hello");
    }

    @Test
    void otherText_goesToCatchAllText() {
        assertRoutedTo("whatever", "anyText");
    }

    @Test
    void commandWithNewlinePayload_matchesCommand() {
        assertRoutedTo("/start\npayload", "start");
    }

    @Test
    void commandAddressedToThisBot_matches() {
        assertRoutedTo("/start@mybot", "start");
    }

    @Test
    void commandAddressedToAnotherBot_isNotRoutedToCommandHandlers() {
        assertRoutedTo("/start@OtherBot", "default");
    }

    @Test
    void callbackWithAnyData_goesToCatchAllCallback() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            IntegrationTestSupport.dispatch(ctx, IntegrationTestSupport.callbackUpdate("some-data", 1L, true));
            assertThat(EVENTS).containsExactly("anyCallback");
        });
    }

    private void assertRoutedTo(String text, String expectedHandler) {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate(text, 1L), MY_BOT);
            assertThat(EVENTS).containsExactly(expectedHandler);
        });
    }

    @BotController
    public static class CatchAllController {

        @BotCommand()
        public void anyCommand() {
            EVENTS.add("anyCommand");
        }

        @BotCommand("/start")
        public void start() {
            EVENTS.add("start");
        }

        @BotText()
        public void anyText() {
            EVENTS.add("anyText");
        }

        @BotText("hello")
        public void hello() {
            EVENTS.add("hello");
        }

        @BotCallbackQuery()
        public void anyCallback() {
            EVENTS.add("anyCallback");
        }

        @BotDefaultHandler
        public void fallback() {
            EVENTS.add("default");
        }
    }
}
