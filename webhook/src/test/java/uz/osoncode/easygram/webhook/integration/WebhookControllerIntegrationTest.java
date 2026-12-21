package uz.osoncode.easygram.webhook.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.objects.Update;
import uz.osoncode.easygram.core.bot.EasygramProperties;
import uz.osoncode.easygram.core.dispatcher.BotDispatcher;
import uz.osoncode.easygram.core.exceptionhandler.BotExceptionHandlerRegistry;
import uz.osoncode.easygram.core.filter.BotFilter;
import uz.osoncode.easygram.core.handler.BotHandler;
import uz.osoncode.easygram.core.handler.BotHandlerRegistry;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;
import uz.osoncode.easygram.core.provider.EasygramExecutorServiceProvider;
import uz.osoncode.easygram.core.provider.EasygramObjectMapperProvider;
import uz.osoncode.easygram.core.provider.EasygramTelegramClientProvider;
import uz.osoncode.easygram.webhook.EasygramWebhookProperties;
import uz.osoncode.easygram.webhook.WebhookBot;
import uz.osoncode.easygram.webhook.WebhookController;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * Integration tests for {@link WebhookController} — tests HTTP routing and body deserialization
 * without starting a full Spring context.
 */
class WebhookControllerIntegrationTest {

    private static final AtomicBoolean UPDATE_HANDLED = new AtomicBoolean(false);

    private WebhookController controller;
    private EasygramWebhookProperties webhookProperties;
    private EasygramObjectMapperProvider mapperProvider;
    private WebhookBot webhookBot;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        var telegramClient = mock(org.telegram.telegrambots.meta.generics.TelegramClient.class);
        var botUser = org.telegram.telegrambots.meta.api.objects.User.builder()
                .id(1L)
                .firstName("Bot")
                .userName("test_bot")
                .isBot(true)
                .build();
        doReturn(botUser).when(telegramClient).execute(any(GetMe.class));

        EasygramProperties props = new EasygramProperties("test-token");
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", null, false, 1_048_576L, 40, false, false);

        BotHandlerRegistry registry = new BotHandlerRegistry();
        // Register a no-op default handler so the dispatcher doesn't throw for valid updates
        registry.registerDefault(new BotHandler() {
            @Override public boolean supports(BotRequest req) { return true; }
            @Override public void handle(BotRequest req, BotResponse resp) {}
            @Override public String info() { return "test-noop"; }
        });
        BotDispatcher dispatcher = new BotDispatcher(registry);

        webhookBot = new WebhookBot(
                props,
                webhookProperties,
                List.of(),
                List.of(),
                dispatcher,
                new BotExceptionHandlerRegistry(),
                token -> telegramClient,
                () -> java.util.concurrent.Executors.newSingleThreadExecutor()
        );

        mapperProvider = ObjectMapper::new;
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);
    }

    @Test
    void validUpdate_returns200() throws Exception {
        String updateJson = """
                {"update_id":1,"message":{"message_id":1,"text":"hello",
                "chat":{"id":1,"type":"private"},"from":{"id":1,"is_bot":false,"first_name":"Test"},
                "date":1700000000}}
                """;

        ResponseEntity<Void> response = controller.receiveUpdate(updateJson, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void invalidJson_returns200() {
        // Permanently bad JSON → 200 so Telegram does NOT retry (retrying is pointless)
        ResponseEntity<Void> response = controller.receiveUpdate("{ invalid json }", null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void handlerException_returns500() throws Exception {
        // Wire a bot whose dispatcher always throws so Telegram gets a 500 and retries
        BotHandlerRegistry throwingRegistry = new BotHandlerRegistry();
        throwingRegistry.registerDefault(new BotHandler() {
            @Override public boolean supports(BotRequest req) { return true; }
            @Override public void handle(BotRequest req, BotResponse resp) {
                throw new RuntimeException("simulated handler failure");
            }
            @Override public String info() { return "test-throwing"; }
        });
        BotDispatcher throwingDispatcher = new BotDispatcher(throwingRegistry);

        var throwingBot = new WebhookBot(
                new EasygramProperties("test-token"),
                webhookProperties,
                List.of(),
                List.of(),
                throwingDispatcher,
                new BotExceptionHandlerRegistry(),
                token -> mock(org.telegram.telegrambots.meta.generics.TelegramClient.class),
                () -> java.util.concurrent.Executors.newSingleThreadExecutor()
        );
        WebhookController throwingController =
                new WebhookController(throwingBot, webhookProperties, mapperProvider);

        String updateJson = """
                {"update_id":99,"message":{"message_id":99,"text":"fail",
                "chat":{"id":1,"type":"private"},"from":{"id":1,"is_bot":false,"first_name":"Test"},
                "date":1700000000}}
                """;

        ResponseEntity<Void> response = throwingController.receiveUpdate(updateJson, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void withSecretToken_correctToken_returns200() {
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", "my-secret", false, 1_048_576L, 40, false, false);
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);

        String updateJson = """
                {"update_id":2,"message":{"message_id":2,"text":"hi",
                "chat":{"id":1,"type":"private"},"from":{"id":1,"is_bot":false,"first_name":"Test"},
                "date":1700000000}}
                """;

        ResponseEntity<Void> response = controller.receiveUpdate(updateJson, "my-secret");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void withSecretToken_wrongToken_returns401() {
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", "my-secret", false, 1_048_576L, 40, false, false);
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);

        String updateJson = """
                {"update_id":3,"message":{"message_id":3,"text":"hey",
                "chat":{"id":1,"type":"private"},"from":{"id":1,"is_bot":false,"first_name":"Test"},
                "date":1700000000}}
                """;

        ResponseEntity<Void> response = controller.receiveUpdate(updateJson, "wrong-token");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void withSecretToken_missingHeader_returns401() {
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", "my-secret", false, 1_048_576L, 40, false, false);
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);

        String updateJson = """
                {"update_id":4,"message":{"message_id":4,"text":"test",
                "chat":{"id":1,"type":"private"},"from":{"id":1,"is_bot":false,"first_name":"Test"},
                "date":1700000000}}
                """;

        ResponseEntity<Void> response = controller.receiveUpdate(updateJson, null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void oversizedBody_returns413() {
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", null, false, 10L, 40, false, false);
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);

        // Body longer than 10 bytes
        String bigBody = "x".repeat(100);

        ResponseEntity<Void> response = controller.receiveUpdate(bigBody, null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
    }

    // ── servlet endpoint: checks run before the body is read ─────────────────

    @Test
    void servlet_validUpdate_returns200() throws Exception {
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/webhook");
        request.setContent("{\"update_id\": 1}".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        assertThat(controller.receiveUpdate(request).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void servlet_wrongToken_returns401_withoutReadingBody() throws Exception {
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", "my-secret", false, 1_048_576L, 40, false, false);
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);
        jakarta.servlet.http.HttpServletRequest request = mock(jakarta.servlet.http.HttpServletRequest.class);
        org.mockito.Mockito.when(request.getHeader("X-Telegram-Bot-Api-Secret-Token")).thenReturn("wrong");

        assertThat(controller.receiveUpdate(request).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        org.mockito.Mockito.verify(request, org.mockito.Mockito.never()).getInputStream();
    }

    @Test
    void servlet_declaredLengthTooLarge_returns413_withoutReadingBody() throws Exception {
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", null, false, 10L, 40, false, false);
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);
        jakarta.servlet.http.HttpServletRequest request = mock(jakarta.servlet.http.HttpServletRequest.class);
        org.mockito.Mockito.when(request.getContentLengthLong()).thenReturn(10_000_000L);

        assertThat(controller.receiveUpdate(request).getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        org.mockito.Mockito.verify(request, org.mockito.Mockito.never()).getInputStream();
    }

    @Test
    void servlet_undeclaredLengthTooLarge_returns413_readingAtMostLimitPlusOne() throws Exception {
        webhookProperties = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", null, false, 10L, 40, false, false);
        controller = new WebhookController(webhookBot, webhookProperties, mapperProvider);
        java.io.ByteArrayInputStream source = new java.io.ByteArrayInputStream(new byte[1_000]);
        jakarta.servlet.http.HttpServletRequest request = mock(jakarta.servlet.http.HttpServletRequest.class);
        org.mockito.Mockito.when(request.getContentLengthLong()).thenReturn(-1L);   // chunked
        org.mockito.Mockito.when(request.getInputStream())
                .thenReturn(new org.springframework.mock.web.DelegatingServletInputStream(source));

        assertThat(controller.receiveUpdate(request).getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(source.available()).isEqualTo(1_000 - 11);
    }

    // ── WebhookBot: a blank secret token is not sent to SetWebhook ───────────

    @Test
    void blankSecretToken_isNotSentToSetWebhook() throws Exception {
        var telegramClient = mock(org.telegram.telegrambots.meta.generics.TelegramClient.class);
        var botUser = org.telegram.telegrambots.meta.api.objects.User.builder()
                .id(1L).firstName("Bot").userName("test_bot").isBot(true).build();
        doReturn(botUser).when(telegramClient).execute(any(GetMe.class));
        doReturn(true).when(telegramClient).execute(any(org.telegram.telegrambots.meta.api.methods.updates.SetWebhook.class));
        EasygramWebhookProperties blankSecret = new EasygramWebhookProperties(
                "https://example.com/webhook", "/webhook", "   ", false, 1_048_576L, 40, false, false);
        WebhookBot bot = new WebhookBot(
                new EasygramProperties("test-token"), blankSecret, List.of(), List.of(),
                new BotDispatcher(new BotHandlerRegistry()), new BotExceptionHandlerRegistry(),
                token -> telegramClient, () -> java.util.concurrent.Executors.newSingleThreadExecutor());

        bot.afterPropertiesSet();

        var captor = org.mockito.ArgumentCaptor.forClass(org.telegram.telegrambots.meta.api.methods.updates.SetWebhook.class);
        org.mockito.Mockito.verify(telegramClient, org.mockito.Mockito.atLeastOnce()).execute(captor.capture());
        List<?> sent = captor.getAllValues();   // may also hold GetMe, depending on captor type-checking
        assertThat(sent)
                .filteredOn(org.telegram.telegrambots.meta.api.methods.updates.SetWebhook.class::isInstance)
                .singleElement()
                .extracting("secretToken")
                .isNull();
        bot.destroy();
    }
}
