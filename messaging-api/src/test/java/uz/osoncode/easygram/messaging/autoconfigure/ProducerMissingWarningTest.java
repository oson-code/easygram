package uz.osoncode.easygram.messaging.autoconfigure;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.support.GenericApplicationContext;
import uz.osoncode.easygram.core.bot.BotTransportStartupValidator;
import uz.osoncode.easygram.core.bot.BotTransportType;
import uz.osoncode.easygram.core.bot.EasygramUpdateProperties;
import uz.osoncode.easygram.messaging.BotUpdatePublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code messaging-api} is on the classpath of every {@code spring-boot-starter} application, so a
 * missing {@link BotUpdatePublisher} must only be reported when publishing was actually requested.
 */
@ExtendWith(OutputCaptureExtension.class)
class ProducerMissingWarningTest {

    private static final String NOT_FORWARDED = "NOT forwarded to any broker";

    @Test
    void plainBot_noPublishingConfigured_noWarning(CapturedOutput output) {
        validate(false);
        assertThat(output).doesNotContain(NOT_FORWARDED);
    }

    @Test
    void producerTypeSet_butNoPublisher_warnsAboutBrokerLibrary(CapturedOutput output) {
        validate(false, "easygram.messaging.producer.type=KAFKA");
        assertThat(output).contains("producer.type=KAFKA but no BotUpdatePublisher").contains(NOT_FORWARDED);
    }

    @Test
    void forwardOnly_withoutProducer_warns(CapturedOutput output) {
        validate(false, "easygram.messaging.forward-only=true");
        assertThat(output).contains("forward-only=true but no producer is configured");
    }

    @Test
    void publisherPresent_noWarning(CapturedOutput output) {
        validate(true, "easygram.messaging.producer.type=RABBIT", "easygram.messaging.forward-only=true");
        assertThat(output).doesNotContain(NOT_FORWARDED);
    }

    private static void validate(boolean withPublisher, String... properties) {
        try (GenericApplicationContext ctx = new GenericApplicationContext()) {
            TestPropertyValues.of(properties).applyTo(ctx);
            if (withPublisher) {
                ctx.registerBean(BotUpdatePublisher.class, () -> mock(BotUpdatePublisher.class));
            }
            ctx.refresh();
            EasygramUpdateProperties updateProperties = mock(EasygramUpdateProperties.class);
            when(updateProperties.transport()).thenReturn(BotTransportType.LONG_POLLING);
            new BotTransportStartupValidator(updateProperties, ctx).afterSingletonsInstantiated();
        }
    }
}
