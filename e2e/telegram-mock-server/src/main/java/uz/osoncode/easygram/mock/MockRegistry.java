package uz.osoncode.easygram.mock;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Holds the state of every bot seen by the mock and builds the updates the control API injects.
 */
@Component
class MockRegistry {

    private final Map<String, BotState> bots = new ConcurrentHashMap<>();

    BotState bot(String token) {
        return bots.computeIfAbsent(token, BotState::new);
    }

    List<BotState> all() {
        return new ArrayList<>(bots.values());
    }

    static long now() {
        return Instant.now().getEpochSecond();
    }

    // ── updates ──────────────────────────────────────────────────────────────────────────────

    /** Assigns an update_id (when missing), queues the update and wakes pollers / the webhook worker. */
    Map<String, Object> enqueue(BotState s, Map<String, Object> update) {
        synchronized (s) {
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("update_id", s.nextUpdateId++);
            update.forEach((k, v) -> { if (!"update_id".equals(k)) copy.put(k, v); });
            s.pending.addLast(copy);
            s.notifyAll();
            return copy;
        }
    }

    Map<String, Object> userMessageUpdate(BotState s, UserMessageRequest req) {
        synchronized (s) {
            String chatId = String.valueOf(req.chatId());
            BotState.ChatState chat = s.chat(chatId);
            Map<String, Object> message;
            if (req.editMessageId() != null) {
                Map<String, Object> original = chat.messages.get(req.editMessageId());
                message = original != null ? new LinkedHashMap<>(original) : new LinkedHashMap<>();
                message.put("message_id", req.editMessageId());
                message.put("edit_date", now());
            } else {
                message = new LinkedHashMap<>();
                message.put("message_id", chat.nextMessageId++);
            }
            message.put("from", user(req.userId() != null ? req.userId() : req.chatId(), req.firstName(),
                    req.lastName(), req.username(), req.languageCode()));
            message.put("chat", chatJson(chatId, req.firstName(), req.username()));
            message.putIfAbsent("date", now());
            if (req.text() != null) {
                message.put("text", req.text());
                if (req.text().startsWith("/")) {
                    int end = req.text().split("\\s", 2)[0].length();
                    message.put("entities", List.of(Map.of("type", "bot_command", "offset", 0, "length", end)));
                } else {
                    message.remove("entities");
                }
            }
            if (req.contact() != null) message.put("contact", req.contact());
            if (req.location() != null) message.put("location", req.location());
            if (req.extra() != null) message.putAll(req.extra());
            chat.messages.put((Integer) message.get("message_id"), message);

            Map<String, Object> update = new LinkedHashMap<>();
            update.put(req.editMessageId() != null ? "edited_message" : "message", message);
            return enqueue(s, update);
        }
    }

    Map<String, Object> callbackUpdate(BotState s, CallbackRequest req) {
        synchronized (s) {
            String chatId = String.valueOf(req.chatId());
            Map<String, Object> query = new LinkedHashMap<>();
            query.put("id", "mock-cb-" + s.botId + "-" + s.nextCallbackId++);
            query.put("from", user(req.userId() != null ? req.userId() : req.chatId(), req.firstName(),
                    null, null, req.languageCode()));
            query.put("chat_instance", "mock-ci-" + chatId);
            if (Boolean.TRUE.equals(req.inline())) {
                query.put("inline_message_id", "mock-inline-" + chatId);
            } else {
                query.put("message", callbackMessage(s, chatId, req.messageId()));
            }
            if (req.data() != null) {
                query.put("data", req.data());
            }
            return enqueue(s, Map.of("callback_query", query));
        }
    }

    /** The message the callback button belongs to: the given one, else the bot's latest message. */
    private Map<String, Object> callbackMessage(BotState s, String chatId, Integer messageId) {
        BotState.ChatState chat = s.chat(chatId);
        Map<String, Object> found = null;
        if (messageId != null) {
            found = chat.messages.get(messageId);
        } else {
            for (Map<String, Object> m : chat.messages.values()) {
                if (m.get("from") instanceof Map<?, ?> from && Boolean.TRUE.equals(from.get("is_bot"))) {
                    found = m;
                }
            }
        }
        if (found != null) {
            return found;
        }
        Map<String, Object> minimal = new LinkedHashMap<>();
        minimal.put("message_id", messageId != null ? messageId : 1);
        minimal.put("from", s.botUser());
        minimal.put("chat", chatJson(chatId, null, null));
        minimal.put("date", now());
        minimal.put("text", "(message not known to the mock)");
        return minimal;
    }

    static Map<String, Object> user(Object id, String firstName, String lastName, String username, String lang) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", Long.parseLong(String.valueOf(id)));
        user.put("is_bot", false);
        user.put("first_name", firstName != null ? firstName : "Tester");
        if (lastName != null) user.put("last_name", lastName);
        if (username != null) user.put("username", username);
        user.put("language_code", lang != null ? lang : "en");
        return user;
    }

    static Map<String, Object> chatJson(String chatId, String firstName, String username) {
        Map<String, Object> chat = new LinkedHashMap<>();
        if (chatId.startsWith("@")) {
            chat.put("id", -1_000_000_000_000L - Math.abs((long) chatId.hashCode()));
            chat.put("type", "channel");
            chat.put("username", chatId.substring(1));
            chat.put("title", chatId.substring(1));
            return chat;
        }
        long id = Long.parseLong(chatId);
        chat.put("id", id);
        if (id > 0) {
            chat.put("type", "private");
            chat.put("first_name", firstName != null ? firstName : "Tester");
            if (username != null) chat.put("username", username);
        } else {
            chat.put("type", "supergroup");
            chat.put("title", "Group " + id);
        }
        return chat;
    }

    // ── waiting helpers for the control API ─────────────────────────────────────────────────

    List<BotState.RecordedCall> awaitCalls(BotState s, long since, Predicate<BotState.RecordedCall> filter,
                                           int count, long waitMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + waitMs;
        synchronized (s) {
            while (true) {
                List<BotState.RecordedCall> matches = s.calls.stream()
                        .filter(c -> c.seq() > since).filter(filter).toList();
                long remaining = deadline - System.currentTimeMillis();
                if (matches.size() >= count || remaining <= 0) {
                    return matches;
                }
                s.wait(remaining);
            }
        }
    }

    List<BotState.WebhookDelivery> awaitDeliveries(BotState s, long since, int count, long waitMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + waitMs;
        synchronized (s) {
            while (true) {
                List<BotState.WebhookDelivery> matches = s.deliveries.stream()
                        .filter(d -> d.seq() > since).toList();
                long remaining = deadline - System.currentTimeMillis();
                if (matches.size() >= count || remaining <= 0) {
                    return matches;
                }
                s.wait(remaining);
            }
        }
    }

    /** Body of {@code POST /mock/bots/{token}/messages}. */
    record UserMessageRequest(Long chatId, String text, Long userId, String firstName, String lastName,
                              String username, String languageCode, Map<String, Object> contact,
                              Map<String, Object> location, Integer editMessageId, Map<String, Object> extra) {
    }

    /** Body of {@code POST /mock/bots/{token}/callbacks}. */
    record CallbackRequest(Long chatId, String data, Integer messageId, Long userId, String firstName,
                           String languageCode, Boolean inline) {
    }
}
