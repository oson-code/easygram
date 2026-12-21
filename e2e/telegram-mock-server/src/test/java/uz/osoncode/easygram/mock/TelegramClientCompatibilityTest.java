package uz.osoncode.easygram.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import okhttp3.OkHttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.longpolling.BotSession;
import org.telegram.telegrambots.longpolling.util.ExponentialBackOff;
import org.telegram.telegrambots.meta.TelegramUrl;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updates.GetUpdates;
import org.telegram.telegrambots.meta.api.methods.updates.SetWebhook;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Drives the mock with the real telegrambots 9.5 client and long-polling session — the same
 * classes easygram uses — to prove wire compatibility.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelegramClientCompatibilityTest {

    private static HttpServer webhookReceiver;
    private static final BlockingQueue<String[]> received = new LinkedBlockingQueue<>();

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    private final ObjectMapper mapper = new ObjectMapper();
    private OkHttpTelegramClient client;
    private String token;

    @DynamicPropertySource
    static void webhookRewrite(DynamicPropertyRegistry registry) throws IOException {
        webhookReceiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        webhookReceiver.createContext("/hook", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(new String[]{exchange.getRequestHeaders().getFirst("X-Telegram-Bot-Api-Secret-Token"), body});
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        webhookReceiver.start();
        registry.add("mock.webhook.url-rewrites",
                () -> "https://bot.test->http://127.0.0.1:" + webhookReceiver.getAddress().getPort());
    }

    @BeforeEach
    void setUp() {
        token = (1000 + (int) (Math.random() * 100000)) + ":test";
        client = new OkHttpTelegramClient(mapper, new OkHttpClient(), token, url());
        received.clear();
    }

    @AfterEach
    void tearDown() {
        rest.delete("/mock/bots/" + token + "/history");
    }

    private TelegramUrl url() {
        return TelegramUrl.builder().schema("http").host("127.0.0.1").port(port).testServer(false).build();
    }

    @Test
    void getMe_returnsBotUser() throws Exception {
        User me = client.execute(new GetMe());
        assertThat(me.getIsBot()).isTrue();
        assertThat(me.getId()).isEqualTo(BotState.parseBotId(token));
    }

    @Test
    void sendMessage_withInlineKeyboard_isStoredAndEditable() throws Exception {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup(List.of(new InlineKeyboardRow(
                InlineKeyboardButton.builder().text("Yes").callbackData("yes").build())));
        Message sent = client.execute(SendMessage.builder().chatId(42L).text("Hello").replyMarkup(keyboard).build());

        assertThat(sent.getText()).isEqualTo("Hello");
        assertThat(sent.getReplyMarkup().getKeyboard().get(0).get(0).getCallbackData()).isEqualTo("yes");

        EditMessageText edit = EditMessageText.builder().chatId(42L).messageId(sent.getMessageId()).text("Edited").build();
        assertThat(client.execute(edit)).isInstanceOf(Message.class);
        assertThatThrownBy(() -> client.execute(edit))
                .isInstanceOfSatisfying(TelegramApiRequestException.class,
                        e -> assertThat(e.getApiResponse()).contains("message is not modified"));
    }

    @Test
    void injectedError_surfacesAsTelegramApiRequestException() {
        rest.postForObject("/mock/bots/" + token + "/errors",
                Map.of("method", "sendMessage", "errorCode", 429, "retryAfter", 7), Object.class);

        assertThatThrownBy(() -> client.execute(SendMessage.builder().chatId(1L).text("x").build()))
                .isInstanceOfSatisfying(TelegramApiRequestException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(429);
                    assertThat(e.getParameters().getRetryAfter()).isEqualTo(7);
                });
    }

    @Test
    void longPollingSession_receivesInjectedUpdates() throws Exception {
        BlockingQueue<Update> updates = new LinkedBlockingQueue<>();
        BotSession session = new BotSession(mapper, new OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build(),
                Executors.newSingleThreadScheduledExecutor(), token, this::url,
                offset -> GetUpdates.builder().offset(offset + 1).limit(100).timeout(5).build(),
                ExponentialBackOff::new, updates::addAll);
        session.start();
        try {
            rest.postForObject("/mock/bots/" + token + "/messages", Map.of("chatId", 7, "text", "/start"), Map.class);
            rest.postForObject("/mock/bots/" + token + "/callbacks", Map.of("chatId", 7, "data", "btn"), Map.class);

            Update first = updates.poll(10, TimeUnit.SECONDS);
            Update second = updates.poll(10, TimeUnit.SECONDS);
            assertThat(first).isNotNull();
            assertThat(first.getMessage().isCommand()).isTrue();
            assertThat(first.getMessage().getText()).isEqualTo("/start");
            assertThat(second).isNotNull();
            assertThat(second.getCallbackQuery().getData()).isEqualTo("btn");
        } finally {
            session.stop();
        }
    }

    @Test
    void setWebhook_multipart_deliversUpdatesWithSecret() throws Exception {
        Boolean ok = client.execute(SetWebhook.builder().url("https://bot.test/hook").secretToken("s3cret").build());
        assertThat(ok).isTrue();

        rest.postForObject("/mock/bots/" + token + "/messages", Map.of("chatId", 9, "text", "hi"), Map.class);

        String[] delivery = received.poll(10, TimeUnit.SECONDS);
        assertThat(delivery).isNotNull();
        assertThat(delivery[0]).isEqualTo("s3cret");
        Update update = mapper.readValue(delivery[1], Update.class);
        assertThat(update.getMessage().getText()).isEqualTo("hi");

        assertThatThrownBy(() -> client.execute(GetUpdates.builder().build()))
                .isInstanceOfSatisfying(TelegramApiRequestException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(409));
    }
}
