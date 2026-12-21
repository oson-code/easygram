package uz.osoncode.easygram.webhook;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.telegram.telegrambots.meta.api.objects.Update;
import uz.osoncode.easygram.core.provider.EasygramObjectMapperProvider;
import uz.osoncode.easygram.core.util.Strings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;

/**
 * REST controller that receives incoming Telegram webhook update payloads.
 *
 * <p>Telegram delivers updates as HTTP POST requests to the URL registered via
 * {@link org.telegram.telegrambots.meta.api.methods.updates.SetWebhook}. This controller
 * listens on the path configured by the {@code easygram.update.webhook.path} property
 * (defaults to {@code /webhook}).</p>
 *
 * <p>If {@link EasygramWebhookProperties#secretToken()} is set, every request is validated against
 * the {@code X-Telegram-Bot-Api-Secret-Token} header that Telegram attaches to each delivery.
 * Requests with a missing or mismatched token are rejected with {@code 401 Unauthorized} before
 * the body is read, and bodies larger than {@link EasygramWebhookProperties#maxBodyBytes()} are
 * rejected with {@code 413 Payload Too Large} without being buffered.</p>
 *
 * <p>Accepted updates are deserialized via {@link EasygramObjectMapperProvider} and forwarded to
 * {@link WebhookBot#handleUpdate(Update)} for processing.</p>
 *
 * <p>This controller is only registered when
 * {@code easygram.update.transport=WEBHOOK}. For any other transport value the controller
 * is not instantiated, preventing autowire failures for {@link WebhookBot} which is likewise
 * absent in non-webhook deployments.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.0.1
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "easygram.update", name = "transport", havingValue = "WEBHOOK")
public class WebhookController {

    private final WebhookBot webhookBot;
    private final EasygramWebhookProperties webhookBotProperties;
    private final EasygramObjectMapperProvider objectMapperProvider;

    /** Header in which Telegram sends the secret token configured via {@code SetWebhook}. */
    static final String SECRET_TOKEN_HEADER = "X-Telegram-Bot-Api-Secret-Token";

    private static final long DEFAULT_MAX_BODY_BYTES = 1_048_576L;
    private static final int MAX_LOGGED_BODY_CHARS = 512;

    /**
     * Handles an incoming Telegram update delivered via webhook.
     *
     * <p>The path is resolved from the {@code easygram.update.webhook.path} property at startup
     * (defaults to {@code /webhook}). The method:</p>
     * <ol>
     *   <li>Validates the {@code X-Telegram-Bot-Api-Secret-Token} header when a secret token
     *       is configured — before any of the body is read.</li>
     *   <li>Rejects bodies larger than {@code easygram.update.webhook.max-body-bytes}: up front
     *       when the declared {@code Content-Length} is too large, otherwise while streaming —
     *       at most {@code max-body-bytes + 1} bytes are ever buffered.</li>
     *   <li>Deserializes the JSON body into an {@link Update} using the configured
     *       {@code ObjectMapper} and forwards it to {@link WebhookBot#handleUpdate(Update)}.</li>
     * </ol>
     *
     * @param request the incoming HTTP request
     * @return {@code 200 OK} on success or for a malformed payload (so Telegram does not retry),
     *         {@code 401 Unauthorized} if secret token validation fails,
     *         {@code 413 Payload Too Large} if the body exceeds the limit,
     *         {@code 500 Internal Server Error} if the handler throws (Telegram will retry on 5xx)
     * @throws IOException if the request body cannot be read
     * @since 0.1.0
     */
    @PostMapping("${easygram.update.webhook.path:/webhook}")
    public ResponseEntity<Void> receiveUpdate(HttpServletRequest request) throws IOException {
        if (!isAuthorized(request.getHeader(SECRET_TOKEN_HEADER))) {
            return unauthorized();
        }

        long maxBytes = maxBodyBytes();
        long declaredLength = request.getContentLengthLong();
        if (declaredLength > maxBytes) {
            return payloadTooLarge(declaredLength, maxBytes);
        }
        // Read at most maxBytes + 1 bytes: enough to detect an oversized body (e.g. chunked
        // transfer without Content-Length) without buffering it.
        int readLimit = (int) Math.min(maxBytes + 1, Integer.MAX_VALUE - 8);
        byte[] body = request.getInputStream().readNBytes(readLimit);
        if (body.length > maxBytes) {
            return payloadTooLarge(body.length, maxBytes);
        }
        return process(body);
    }

    /**
     * Handles an update whose body has already been read into a {@code String}, applying the
     * same secret-token and size checks as {@link #receiveUpdate(HttpServletRequest)}.
     *
     * <p>Not mapped to an HTTP endpoint; kept for programmatic use and tests.</p>
     *
     * @param body        the raw JSON payload sent by Telegram
     * @param secretToken the value of the {@code X-Telegram-Bot-Api-Secret-Token} header,
     *                    or {@code null} if the header is absent
     * @return the same status codes as {@link #receiveUpdate(HttpServletRequest)}
     */
    public ResponseEntity<Void> receiveUpdate(String body, String secretToken) {
        if (!isAuthorized(secretToken)) {
            return unauthorized();
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        long maxBytes = maxBodyBytes();
        if (bytes.length > maxBytes) {
            return payloadTooLarge(bytes.length, maxBytes);
        }
        return process(bytes);
    }

    private ResponseEntity<Void> process(byte[] body) {
        try {
            Update update = objectMapperProvider.provide().readValue(body, Update.class);
            webhookBot.handleUpdate(update);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // Permanently malformed JSON — return 200 so Telegram does NOT retry.
            // Retrying is pointless and wastes resources; log ERROR for operator visibility.
            log.error("Discarding webhook update: failed to deserialize JSON payload (Telegram will NOT retry) — body={}",
                    abbreviate(new String(body, StandardCharsets.UTF_8)), e);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("Failed to process webhook update — returning 500 so Telegram will retry", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
        return ResponseEntity.ok().build();
    }

    /**
     * Returns {@code true} when no secret token is configured, or when {@code provided} matches
     * it. The comparison is constant-time so the token cannot be guessed byte by byte from
     * response timings.
     */
    private boolean isAuthorized(String provided) {
        String expected = webhookBotProperties.secretToken();
        if (Strings.isBlank(expected)) {
            return true;
        }
        return Objects.nonNull(provided)
                && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                                         provided.getBytes(StandardCharsets.UTF_8));
    }

    private long maxBodyBytes() {
        return Objects.requireNonNullElse(webhookBotProperties.maxBodyBytes(), DEFAULT_MAX_BODY_BYTES);
    }

    private static ResponseEntity<Void> unauthorized() {
        log.warn("Rejected webhook request: invalid or missing secret token");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    private static ResponseEntity<Void> payloadTooLarge(long bodyBytes, long maxBytes) {
        log.warn("Rejected webhook request: body size {} bytes exceeds limit of {} bytes", bodyBytes, maxBytes);
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
    }

    private static String abbreviate(String text) {
        return text.length() <= MAX_LOGGED_BODY_CHARS ? text
                : text.substring(0, MAX_LOGGED_BODY_CHARS) + "… (" + text.length() + " chars)";
    }
}
