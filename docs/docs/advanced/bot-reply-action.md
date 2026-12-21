---
id: bot-reply-action
title: Custom Reply Actions (BotReplyAction)
description: Extend Easygram's reply dispatch pipeline by implementing BotReplyAction — add custom Telegram Bot API calls (forward, pin, notify) that fire alongside the built-in send/edit/callback actions.
keywords: [BotReplyAction, custom telegram action spring boot, easygram reply extension, forward message bot, pin message bot, reply action chain easygram]
---

# Custom Reply Actions (`BotReplyAction`)

`BotReplyAction` is the SPI that controls **which Telegram Bot API method(s) are called**
when a handler returns a `PlainReply` or `LocalizedReply`. Each action decides independently
whether it should fire and what API call to enqueue.

## How It Works

When a `PlainReply` or `LocalizedReply` is returned from a handler, the framework invokes
`BotReplyActionChain.execute()`. The chain:

1. Collects all `BotReplyAction` beans from the Spring context
2. Sorts them by `getOrder()` (ascending — lower = runs first)
3. Calls `supports(options, request)` on each action
4. For every action that returns `true`, calls `execute(request, response, resolvedText, options)`

Multiple actions **can and do fire in the same chain pass**. For example, when
`answerCallbackQuery = true` and `callbackAlert = false`, both `SendMessageReplyAction`
(order 10) and `AnswerCallbackQueryReplyAction` (order 20) fire — sending a message
_and_ dismissing the callback spinner.

```
BotReplyActionChain
  │
  ├── SendMessageReplyAction      (order=10)  supports when: !(callbackAlert && callbackQuery) && (!editMessage || !callbackQuery)
  ├── EditMessageReplyAction      (order=10)  supports when: !callbackAlert && editMessage && callbackQuery
  └── AnswerCallbackQueryReplyAction (order=20) supports when: answerCallbackQuery == true
```

## The `BotReplyAction` Interface

```java
public interface BotReplyAction {

    /**
     * Returns true if this action should fire for the current reply + request.
     */
    boolean supports(ReplyOptions options, BotRequest request);

    /**
     * Enqueues the Telegram API call(s) on botResponse.
     */
    void execute(BotRequest request, BotResponse response,
                 String resolvedText, ReplyOptions options);

    /**
     * Execution order. Lower = runs first. Default = 0 (before built-in actions).
     */
    default int getOrder() { return 0; }
}
```

---

## Built-in Actions

| Action class | Order | Fires when |
|---|---|---|
| `SendMessageReplyAction` | 10 | NOT (`callbackAlert` AND update is a callback query) AND (`!editMessage` OR update is not a callback query) |
| `EditMessageReplyAction` | 10 | `!callbackAlert` AND `editMessage == true` AND update **is** a callback query |
| `AnswerCallbackQueryReplyAction` | 20 | `answerCallbackQuery == true` (no-op when the update is not a callback query) |

All three are registered as `@ConditionalOnMissingBean` — replacing one does not affect
the others.

Behaviour details of the built-ins (since 0.1.0):

- **`callbackAlert` on a non-callback update** — the alert only replaces the message when
  there is a callback query to answer. On any other update (e.g. a text message),
  `SendMessageReplyAction` still sends the message.
- **No chat to send to** — when the update carries no chat (e.g. a callback from an
  inline-mode message), `SendMessageReplyAction` logs a warning and skips the message instead
  of failing, so later actions such as `AnswerCallbackQueryReplyAction` still run.
- **Inline-mode messages** — when the callback comes from an inline-mode message (it carries
  only an `inline_message_id`), `EditMessageReplyAction` edits the message by
  `inline_message_id` instead of chat id + message id.

---

## Implementing a Custom Action

### Example 1 — Forward a copy to an audit channel

```java
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.ForwardMessage;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;
import uz.osoncode.easygram.core.reply.ReplyOptions;
import uz.osoncode.easygram.core.returntypehandler.BotReplyAction;

@Component
public class AuditForwardReplyAction implements BotReplyAction {

    private static final String AUDIT_CHAT_ID = "-100123456789";

    @Override
    public boolean supports(ReplyOptions options, BotRequest request) {
        // fire for every non-callback-alert reply to an incoming message
        return !options.callbackAlert() && request.getUpdate().hasMessage();
    }

    @Override
    public void execute(BotRequest request, BotResponse response,
                        String resolvedText, ReplyOptions options) {
        // BotApiMethod calls are queued and executed in order after the chain completes
        Message incoming = request.getUpdate().getMessage();
        response.addBotApiMethod(ForwardMessage.builder()
                .chatId(AUDIT_CHAT_ID)
                .fromChatId(String.valueOf(incoming.getChatId()))
                .messageId(incoming.getMessageId())
                .build());
    }

    @Override
    public int getOrder() {
        return 30; // after built-ins at 10 and 20
    }
}
```

### Example 2 — Pin message when the handler sets a flag

Adding a custom option is not possible by extension: `ReplyOptions` is a record and
`PlainReply` is a `final` class. Do not repurpose an existing option either — every
`ReplyOptions` field is sent to Telegram (for example, `callbackUrl` becomes the `url` of
`answerCallbackQuery`). The simplest side channel is a request attribute: the handler injects
`BotRequest` and sets a flag, and the action reads it in `supports()`:

```java
@Component
public class PinMessageReplyAction implements BotReplyAction {

    public static final String PIN_ATTRIBUTE = "pinReply";

    @Override
    public boolean supports(ReplyOptions options, BotRequest request) {
        // set by the handler: botRequest.setAttribute(PinMessageReplyAction.PIN_ATTRIBUTE, true)
        return Boolean.TRUE.equals(request.getAttribute(PIN_ATTRIBUTE));
    }

    @Override
    public void execute(BotRequest request, BotResponse response,
                        String resolvedText, ReplyOptions options) {
        // PIN logic — the id of the message being sent is not known yet here (queued
        // methods run after the chain), so the actual pin must happen elsewhere.
    }
}
```

:::tip
For fully custom options (e.g., `pinMessage`, `deleteAfterSeconds`), the cleanest approach
is to create your own reply wrapper class and a corresponding `BotReturnTypeHandler` that
constructs the `ReplyOptions` + calls `BotReplyActionChain.execute()`.
:::

---

## Registration

Register the action as a Spring bean. No additional setup is required — the framework
auto-discovers all `BotReplyAction` beans in the context:

```java
// Option 1 — Spring component scan
@Component
public class MyReplyAction implements BotReplyAction { … }

// Option 2 — @Configuration bean (useful when constructor needs injection)
@Bean
public BotReplyAction auditForwardAction(AuditService auditService) {
    return new AuditForwardReplyAction(auditService);
}
```

---

## Replacing a Built-in Action

To replace `SendMessageReplyAction` entirely (e.g., to add a mandatory parse-mode):

```java
@Bean
@Primary
public SendMessageReplyAction sendMessageReplyAction(Optional<BotMarkupRegistry> registry) {
    return new SendMessageReplyAction(registry) {
        @Override
        public void execute(BotRequest request, BotResponse response,
                            String resolvedText, ReplyOptions options) {
            // your override — call super or reimplement
            super.execute(request, response, resolvedText,
                    options.withParseMode("HTML"));
        }
    };
}
```

Each built-in is created only when no bean of its own type exists
(`@ConditionalOnMissingBean(SendMessageReplyAction.class)`), so the replacement must be a
`SendMessageReplyAction` (or a subclass of it). A separate class that merely implements
`BotReplyAction` is registered **in addition to** the built-in — both would fire.

---

## Interaction with `ReplyOptions`

Every `PlainReply` or `LocalizedReply` carries a `ReplyOptions` instance. The options object
drives every `supports()` decision:

| `ReplyOptions` field | Controls which action fires |
|---|---|
| `callbackAlert = true` + callback query | Only `AnswerCallbackQueryReplyAction` (shows an alert popup) |
| `callbackAlert = true` on any other update | `SendMessageReplyAction` — the message is still sent (since 0.1.0) |
| `editMessage = true` + callback query | `EditMessageReplyAction` |
| `answerCallbackQuery = true` | `AnswerCallbackQueryReplyAction` in addition to send/edit |
| `parseMode`, `disableNotification`, `protectContent`, `messageThreadId`, `replyParameters`, `linkPreviewOptions` | Forwarded to `SendMessage`; `EditMessageText` receives only `parseMode` and `linkPreviewOptions` |

---

## See Also

- [Return Types](../core-concepts/return-types) — `PlainReply` and `LocalizedReply` usage
- [Custom Return-Type Handlers](./custom-return-handlers) — handle entirely new return types
- [Custom Filters](./custom-filters) — cross-cutting concerns around every update
