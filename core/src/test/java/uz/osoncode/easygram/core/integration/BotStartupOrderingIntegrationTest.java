package uz.osoncode.easygram.core.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.SmartLifecycle;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardRemove;
import uz.osoncode.easygram.core.annotation.BotConfiguration;
import uz.osoncode.easygram.core.annotation.BotMarkup;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.bind.annotation.BotExceptionHandler;
import uz.osoncode.easygram.core.bind.annotation.BotText;
import uz.osoncode.easygram.core.handler.BotHandlerLoader;
import uz.osoncode.easygram.core.markup.BotMarkupRegistry;
import uz.osoncode.easygram.core.stereotype.BotController;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * Regression test: update sources (long-polling session, Kafka/RabbitMQ listener containers, the
 * web server receiving webhooks) are {@link SmartLifecycle} components, and they may deliver an
 * update — e.g. a backlog queued while the bot was down — the moment they start. Handlers, markups
 * and exception handlers must already be registered by then. Before the fix the loaders were
 * {@code ApplicationRunner}s, which run only after every lifecycle component has started, so such
 * updates failed with "No handler found" and were lost.
 */
class BotStartupOrderingIntegrationTest {

    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("easygram.token=test-token")
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class))
            .withUserConfiguration(StartupController.class, StartupMarkups.class)
            .withBean(UpdateSourceAtStartup.class);

    @BeforeEach
    void reset() {
        EVENTS.clear();
    }

    @Test
    void updateDeliveredWhenTransportStarts_isHandled() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(EVENTS).contains("handled:hello");
        });
    }

    @Test
    void exceptionDuringStartupBacklog_isRoutedToExceptionHandler() {
        runner.run(ctx -> assertThat(EVENTS).contains("exceptionHandler:boom"));
    }

    @Test
    void markupsAreRegisteredBeforeTransportStarts() {
        runner.run(ctx -> assertThat(EVENTS).contains("markup-registered:kb"));
    }

    @Test
    void explicitLoaderRun_afterStartup_isNoOp() {
        runner.run(ctx -> {
            BotHandlerLoader loader = ctx.getBean(BotHandlerLoader.class);
            // A second scan would report every mapping as a duplicate; it must not happen.
            assertThatNoException().isThrownBy(() -> loader.run(null));
        });
    }

    /** Stands in for a transport: dispatches updates as soon as the context starts it. */
    static class UpdateSourceAtStartup implements SmartLifecycle {

        private final ApplicationContext ctx;
        private volatile boolean running;

        UpdateSourceAtStartup(ApplicationContext ctx) {
            this.ctx = ctx;
        }

        @Override
        public void start() {
            running = true;
            if (ctx.getBean(BotMarkupRegistry.class).contains("kb")) {
                EVENTS.add("markup-registered:kb");
            }
            IntegrationTestSupport.dispatch(ctx, IntegrationTestSupport.textUpdate("hello", 42L));
            try {
                IntegrationTestSupport.dispatch(ctx, IntegrationTestSupport.textUpdate("boom", 42L));
            } catch (RuntimeException e) {
                EVENTS.add("unhandled:" + e.getMessage());
            }
        }

        @Override
        public void stop() {
            running = false;
        }

        @Override
        public boolean isRunning() {
            return running;
        }
    }

    @BotController
    public static class StartupController {

        @BotText("hello")
        public void hello() {
            EVENTS.add("handled:hello");
        }

        @BotText("boom")
        public void boom() {
            throw new IllegalStateException("boom");
        }

        @BotExceptionHandler(IllegalStateException.class)
        public void onError(IllegalStateException e) {
            EVENTS.add("exceptionHandler:" + e.getMessage());
        }
    }

    @BotConfiguration
    public static class StartupMarkups {

        @BotMarkup("kb")
        public ReplyKeyboardRemove kb() {
            return new ReplyKeyboardRemove(true);
        }
    }
}
