---
id: whatsnew-0.1.0
title: What's New in 0.1.0
description: Summary of Easygram 0.1.0 — invocation filters ordered by getOrder() (breaking), working catch-all mappings, controller-scoped exception handlers, startup ordering fixes for every transport, webhook hardening, RabbitMQ dead-lettering, and Maven Central releases from CI.
keywords: [easygram 0.1.0, telegram bot java 0.1.0 changelog, invocation filter order, catch-all handler, exception handler scope, webhook security, rabbitmq dead letter, long polling timeout]
---

# What's New in 0.1.0

Easygram **0.1.0** is a reliability release: 26 bug fixes across `core`, `core-api`, `core-i18n`,
`core-observability`, `longpolling`, `webhook` and `messaging-api`, each shipped with regression
tests, fixes to 9 sample bots, and an end-to-end suite that runs every sample bot against a mock
Telegram Bot API.

There is **one breaking change**: the order of handler invocation filters
([below](#1-breaking-invocation-filters-run-in-getorder-order)). Several fixes make documented
behaviour actually happen, which can change what a running bot does. Read the
[0.0.7 → 0.1.0 migration guide](./migration/0.0.7-to-0.1.0.md) before upgrading.

---

## 1. Breaking: invocation filters run in `getOrder()` order

`BotHandlerInvocationFilter` beans used to run in bean registration order, and `getOrder()` was
ignored. A bean that replaced a built-in filter, such as a custom `ReturnTypeDispatchFilter`, ran
first, before the handler method had returned anything, and no reply was sent.

Filters are now sorted by `getOrder()` (stable for equal orders), and the built-in stages are
spaced so a custom filter can run before the handler method, between two stages, or after all of
them:

| Constant (`BotHandlerInvocationFilterOrder`) | 0.0.7 | 0.1.0 |
|---|---|---|
| `METHOD_INVOCATION` | `Integer.MIN_VALUE` | `0` |
| `MARKUP_APPLICATION` | `Integer.MIN_VALUE + 1` | `100` |
| `RETURN_TYPE_DISPATCH` | `Integer.MIN_VALUE + 2` | `200` |
| `CHAT_STATE_UPDATE` | `Integer.MIN_VALUE + 3` | `300` |

```java
@Bean
public BotHandlerInvocationFilter auditFilter() {
    return new BotHandlerInvocationFilter() {
        @Override
        public int getOrder() { return -100; }   // negative: runs before the handler method

        @Override
        public void invoke(BotHandlerInvocationContext ctx, BotHandlerInvocationChain chain)
                throws InvocationTargetException, IllegalAccessException {
            log.info("Invoking {}", ctx.getMethod().getName());
            chain.proceed(ctx);
        }
    };
}
```

📖 [Custom Filters](./advanced/custom-filters.md)

---

## 2. Routing

| Fix | Before 0.1.0 | Now |
|---|---|---|
| **Catch-all mappings** | `@BotCommand()`, `@BotText()` and `@BotCallbackQuery()` with an empty value never matched. | They match every update of their kind and, at equal `@BotOrder`, lose to specific mappings. A global `@BotDefaultHandler` yields to the per-kind defaults. |
| **Commands addressed to another bot** | `/start@OtherBot` in a group triggered this bot's `/start` handler. | A `@username` suffix is accepted only when it names this bot (case-insensitive). |
| **Command followed by a newline** | `/start` followed by a line break matched no command. | The command ends at the first whitespace of any kind. |
| **`BotChatState.ANY`** | `@BotChatState(BotChatState.ANY)` never matched; `@BotForwardChatState(ANY)` failed at startup; a repeated state value threw on every update. | `ANY` means "no state restriction", `@BotForwardChatState(ANY)` clears the state, and duplicate values are ignored. |
| **`Message` arguments for edits and channels** | A `Message` or `@BotTextValue` parameter was `null` in `@BotEditedMessage` and channel-post handlers. | They resolve from `edited_message`, `channel_post`, `edited_channel_post`, `business_message` and `edited_business_message`. |
| **Missing primitive `@BotCommandQueryParam`** | `int age` without a value failed with "argument type mismatch". | The primitive default (`0` / `false`) is passed, so `@Min` and similar constraints report it. |
| **Callbacks without data** | A game button (no `data`) threw a `NullPointerException` in dynamic callback routing. | It falls through to `@BotDefaultCallbackQuery`. |

📖 [Handlers](./core-concepts/handlers.md) · [Chat State](./core-concepts/chat-state.md) · [Parameter Injection](./core-concepts/parameter-injection.md)

---

## 3. Exception handling

- **Handled once.** An exception used to be routed to `@BotExceptionHandler` once per filter on
  its way out, so handlers ran, logged and replied several times. It is now routed exactly once.
- **Cause chain.** When no handler matches the exception itself, its causes are searched, as in
  Spring MVC. The sender wraps the checked `TelegramApiException` in a `RuntimeException`, so a
  `@BotExceptionHandler(TelegramApiException.class)` now actually receives it.
- **Controller scope.** An `@BotExceptionHandler` declared in a `@BotController` handles only
  exceptions raised while that controller handled the update, and is consulted before any
  `@BotControllerAdvice` handler. Two controllers may each handle the same exception type.
- **429 is transient.** Telegram's `429 Too Many Requests` is rethrown like 5xx and network
  errors instead of being suppressed with the other 4xx responses, so handlers can retry or alert.

📖 [Exception Handling](./core-concepts/exception-handling.md)

---

## 4. Replies

| Fix | Now |
|---|---|
| **Inline-mode edits** | `editMessage` replies to callbacks from inline-mode messages edit by `inline_message_id` (they threw a `NullPointerException`). Edits also keep `linkPreviewOptions`. |
| **`callbackAlert` on a non-callback update** | The message is sent; it is suppressed only when a callback query is being answered. |
| **Reply without a chat** | The message is skipped with a warning and the callback query is still answered, so the button stops spinning. |
| **`removeMarkup()`** | An explicit removal wins over `@BotReplyMarkup` and the state-bound keyboard. |
| **`List<? extends BotApiMethod<?>>` return type** | Handled. No return-type handler claimed it before, so the handler's reply failed every time it ran. |
| **`PlainReply` / `LocalizedReply` builders** | `markupId()` no longer discards earlier `markupParams` and `keyboard`. `LocalizedReply.Builder` treats `null` like `PlainReply.Builder` does: `callbackCacheTime(null)` and `callbackUrl(null)` clear the value. |

📖 [Return Types](./core-concepts/return-types.md) · [Bot Reply Actions](./advanced/bot-reply-action.md)

---

## 5. Transports and startup

- **Handlers are registered before any update source starts.** Handler, markup and exception
  handler registration moved from `ApplicationRunner` to `afterSingletonsInstantiated()`. Kafka
  and RabbitMQ listeners and the webhook endpoint start earlier than application runners, so the
  first updates, typically the backlog queued while the bot was down, met an empty registry. A
  duplicate mapping now fails context startup itself.
- **Long polling** is a `SmartLifecycle`: it starts polling after every handler is registered and
  stops first on shutdown. Its HTTP client no longer times out idle polls: when the configured
  read or call timeout is shorter than `timeout-seconds` + 15 s, a derived client with a long
  enough timeout is used (sharing the pool, dispatcher and interceptors). Previously every idle
  poll failed and the back-off grew to minutes.
- **Webhook** checks the secret token, then the declared `Content-Length`, before reading the
  body, reads at most `max-body-bytes` + 1 bytes (413 above the limit), and compares the secret in
  constant time. A blank `easygram.update.webhook.secret-token`, such as an unset environment
  variable, is no longer sent to `setWebhook`, which made startup fail.
- **RabbitMQ consumer** rejects a failed message without requeue
  (`AmqpRejectAndDontRequeueException`) instead of ACKing it, so it reaches the queue's
  Dead-Letter Exchange when one is configured.
- **Producer warning.** The "no `BotUpdatePublisher`" warning fires only when forwarding was
  requested, and names the missing broker library when `easygram.messaging.producer.type` is set.

📖 [Long Polling](./transports/long-polling-guide.md) · [Webhook](./transports/webhook-guide.md) · [RabbitMQ Consumer](./transports/rabbitmq-consumer-guide.md)

---

## 6. Observability

- The bot **health indicator and info contributor** are registered again. Their auto-configuration
  was evaluated before the transport that defines the bot, so they were silently skipped.
- The **`easygram.update` observation is current** while the update is dispatched. Spans created by
  handlers, the Telegram client and message publishers are now its children instead of new root
  spans, and logs carry the trace id.

📖 [Observability](./advanced/observability.md)

---

## 7. Project and tooling

- **Releases** are published to Maven Central by GitHub Actions when a GitHub release is
  published, after the full build, tests and end-to-end suite pass.
- **End-to-end suite** (`e2e/`): a mock Telegram Bot API, every sample bot in Docker with Kafka,
  RabbitMQ and Tempo, and 28 scenarios; `e2e/run.sh` builds, runs and tears it down. CI runs it on
  every pull request.
- **Building from source** no longer needs `-Dgpg.skip=true`: signing happens only in the
  `release` Maven profile.
- **Samples** were fixed so that each one runs as documented (see `samples/README.md`).

📖 [Contributing](./contributing.md)

---

## Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>
```
