package uz.osoncode.easygram.starter;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.methods.updates.SetWebhook;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.observability.BotHealthIndicator;
import uz.osoncode.easygram.core.observability.BotInfoContributor;
import uz.osoncode.easygram.core.observability.autoconfigure.BotActuatorAutoConfiguration;
import uz.osoncode.easygram.core.provider.EasygramTelegramClientProvider;
import uz.osoncode.easygram.webhook.autoconfigure.WebhookAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * Regression test: the actuator health indicator and info contributor must be registered
 * when the {@code Bot} bean comes from a transport auto-configuration. Those sort
 * alphabetically after {@link BotActuatorAutoConfiguration}, so without explicit ordering its
 * {@code @ConditionalOnBean(Bot.class)} was evaluated before the bot existed.
 */
class ActuatorTransportOrderingTest {

    @Test
    void webhookTransport_registersHealthIndicatorAndInfoContributor() throws Exception {
        TelegramClient client = mock(TelegramClient.class);
        doReturn(User.builder().id(1L).firstName("Bot").userName("test_bot").isBot(true).build())
                .when(client).execute(any(GetMe.class));
        doReturn(true).when(client).execute(any(SetWebhook.class));

        new ApplicationContextRunner()
                .withPropertyValues(
                        "easygram.token=test-token",
                        "easygram.update.transport=WEBHOOK",
                        "easygram.update.webhook.url=https://example.com/webhook")
                // listed in alphabetical order on purpose: ordering must come from the annotations
                .withConfiguration(AutoConfigurations.of(
                        BotActuatorAutoConfiguration.class,
                        CoreAutoConfiguration.class,
                        WebhookAutoConfiguration.class))
                .withBean(EasygramTelegramClientProvider.class, () -> token -> client)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(BotHealthIndicator.class);
                    assertThat(context).hasSingleBean(BotInfoContributor.class);
                });
    }
}
