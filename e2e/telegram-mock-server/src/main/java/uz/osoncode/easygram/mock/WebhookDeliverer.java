package uz.osoncode.easygram.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Pushes queued updates to a bot's webhook, one at a time and in order, like Telegram does:
 * POST with the {@code X-Telegram-Bot-Api-Secret-Token} header; a non-2xx answer is retried
 * {@code mock.webhook.max-attempts} times, then the update is dropped.
 */
@Component
class WebhookDeliverer {

    static final String SECRET_HEADER = "X-Telegram-Bot-Api-Secret-Token";
    private static final Logger log = LoggerFactory.getLogger(WebhookDeliverer.class);

    private final MockProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    WebhookDeliverer(MockProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    /** Starts the delivery worker for the current webhook registration; it stops when it changes. */
    void start(BotState s, long generation) {
        Thread worker = new Thread(() -> run(s, generation), "webhook-" + s.botId + "-" + generation);
        worker.setDaemon(true);
        worker.start();
    }

    private void run(BotState s, long generation) {
        try {
            while (true) {
                Map<String, Object> update;
                String url;
                String secret;
                synchronized (s) {
                    while (s.webhookGeneration == generation && s.pending.isEmpty()) {
                        s.wait();
                    }
                    if (s.webhookGeneration != generation) {
                        return;
                    }
                    update = s.pending.peekFirst();
                    url = properties.webhook().rewrite(s.webhookUrl);
                    secret = s.webhookSecret;
                }
                long updateId = ((Number) update.get("update_id")).longValue();
                boolean delivered = false;
                for (int attempt = 1; attempt <= properties.webhook().maxAttempts() && !delivered; attempt++) {
                    Result r = post(url, secret, mapper.writeValueAsString(update));
                    delivered = r.status >= 200 && r.status < 300;
                    synchronized (s) {
                        s.deliveries.add(new BotState.WebhookDelivery(s.nextDeliverySeq++, System.currentTimeMillis(),
                                updateId, attempt, url, r.status, r.error));
                        s.notifyAll();
                        if (s.webhookGeneration != generation) {
                            return;
                        }
                    }
                    log.info("[bot {}] webhook update {} attempt {} -> {}", s.botId, updateId, attempt,
                            r.error != null ? r.error : r.status);
                    if (!delivered) {
                        Thread.sleep(properties.webhook().retryDelayMs());
                    }
                }
                synchronized (s) {
                    s.pending.remove(update);   // delivered, or dropped after the last attempt
                    s.notifyAll();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("[bot {}] webhook worker failed", s.botId, e);
        }
    }

    /** Posts {@code body} to {@code url} (after URL rewriting) — also used by the control API. */
    Result post(String url, String secret, String body) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(properties.webhook().rewrite(url)))
                    .timeout(Duration.ofSeconds(60))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (secret != null) {
                request.header(SECRET_HEADER, secret);
            }
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Result(response.statusCode(), null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(-1, "interrupted");
        } catch (Exception e) {
            return new Result(-1, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    record Result(int status, String error) {
    }
}
