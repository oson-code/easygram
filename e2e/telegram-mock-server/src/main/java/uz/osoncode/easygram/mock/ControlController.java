package uz.osoncode.easygram.mock;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Control API for tests ({@code /mock/**}): inject updates, read what the bots sent, wait for
 * calls / webhook deliveries, inject Telegram errors and reset state. Waiting endpoints take
 * {@code since} (last seen sequence number), {@code count} and {@code waitMs}.
 */
@RestController
@RequestMapping("/mock")
class ControlController {

    private final MockRegistry registry;
    private final WebhookDeliverer webhookDeliverer;
    private final ObjectMapper mapper;

    ControlController(MockRegistry registry, WebhookDeliverer webhookDeliverer, ObjectMapper mapper) {
        this.registry = registry;
        this.webhookDeliverer = webhookDeliverer;
        this.mapper = mapper;
    }

    @GetMapping("/health")
    Map<String, Object> health() {
        return Map.of("status", "UP");
    }

    /** Clears updates, calls, chats, deliveries and error rules of every bot; keeps identities and webhooks. */
    @PostMapping("/reset")
    Map<String, Object> reset() {
        for (BotState s : registry.all()) {
            synchronized (s) {
                s.clearHistory();
                s.notifyAll();
            }
        }
        return Map.of("reset", true);
    }

    @GetMapping("/bots")
    List<Map<String, Object>> bots() {
        return registry.all().stream().map(this::summary).toList();
    }

    @GetMapping("/bots/{token}")
    Map<String, Object> bot(@PathVariable String token) {
        return summary(registry.bot(token));
    }

    /** Sets the identity returned by getMe. */
    @PutMapping("/bots/{token}")
    Map<String, Object> configure(@PathVariable String token, @RequestBody Map<String, String> body) {
        BotState s = registry.bot(token);
        synchronized (s) {
            if (body.get("username") != null) s.username = body.get("username");
            if (body.get("firstName") != null) s.firstName = body.get("firstName");
        }
        return summary(s);
    }

    @DeleteMapping("/bots/{token}/history")
    Map<String, Object> clear(@PathVariable String token) {
        BotState s = registry.bot(token);
        synchronized (s) {
            s.clearHistory();
            s.notifyAll();
        }
        return summary(s);
    }

    // ── injecting updates ────────────────────────────────────────────────────────────────────

    /** A user message (or, with {@code editMessageId}, an edited message). */
    @PostMapping("/bots/{token}/messages")
    Map<String, Object> message(@PathVariable String token, @RequestBody MockRegistry.UserMessageRequest body) {
        return registry.userMessageUpdate(registry.bot(token), body);
    }

    /** A callback-query button press on the bot's latest (or the given) message. */
    @PostMapping("/bots/{token}/callbacks")
    Map<String, Object> callback(@PathVariable String token, @RequestBody MockRegistry.CallbackRequest body) {
        return registry.callbackUpdate(registry.bot(token), body);
    }

    /** Any raw update JSON; {@code update_id} is assigned by the mock. */
    @PostMapping("/bots/{token}/updates")
    Map<String, Object> update(@PathVariable String token, @RequestBody Map<String, Object> update) {
        return registry.enqueue(registry.bot(token), update);
    }

    // ── inspecting / waiting ─────────────────────────────────────────────────────────────────

    @GetMapping("/bots/{token}/calls")
    Map<String, Object> calls(@PathVariable String token,
                              @RequestParam(required = false) String method,
                              @RequestParam(required = false) String chatId,
                              @RequestParam(defaultValue = "0") long since,
                              @RequestParam(defaultValue = "1") int count,
                              @RequestParam(defaultValue = "0") long waitMs) throws InterruptedException {
        BotState s = registry.bot(token);
        List<BotState.RecordedCall> calls = registry.awaitCalls(s, since,
                c -> (method == null || c.method().equalsIgnoreCase(method))
                        && (chatId == null || Objects.equals(chatId, String.valueOf(c.params().get("chat_id")))),
                count, waitMs);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("calls", calls);
        synchronized (s) {
            result.put("lastSeq", s.nextCallSeq - 1);
        }
        return result;
    }

    @GetMapping("/bots/{token}/chats/{chatId}/messages")
    List<Map<String, Object>> chatMessages(@PathVariable String token, @PathVariable String chatId) {
        BotState s = registry.bot(token);
        synchronized (s) {
            return List.copyOf(s.chat(chatId).messages.values());
        }
    }

    // ── error injection ──────────────────────────────────────────────────────────────────────

    /** Makes the next {@code times} calls of {@code method} ("*" = any) fail; times &lt; 0 = until cleared. */
    @PostMapping("/bots/{token}/errors")
    List<BotState.ErrorRule> addError(@PathVariable String token, @RequestBody ErrorRequest body) {
        BotState s = registry.bot(token);
        synchronized (s) {
            s.errorRules.add(new BotState.ErrorRule(body.method().toLowerCase(Locale.ROOT), body.errorCode(),
                    body.description() != null ? body.description() : defaultDescription(body),
                    body.retryAfter(), body.times() != null ? body.times() : 1));
            return List.copyOf(s.errorRules);
        }
    }

    @DeleteMapping("/bots/{token}/errors")
    Map<String, Object> clearErrors(@PathVariable String token) {
        BotState s = registry.bot(token);
        synchronized (s) {
            s.errorRules.clear();
        }
        return Map.of("cleared", true);
    }

    // ── webhook ──────────────────────────────────────────────────────────────────────────────

    @GetMapping("/bots/{token}/webhook/deliveries")
    Map<String, Object> deliveries(@PathVariable String token,
                                   @RequestParam(defaultValue = "0") long since,
                                   @RequestParam(defaultValue = "1") int count,
                                   @RequestParam(defaultValue = "0") long waitMs) throws InterruptedException {
        BotState s = registry.bot(token);
        return Map.of("deliveries", registry.awaitDeliveries(s, since, count, waitMs));
    }

    /**
     * Posts a body straight to the registered webhook, bypassing the queue — for testing how the
     * bot treats bad secrets, malformed JSON or oversized bodies. Uses the registered secret
     * unless {@code secretToken} is given ({@code ""} = send no header).
     */
    @PostMapping("/bots/{token}/webhook/send")
    ResponseEntity<Map<String, Object>> sendRaw(@PathVariable String token, @RequestBody WebhookSendRequest body)
            throws JsonProcessingException {
        BotState s = registry.bot(token);
        String url;
        String secret;
        synchronized (s) {
            url = s.webhookUrl;
            secret = body.secretToken() != null ? (body.secretToken().isEmpty() ? null : body.secretToken())
                    : s.webhookSecret;
        }
        if (url == null) {
            return ResponseEntity.status(409).body(Map.of("error", "no webhook registered"));
        }
        String payload = body.body() instanceof String raw ? raw : mapper.writeValueAsString(body.body());
        WebhookDeliverer.Result result = webhookDeliverer.post(url, secret, payload);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", result.status());
        response.put("error", result.error());
        return ResponseEntity.ok(response);
    }

    private Map<String, Object> summary(BotState s) {
        synchronized (s) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("token", s.token);
            m.put("id", s.botId);
            m.put("username", s.username);
            m.put("webhookUrl", s.webhookUrl);
            m.put("webhookSecretSet", s.webhookSecret != null);
            m.put("pendingUpdates", s.pending.size());
            m.put("calls", s.calls.size());
            m.put("lastCallSeq", s.nextCallSeq - 1);
            m.put("lastDeliverySeq", s.nextDeliverySeq - 1);
            m.put("errorRules", List.copyOf(s.errorRules));
            return m;
        }
    }

    private static String defaultDescription(ErrorRequest r) {
        return switch (r.errorCode()) {
            case 400 -> "Bad Request: injected by mock";
            case 403 -> "Forbidden: bot was blocked by the user";
            case 429 -> "Too Many Requests: retry after " + (r.retryAfter() != null ? r.retryAfter() : 1);
            default -> "Internal Server Error: injected by mock";
        };
    }

    record ErrorRequest(String method, int errorCode, String description, Integer retryAfter, Integer times) {
    }

    record WebhookSendRequest(Object body, String secretToken) {
    }
}
