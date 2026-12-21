---
id: faq
title: Frequently Asked Questions
description: Frequently asked questions about Easygram — transport configuration, missing beans, property key changes, consumer startup issues, and general Spring Boot Telegram bot troubleshooting.
keywords: [easygram faq, telegram bot troubleshooting spring boot, telegram bot not starting, easygram properties help]
---

# Frequently Asked Questions

## Getting Started

### Q: How do I get a Telegram bot token?
**A:** Message [@BotFather](https://t.me/BotFather) on Telegram:
1. Type `/newbot`
2. Choose a name and username
3. Copy the token provided

### Q: Can I run Easygram without Spring Boot?
**A:** No, Easygram is built on Spring Boot. You need Spring Boot 3.5.x.

### Q: Which version of Java is required?
**A:** Java 17 or higher is required.

### Q: Why does my long-polling bot start a web server on port 8080?
**A:** `spring-boot-starter` includes the webhook transport and with it Spring Web, so Spring Boot
starts an embedded web server for every transport. Change `server.port` if 8080 is taken, or set
`spring.main.web-application-type: none` for a bot that serves no HTTP endpoints (not with the
webhook transport).

### Q: I'm upgrading from 0.0.7 — what changed?
**A:** See the [0.0.7 → 0.1.0 migration guide](migration/0.0.7-to-0.1.0.md). Questions marked
*(0.1.0)* below describe behaviour that changed in that release.

## Handlers

### Q: How do I handle multiple update types in one method?
**A:** Use `@BotDefaultHandler` to catch anything, or handle specific types separately:

```java
@BotCommand("/help")
public String help() { ... }

@BotText("help")
public String helpText() { ... }
```

### Q: How do I prioritize handlers when multiple match?
**A:** Use `@BotOrder` with lower values = higher priority (default: `Integer.MAX_VALUE`).

### Q: An empty `@BotCommand()` / `@BotText()` handler started running *(0.1.0)*
**A:** An empty value is a catch-all for its update kind: `@BotCommand()` matches every command,
`@BotText()` every text, `@BotCallbackQuery()` every callback query that no specific mapping
handles. Before 0.1.0 it matched nothing. Remove it, or give it a value, if you did not mean that.

### Q: In a group, `/start@OtherBot` doesn't reach my `/start` handler *(0.1.0)*
**A:** That is intended: a command addressed to another bot is ignored. `/start` and
`/start@YourBot` (the username is compared case-insensitively) still match.

### Q: My `@BotExceptionHandler` no longer catches exceptions from other controllers *(0.1.0)*
**A:** An exception handler declared in a `@BotController` only handles exceptions raised while
that controller handled the update. Move handlers meant to be global into a `@BotControllerAdvice`
class; exceptions thrown by filters also reach only advice handlers.

### Q: How do I catch `TelegramApiException` from replies the framework sends?
**A:** Declare `@BotExceptionHandler(TelegramApiException.class)`. The sender wraps the Telegram
error in a `RuntimeException`; when no handler matches the exception itself, its cause chain is
searched. Client errors (4xx) are logged and suppressed — except `429 Too Many Requests`, which is
rethrown together with 5xx and network errors. Each exception is routed to the handlers once.

## Chat State

### Q: Can I store state in a database?
**A:** Yes! Implement `BotChatStateService` and register as `@Bean`:

```java
@Bean
public BotChatStateService myStateService() {
    return new JdbcChatStateService();
}
```

### Q: How do I clear state?
**A:** Use `@BotClearChatState` annotation on handler methods.

### Q: What if user doesn't have a state?
**A:** State handlers are skipped; non-state handlers are tried instead. Tier 2 and Tier 3 handlers execute normally.

## Keyboard & Markup

### Q: Can I send inline buttons (keyboard)?
**A:** Yes! Use `PlainReply` with a directly-built keyboard:

```java
InlineKeyboardMarkup kb = InlineKeyboardMarkup.builder()
    .keyboardRow(new InlineKeyboardRow(List.of(
        InlineKeyboardButton.builder().text("Yes").callbackData("yes").build(),
        InlineKeyboardButton.builder().text("No").callbackData("no").build()
    ))).build();

return PlainReply.of("Choose:").withKeyboard(kb);
```

Or register a keyboard factory in a `@BotConfiguration` class and attach it via `.withMarkup("my_keyboard")`.

### Q: Can I use dynamic keyboards?
**A:** Yes — two approaches:

**Approach 1 — inline (direct):** Build and attach the keyboard at return time:
```java
ReplyKeyboardMarkup kb = ReplyKeyboardMarkup.builder()
    .keyboardRow(new KeyboardRow(List.of(new KeyboardButton(option1))))
    .resizeKeyboard(true).build();
return PlainReply.of("Pick one:").withKeyboard(kb);
```

**Approach 2 — registry with params:** Pass runtime data to a registered factory:
```java
// In handler:
return PlainReply.of("Pick one:").withMarkup("item_list", Map.of("items", myItems));

// In @BotConfiguration:
@BotMarkup("item_list")
public InlineKeyboardMarkup itemList(BotMarkupContext ctx) {
    List<String> items = ctx.get("items");
    // build keyboard from items...
}
```

## Deployment

### Q: Should I use long-polling or webhook?
**A:**
- **Development/Testing:** Long-polling (simpler)
- **Production/High traffic:** Webhook (lower latency, scalable)

### Q: Can I run multiple bot instances?
**A:** Not with long polling: Telegram allows only one `getUpdates` poller per token, so a second
instance gets `409 Conflict` errors. To run several instances, either use the webhook transport
behind a load balancer, or let one producer bot publish updates to Kafka or RabbitMQ and run the
instances with `KAFKA_CONSUMER` or `RABBIT_CONSUMER`. In both cases replace the in-memory
`BotChatStateService` with a shared one (Redis, JDBC) — see
[Chat State Backends](advanced/chat-state-backends.md).

### Q: Can I scale horizontally?
**A:** Yes! Use a consumer transport (Kafka or RabbitMQ) or webhook, with a shared state backend.
See [Broker Publishing](advanced/broker-publishing.md) and the
[Kafka consumer guide](transports/kafka-consumer-guide.md).

## Errors & Troubleshooting

### Q: My handlers aren't matching
**A:** Check:
1. Handler annotation and message content match exactly (case-sensitive)
2. State matches current user state (if using `@BotChatState`)
3. Handler order (`@BotOrder`) — higher priority may match first
4. `@BotController` is in a scanned package

### Q: "No qualifying bean of type BotChatStateService"
**A:** `core-chatstate` is a dependency of `core`, so every Easygram module brings the in-memory
default. Check that it was not excluded from your build:
```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>core-chatstate</artifactId>
    <version>0.1.0</version>
</dependency>
```

### Q: Bot doesn't respond
**A:** Check:
1. Token is correct (copy from @BotFather)
2. Spring Boot started without errors
3. Bot is listening on port 8080 (or configured port)
4. Firewall allows outbound HTTPS (Telegram API)
5. Telegram API status is healthy

### Q: Webhook returns 500 error
**A:** The webhook answers 500 when processing the update threw an exception that no
`@BotExceptionHandler` handled — including "No handler found for update" when nothing matches and
there is no default handler. Telegram then redelivers the update. Check the server logs for the
exception, and add an exception handler or a `@BotDefaultHandler`.

Other status codes:
- **401** — the `X-Telegram-Bot-Api-Secret-Token` header does not match `easygram.update.webhook.secret-token`
- **413** — the body is larger than `easygram.update.webhook.max-body-bytes` (default 1 MiB)

Malformed JSON is answered with 200 so that Telegram does not retry it. See the
[Webhook guide](transports/webhook-guide.md).

### Q: Where are the metrics, traces and health indicator?
**A:** They live in `core-observability`, which `spring-boot-starter` declares as optional — add
`uz.osoncode.easygram:core-observability:0.1.0` (and Spring Boot Actuator) to your dependencies.
See [Observability](advanced/observability.md).

## Performance

### Q: How many updates per second can it handle?
**A:** Depends on:
- Handler complexity
- Database/external service calls
- Hardware
- Number of bot instances
- Transport type (webhook > long-polling)

Typical: 100-1000 updates/second per instance.

### Q: Should I use async/reactive programming?
**A:** Easygram is synchronous by default (fine for most use cases). For high-throughput async processing, consider Kafka consumer transport.

## API Calls

### Q: Can I send multiple messages?
**A:** Yes! Return a `Collection<BotApiMethod<?>>`:

```java
return Arrays.asList(
    SendMessage.builder()...build(),
    SendMessage.builder()...build()
);
```

### Q: Can I edit a message?
**A:** Yes! Return `EditMessageText` API call:

```java
return EditMessageText.builder()
    .chatId(chatId)
    .messageId(messageId)
    .text("Updated")
    .build();
```

## Internationalization

### Q: "No qualifying bean of type BotMessageSource" (or `BotKeyboardFactory`)
**A:** i18n is disabled by default. Enable it:
```yaml
easygram:
  i18n:
    enabled: true
```
`spring-boot-starter` already includes `core-i18n`; without the starter, add
`uz.osoncode.easygram:core-i18n:0.1.0`.

### Q: How do I add multiple languages?
**A:** Set `easygram.i18n.enabled: true` and `spring.messages.basename: messages/bot`, then add message files:
```
resources/
  messages/
    bot.properties
    bot_en.properties
    bot_de.properties
    bot_fr.properties
```

See [i18n Setup](advanced/i18n-setup.md) for details.

---

Still have questions? Open an [issue on GitHub](https://github.com/oson-code/easygram/issues) or start a [discussion](https://github.com/oson-code/easygram/discussions).
