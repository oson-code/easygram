package uz.osoncode.easygram.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Implements the Bot API methods the bots call. Behaviour follows the real API closely enough
 * for end-to-end tests: method names are case-insensitive, errors use Telegram's envelope and
 * status codes, {@code getUpdates} long-polls and conflicts with an active webhook, and edits
 * that change nothing fail with "message is not modified".
 */
@Component
class TelegramApi {

    private static final Logger log = LoggerFactory.getLogger(TelegramApi.class);

    /** Methods answered with {@code true}. */
    private static final Set<String> TRUE_METHODS = Set.of(
            "answercallbackquery", "answerinlinequery", "answerprecheckoutquery", "answershippingquery",
            "sendchataction", "deletemessage", "deletemessages", "deletemycommands", "setchatmenubutton",
            "setmydescription", "setmyshortdescription", "setmyname", "setmydefaultadministratorrights",
            "setmessagereaction", "pinchatmessage", "unpinchatmessage", "unpinallchatmessages",
            "approvechatjoinrequest", "declinechatjoinrequest", "banchatmember", "unbanchatmember",
            "restrictchatmember", "leavechat", "close", "logout");

    private final MockRegistry registry;
    private final MockProperties properties;
    private final WebhookDeliverer webhookDeliverer;
    private final ObjectMapper mapper;

    TelegramApi(MockRegistry registry, MockProperties properties, WebhookDeliverer webhookDeliverer,
                ObjectMapper mapper) {
        this.registry = registry;
        this.properties = properties;
        this.webhookDeliverer = webhookDeliverer;
        this.mapper = mapper;
    }

    ApiResult call(String token, String method, Map<String, Object> params) throws InterruptedException {
        BotState s = registry.bot(token);
        String m = method.toLowerCase(Locale.ROOT);
        ApiResult result;
        boolean known;
        synchronized (s) {
            BotState.ErrorRule rule = s.takeErrorRule(m);
            if (rule != null) {
                known = true;
                result = ApiResult.error(rule.errorCode, rule.description, rule.retryAfter);
            } else {
                known = isKnown(m);
                result = dispatch(s, m, params);
            }
            boolean emptyPoll = "getupdates".equals(m) && result.ok() && ((List<?>) result.result()).isEmpty();
            if (!emptyPoll) {
                s.calls.add(new BotState.RecordedCall(s.nextCallSeq++, System.currentTimeMillis(), method,
                        params, result.ok(), (Integer) result.body().get("error_code"),
                        (String) result.body().get("description"), known));
                s.notifyAll();
            }
        }
        if (!"getupdates".equals(m) || !((result.result() instanceof List<?> l) && l.isEmpty())) {
            log.info("[bot {}] {} {} -> {}", s.botId, method, summary(params),
                    result.ok() ? "ok" : result.body().get("error_code") + " " + result.body().get("description"));
        }
        if (!known) {
            log.warn("[bot {}] method '{}' is not implemented by the mock — answered with true", s.botId, method);
        }
        return result;
    }

    private ApiResult dispatch(BotState s, String m, Map<String, Object> p) throws InterruptedException {
        switch (m) {
            case "getme":
                Map<String, Object> me = s.botUser();
                me.put("can_join_groups", true);
                me.put("can_read_all_group_messages", false);
                me.put("supports_inline_queries", false);
                return ApiResult.ok(me);
            case "getupdates":
                return getUpdates(s, p);
            case "setwebhook":
                return setWebhook(s, p);
            case "deletewebhook":
                s.webhookUrl = null;
                s.webhookSecret = null;
                s.webhookGeneration++;
                if (Params.bool(p, "drop_pending_updates")) s.pending.clear();
                s.notifyAll();
                return ApiResult.ok(true);
            case "getwebhookinfo":
                Map<String, Object> info = new LinkedHashMap<>();
                info.put("url", s.webhookUrl == null ? "" : s.webhookUrl);
                info.put("has_custom_certificate", false);
                info.put("pending_update_count", s.pending.size());
                info.put("max_connections", 40);
                return ApiResult.ok(info);
            case "sendmessage":
                return sendMessage(s, p);
            case "editmessagetext":
            case "editmessagecaption":
            case "editmessagereplymarkup":
                return editMessage(s, m, p);
            case "setmycommands":
                Object commands = p.get("commands");
                s.commands = commands instanceof List<?> list ? new ArrayList<>(list) : new ArrayList<>();
                return ApiResult.ok(true);
            case "getmycommands":
                return ApiResult.ok(s.commands);
            case "getchat":
                return requireChat(p) == null ? ApiResult.badRequest("chat_id is empty")
                        : ApiResult.ok(MockRegistry.chatJson(requireChat(p), null, null));
            case "getchatmember":
                return ApiResult.ok(Map.of("status", "member",
                        "user", MockRegistry.user(Params.longVal(p, "user_id", 1), null, null, null, null)));
            case "copymessage":
                return requireChat(p) == null ? ApiResult.badRequest("chat_id is empty")
                        : ApiResult.ok(Map.of("message_id", s.chat(requireChat(p)).nextMessageId++));
            case "sendmediagroup":
                return requireChat(p) == null ? ApiResult.badRequest("chat_id is empty")
                        : ApiResult.ok(List.of(newBotMessage(s, requireChat(p), p)));
            default:
                if (m.startsWith("send") || "forwardmessage".equals(m)) {
                    return requireChat(p) == null ? ApiResult.badRequest("chat_id is empty")
                            : ApiResult.ok(newBotMessage(s, requireChat(p), p));
                }
                return ApiResult.ok(true);
        }
    }

    private boolean isKnown(String m) {
        return TRUE_METHODS.contains(m) || m.startsWith("send") || Set.of("getme", "getupdates", "setwebhook",
                "deletewebhook", "getwebhookinfo", "editmessagetext", "editmessagecaption",
                "editmessagereplymarkup", "setmycommands", "getmycommands", "getchat", "getchatmember",
                "copymessage", "forwardmessage").contains(m);
    }

    private ApiResult getUpdates(BotState s, Map<String, Object> p) throws InterruptedException {
        if (s.webhookUrl != null) {
            return ApiResult.error(409, "Conflict: can't use getUpdates method while webhook is active; "
                    + "use deleteWebhook to delete the webhook first", null);
        }
        long offset = Params.longVal(p, "offset", 0);
        int limit = (int) Math.max(1, Math.min(100, Params.longVal(p, "limit", 100)));
        long timeout = Math.max(0, Math.min(properties.maxLongPollSeconds(), Params.longVal(p, "timeout", 0)));
        if (offset > 0) {
            // Calling getUpdates with an offset confirms every update with a lower id.
            s.pending.removeIf(u -> updateId(u) < offset);
        }
        long deadline = System.currentTimeMillis() + timeout * 1000;
        while (true) {
            List<Map<String, Object>> batch = s.pending.stream()
                    .filter(u -> updateId(u) >= offset).limit(limit).toList();
            long remaining = deadline - System.currentTimeMillis();
            if (!batch.isEmpty() || remaining <= 0 || s.webhookUrl != null) {
                return ApiResult.ok(new ArrayList<>(batch));
            }
            s.wait(remaining);
        }
    }

    private ApiResult setWebhook(BotState s, Map<String, Object> p) {
        String url = Params.str(p, "url");
        if (url == null || url.isBlank()) {
            s.webhookUrl = null;
            s.webhookGeneration++;
            s.notifyAll();
            return ApiResult.ok(true);
        }
        if (!url.startsWith("https://")) {
            return ApiResult.badRequest("bad webhook: An HTTPS URL must be provided for webhook");
        }
        String secret = Params.str(p, "secret_token");
        if (secret != null && !secret.matches("[A-Za-z0-9_-]{1,256}")) {
            return ApiResult.badRequest("bad webhook: secret token contains unallowed characters");
        }
        s.webhookUrl = url;
        s.webhookSecret = secret;
        if (Params.bool(p, "drop_pending_updates")) s.pending.clear();
        s.webhookGeneration++;
        webhookDeliverer.start(s, s.webhookGeneration);
        s.notifyAll();
        return ApiResult.ok(true);
    }

    private ApiResult sendMessage(BotState s, Map<String, Object> p) {
        String chatId = requireChat(p);
        if (chatId == null) return ApiResult.badRequest("chat_id is empty");
        String text = Params.str(p, "text");
        if (text == null || text.isEmpty()) return ApiResult.badRequest("message text is empty");
        if (text.length() > 4096) return ApiResult.badRequest("message is too long");
        return ApiResult.ok(newBotMessage(s, chatId, p));
    }

    private ApiResult editMessage(BotState s, String m, Map<String, Object> p) {
        if (Params.str(p, "inline_message_id") != null) {
            return ApiResult.ok(true);
        }
        String chatId = requireChat(p);
        if (chatId == null) return ApiResult.badRequest("chat_id is empty");
        Map<String, Object> message = s.chat(chatId).messages.get((int) Params.longVal(p, "message_id", -1));
        if (message == null) return ApiResult.badRequest("message to edit not found");

        Map<String, Object> updated = new LinkedHashMap<>(message);
        if ("editmessagetext".equals(m)) {
            String text = Params.str(p, "text");
            if (text == null || text.isEmpty()) return ApiResult.badRequest("message text is empty");
            updated.put("text", text);
        } else if ("editmessagecaption".equals(m)) {
            updated.put("caption", Params.str(p, "caption"));
        }
        Map<String, Object> markup = Params.object(p, "reply_markup", mapper);
        if (markup != null && markup.containsKey("inline_keyboard")) {
            updated.put("reply_markup", markup);
        } else if ("editmessagereplymarkup".equals(m)) {
            updated.remove("reply_markup");
        }
        if (Objects.equals(stripEditDate(updated), stripEditDate(message))) {
            return ApiResult.badRequest("message is not modified: specified new message content and reply "
                    + "markup are exactly the same as a current content and reply markup of the message");
        }
        updated.put("edit_date", MockRegistry.now());
        s.chat(chatId).messages.put((Integer) updated.get("message_id"), updated);
        return ApiResult.ok(updated);
    }

    private static Map<String, Object> stripEditDate(Map<String, Object> message) {
        Map<String, Object> copy = new LinkedHashMap<>(message);
        copy.remove("edit_date");
        return copy;
    }

    private Map<String, Object> newBotMessage(BotState s, String chatId, Map<String, Object> p) {
        BotState.ChatState chat = s.chat(chatId);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("message_id", chat.nextMessageId++);
        message.put("from", s.botUser());
        message.put("chat", MockRegistry.chatJson(chatId, null, null));
        message.put("date", MockRegistry.now());
        if (p.get("text") != null) message.put("text", Params.str(p, "text"));
        if (p.get("caption") != null) message.put("caption", Params.str(p, "caption"));
        Map<String, Object> markup = Params.object(p, "reply_markup", mapper);
        if (markup != null && markup.containsKey("inline_keyboard")) {
            message.put("reply_markup", markup);    // only inline keyboards are echoed back
        }
        chat.messages.put((Integer) message.get("message_id"), message);
        return message;
    }

    private static String requireChat(Map<String, Object> p) {
        String chatId = Params.str(p, "chat_id");
        return chatId == null || chatId.isBlank() ? null : chatId;
    }

    private static long updateId(Map<String, Object> update) {
        return ((Number) update.get("update_id")).longValue();
    }

    private static String summary(Map<String, Object> p) {
        StringBuilder sb = new StringBuilder();
        for (String key : List.of("chat_id", "text", "callback_query_id", "url", "offset")) {
            if (p.containsKey(key)) {
                String value = String.valueOf(p.get(key)).replace('\n', ' ');
                sb.append(key).append('=').append(value.length() > 60 ? value.substring(0, 60) + "…" : value).append(' ');
            }
        }
        return sb.toString().trim();
    }
}
