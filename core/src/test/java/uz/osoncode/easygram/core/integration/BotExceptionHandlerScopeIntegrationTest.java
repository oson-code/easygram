package uz.osoncode.easygram.core.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.bind.annotation.BotExceptionHandler;
import uz.osoncode.easygram.core.bind.annotation.BotText;
import uz.osoncode.easygram.core.exceptionhandler.BotMethodExceptionHandlerLoader;
import uz.osoncode.easygram.core.handler.BotHandlerLoader;
import uz.osoncode.easygram.core.stereotype.BotController;
import uz.osoncode.easygram.core.stereotype.BotControllerAdvice;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for the documented exception-handler resolution order: a
 * {@code @BotExceptionHandler} inside a {@code @BotController} only handles that controller's
 * exceptions and wins over {@code @BotControllerAdvice} handlers regardless of specificity.
 */
class BotExceptionHandlerScopeIntegrationTest {

    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("easygram.token=test-token")
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class))
            .withUserConfiguration(ControllerA.class, ControllerB.class, ControllerC.class, GlobalAdvice.class);

    @BeforeEach
    void reset() {
        EVENTS.clear();
    }

    @Test
    void controllerHandler_handlesOwnControllersException() {
        runner.run(ctx -> {
            load(ctx);
            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate("a", 1L));
            assertThat(EVENTS).containsExactly("A.onIllegalState");
        });
    }

    @Test
    void controllerHandler_doesNotHandleOtherControllersException() {
        runner.run(ctx -> {
            load(ctx);
            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate("b", 1L));
            assertThat(EVENTS).containsExactly("advice.onIllegalState");
        });
    }

    @Test
    void localGenericHandler_beatsMoreSpecificAdviceHandler() {
        runner.run(ctx -> {
            load(ctx);
            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate("c", 1L));
            assertThat(EVENTS).containsExactly("C.onException");
        });
    }

    private static void load(ApplicationContext ctx) throws Exception {
        ctx.getBean(BotHandlerLoader.class).run(null);
        ctx.getBean(BotMethodExceptionHandlerLoader.class).run(null);
    }

    @BotController
    public static class ControllerA {
        @BotText("a")
        public void a() {
            throw new IllegalStateException("a");
        }

        @BotExceptionHandler(IllegalStateException.class)
        public void onIllegalState() {
            EVENTS.add("A.onIllegalState");
        }
    }

    @BotController
    public static class ControllerB {
        @BotText("b")
        public void b() {
            throw new IllegalStateException("b");
        }
    }

    @BotController
    public static class ControllerC {
        @BotText("c")
        public void c() {
            throw new IllegalArgumentException("c");
        }

        @BotExceptionHandler(Exception.class)
        public void onException() {
            EVENTS.add("C.onException");
        }
    }

    @BotControllerAdvice
    public static class GlobalAdvice {
        @BotExceptionHandler(IllegalStateException.class)
        public void onIllegalState() {
            EVENTS.add("advice.onIllegalState");
        }

        @BotExceptionHandler(IllegalArgumentException.class)
        public void onIllegalArgument() {
            EVENTS.add("advice.onIllegalArgument");
        }
    }
}
