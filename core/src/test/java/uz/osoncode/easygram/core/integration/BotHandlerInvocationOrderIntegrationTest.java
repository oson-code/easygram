package uz.osoncode.easygram.core.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.bind.annotation.BotCommand;
import uz.osoncode.easygram.core.handler.BotHandlerLoader;
import uz.osoncode.easygram.core.handler.invocation.BotHandlerInvocationChain;
import uz.osoncode.easygram.core.handler.invocation.BotHandlerInvocationContext;
import uz.osoncode.easygram.core.handler.invocation.BotHandlerInvocationFilter;
import uz.osoncode.easygram.core.handler.invocation.ReturnTypeDispatchFilter;
import uz.osoncode.easygram.core.model.BotResponse;
import uz.osoncode.easygram.core.returntypehandler.BotReturnTypeHandlerFactory;
import uz.osoncode.easygram.core.stereotype.BotController;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests: handler invocation filters run in {@code getOrder()} order, not in bean
 * registration order — so a user override of a built-in filter keeps its place and a filter
 * with a negative order runs before the handler method.
 */
class BotHandlerInvocationOrderIntegrationTest {

    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("easygram.token=test-token")
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class))
            .withUserConfiguration(OverridingConfig.class, HelloController.class);

    @BeforeEach
    void reset() {
        EVENTS.clear();
    }

    @Test
    void userOverrideOfBuiltInFilter_stillRunsAfterMethodInvocation() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    BotCommandRoutingIntegrationTest.buildMessageUpdate("/hello", 1L));

            assertThat(response.getBotApiMethods())
                    .singleElement()
                    .isInstanceOfSatisfying(SendMessage.class, m -> assertThat(m.getText()).isEqualTo("hi"));
        });
    }

    @Test
    void negativeOrderFilter_runsBeforeHandlerMethod() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            IntegrationTestSupport.dispatch(ctx, BotCommandRoutingIntegrationTest.buildMessageUpdate("/hello", 1L));

            assertThat(EVENTS).containsExactly("guard:returnValue=null", "method");
        });
    }

    @Configuration
    static class OverridingConfig {

        /** User override of a built-in filter: registered before the auto-configured beans. */
        @Bean
        ReturnTypeDispatchFilter returnTypeDispatchFilter(BotReturnTypeHandlerFactory factory) {
            return new ReturnTypeDispatchFilter(factory);
        }

        @Bean
        BotHandlerInvocationFilter guardFilter() {
            return new BotHandlerInvocationFilter() {
                @Override
                public int getOrder() {
                    return -100;
                }

                @Override
                public void invoke(BotHandlerInvocationContext context, BotHandlerInvocationChain chain)
                        throws InvocationTargetException, IllegalAccessException {
                    EVENTS.add("guard:returnValue=" + context.getReturnValue());
                    chain.proceed(context);
                }
            };
        }
    }

    @BotController
    public static class HelloController {

        @BotCommand("/hello")
        public String hello() {
            EVENTS.add("method");
            return "hi";
        }
    }
}
