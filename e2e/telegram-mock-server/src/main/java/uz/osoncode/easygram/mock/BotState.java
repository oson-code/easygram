package uz.osoncode.easygram.mock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the mock knows about one bot (one token). All fields are guarded by the instance
 * monitor; waiters (long polls, webhook worker, control-API waits) use {@code wait/notifyAll}.
 */
final class BotState {

    final String token;
    final long botId;
    String username;
    String firstName;

    /** Updates not yet confirmed (getUpdates) or delivered (webhook), in update_id order. */
    final Deque<Map<String, Object>> pending = new ArrayDeque<>();
    long nextUpdateId = 1;

    String webhookUrl;
    String webhookSecret;
    /** Bumped on every setWebhook/deleteWebhook so a stale delivery worker stops. */
    long webhookGeneration;

    final List<RecordedCall> calls = new ArrayList<>();
    long nextCallSeq = 1;

    final List<WebhookDelivery> deliveries = new ArrayList<>();
    long nextDeliverySeq = 1;

    final List<ErrorRule> errorRules = new ArrayList<>();
    final Map<String, ChatState> chats = new HashMap<>();
    List<Object> commands = new ArrayList<>();
    long nextCallbackId = 1;

    BotState(String token) {
        this.token = token;
        this.botId = parseBotId(token);
        this.username = "mock_" + botId + "_bot";
        this.firstName = "Mock Bot " + botId;
    }

    static long parseBotId(String token) {
        int colon = token.indexOf(':');
        try {
            return Long.parseLong(colon > 0 ? token.substring(0, colon) : token);
        } catch (NumberFormatException e) {
            return Math.abs((long) token.hashCode());
        }
    }

    ChatState chat(String chatId) {
        return chats.computeIfAbsent(chatId, ChatState::new);
    }

    Map<String, Object> botUser() {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", botId);
        user.put("is_bot", true);
        user.put("first_name", firstName);
        user.put("username", username);
        return user;
    }

    /** Takes one use of the first error rule matching {@code method}, or returns null. */
    ErrorRule takeErrorRule(String method) {
        for (ErrorRule rule : errorRules) {
            if (rule.matches(method)) {
                if (rule.remaining > 0) {
                    rule.remaining--;
                }
                if (rule.remaining == 0) {
                    errorRules.remove(rule);
                }
                return rule;
            }
        }
        return null;
    }

    void clearHistory() {
        pending.clear();
        calls.clear();
        deliveries.clear();
        errorRules.clear();
        chats.clear();
    }

    /** Per-chat message store; message ids are shared by user and bot messages, as in private chats. */
    static final class ChatState {
        final String chatId;
        int nextMessageId = 1;
        final Map<Integer, Map<String, Object>> messages = new LinkedHashMap<>();

        ChatState(String chatId) {
            this.chatId = chatId;
        }
    }

    /** A Bot API call made by the bot. */
    record RecordedCall(long seq, long timestamp, String method, Map<String, Object> params,
                        boolean ok, Integer errorCode, String description, boolean knownMethod) {
    }

    /** One webhook delivery attempt. */
    record WebhookDelivery(long seq, long timestamp, long updateId, int attempt, String url,
                           int status, String error) {
    }

    /** Makes matching Bot API calls fail with a Telegram error. */
    static final class ErrorRule {
        final String method;          // lower-case method name, or "*"
        final int errorCode;
        final String description;
        final Integer retryAfter;
        int remaining;                // < 0 = until removed

        ErrorRule(String method, int errorCode, String description, Integer retryAfter, int remaining) {
            this.method = method;
            this.errorCode = errorCode;
            this.description = description;
            this.retryAfter = retryAfter;
            this.remaining = remaining;
        }

        boolean matches(String m) {
            return "*".equals(method) || method.equals(m);
        }

        public String getMethod() { return method; }
        public int getErrorCode() { return errorCode; }
        public String getDescription() { return description; }
        public Integer getRetryAfter() { return retryAfter; }
        public int getRemaining() { return remaining; }
    }
}
