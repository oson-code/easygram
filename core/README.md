# core

> The processing engine of the Easygram framework.
> Provides annotation-driven routing, the filter pipeline, argument resolution, and return-type handling.

## Maven Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>core</artifactId>
    <version>0.1.0</version>
</dependency>
```

> **Note:** `spring-boot-starter` (and every transport module) includes `core` transitively. You only need this explicit dependency if you are building a custom transport or extension module.

## What It Does

The core module contains the framework engine:
- Scans `@BotController` beans and routes updates to matching handler methods
- Executes the `BotFilter` pipeline on every incoming update
- Resolves method parameters via `BotArgumentResolver` implementations
- Handles method return values via `BotReturnTypeHandler` implementations
- Dispatches exception handling to `@BotExceptionHandler` methods

### Processing pipeline

```mermaid
flowchart TD
    U[Telegram Update] --> FC[Filter chain\nsorted by getOrder]
    FC --> CTX[BotContextSetterFilter\nresolve User + Chat]
    CTX --> PUB[BotUpdatePublishingFilter\nforward to broker — optional]
    PUB --> D[BotDispatcher]
    D --> SH[1 · stateHandlers\nhas @BotChatState values]
    SH -->|no match| BH[2 · botHandlers\nno state restriction]
    BH -->|no match| DH[3 · defaultHandlers\n@BotDefaultHandler etc.]
    SH -->|match| H[Handler method invocation\nargument resolution + return-type handling]
    BH -->|match| H
    DH -->|match| H
    H --> SEND[BotApiMethodsSenderFilter\nexecute queued BotApiMethod calls]
    SEND --> TG[Telegram API]
```

### Handler dispatch tiers

The dispatcher routes each update through **three ordered tiers**, stopping at the first
successful match:

| Tier | Handlers included | Searched first? |
|------|-------------------|-----------------|
| **stateHandlers** | All methods with at least one value in `@BotChatState` | ✅ Yes |
| **botHandlers** | All spec-type handlers with no state restriction | 2nd |
| **defaultHandlers** | All fallback handlers (`@BotDefaultHandler`, etc.) with no state restriction | Last |

This guarantees that state-specific handlers always take precedence over generic fallbacks
without requiring any manual ordering. A fallback annotation such as `@BotTextDefault` that carries a
non-empty `@BotChatState` is promoted to the state tier.

Within a tier, handlers are sorted by `@BotOrder`; at equal order a state-restricted handler comes
before an unrestricted one and a specific mapping before a catch-all. **Exactly one** handler — the
first that matches — is invoked per update. If no handler in any tier matches, the dispatcher throws
an `IllegalStateException`, which is routed to your `@BotExceptionHandler`s like any other error;
declare a `@BotDefaultHandler` to avoid it.

Handlers are registered when the application context finishes creating its singletons — before any
update source (long polling, webhook endpoint, Kafka/RabbitMQ listeners) starts — so the first
updates, including a backlog queued while the bot was down, always find the handlers registered. Two methods with the
same mapping (annotation, value and effective chat state) fail startup with a `BeanCreationException`.

## @BotController

All handler methods must reside in a class annotated with `@BotController`.

```java
@BotController
public class MyBotHandler {
    // handler methods here
}
```

## Handler Annotations

All handler methods must reside in a class annotated with **`@BotController`** (a specialised `@Component`).

| Annotation | Description | Example |
|---|---|---|
| `@BotCommand` | Matches bot command messages | `@BotCommand("/start")` |
| `@BotDefaultCommand` | Fallback for unmatched commands | `@BotDefaultCommand` |
| `@BotText` | Matches exact plain-text messages | `@BotText("hello")` |
| `@BotTextPattern` | Matches text against a regular expression | `@BotTextPattern("^\\d+$")` |
| `@BotTextDefault` | Fallback for unmatched (non-command) text messages | `@BotTextDefault` |
| `@BotReplyButton` | Matches a reply-keyboard button press (exact text; message key with `core-i18n`) | `@BotReplyButton("Settings")` |
| `@BotCallbackQuery` | Matches callback queries by `data` value | `@BotCallbackQuery("btn_ok")` |
| `@BotDynamicCallbackQuery` | Matches callback buttons by the type of their stored `BotDynamicCallbackData` | `@BotDynamicCallbackQuery("product")` |
| `@BotDefaultCallbackQuery` | Fallback for unmatched callback queries | `@BotDefaultCallbackQuery` |
| `@BotContact` | Matches contact-sharing messages | `@BotContact` |
| `@BotLocation` | Matches location-sharing messages | `@BotLocation` |
| `@BotInlineQuery` | Matches inline queries (by exact query text, or all when empty) | `@BotInlineQuery` |
| `@BotDefaultHandler` | Global fallback for any unmatched update | `@BotDefaultHandler` |
| `@BotExceptionHandler` | Handles a specific exception type | `@BotExceptionHandler(Throwable.class)` |

Edited messages, channel posts, polls, payments, chat-member changes, join requests, business
messages and paid-media purchases each have their own annotation — see the full list in
[core-api/README.md](../core-api/README.md#handler-annotations).

- `@BotCommand()`, `@BotText()` and `@BotCallbackQuery()` with an **empty value** are catch-alls for
  their update kind; at equal `@BotOrder` a handler with a specific value wins.
- `@BotCommand` only matches commands addressed to this bot: `/start@OtherBot` in a group is ignored.

## Parameter Injection

Mix and match parameters in any order — the framework resolves them automatically.
Every type can also be wrapped in `Optional<T>` (e.g. `Optional<User>`) — `Optional.empty()` is injected when no value is available.

| Parameter | Description |
|---|---|
| `@BotCommandValue String` | The matched command string (e.g. `"/start"`) |
| `@BotTextValue String` | The full message text |
| `@BotCallbackQueryData String` | The `data` field of a callback query |
| `@BotCommandQueryParam T` | Typed arg parsed from the command (e.g. `/start 42` → `42`); a missing primitive gets `0` / `false` |
| `@BotInlineQueryValue String` | The inline query text |
| `Update` | Raw Telegram `Update` object |
| `Message` | The message — also for edited, channel-post and business-message updates |
| `User` | Resolved sender |
| `Chat` | Resolved chat |
| `Contact` | Shared contact object |
| `Location` | Shared location object |
| `CallbackQuery` | Full `CallbackQuery` object |
| `InlineQuery`, `Poll`, `PreCheckoutQuery`, … | The matching part of the update ([full list](../core-api/README.md#parameter-injection-annotations)) |
| `BotDynamicCallbackData` | Payload of the pressed dynamic callback button |
| `TelegramClient` | Telegram API client for direct calls |
| `BotRequest` | Full request context (update + metadata) |
| `BotResponse` | Response accumulator — imperatively add `BotApiMethod` instances |
| `BotMetadata` | Metadata about the current bot (token, username, ID) |
| `Locale` | *(core-i18n)* The user's resolved locale |
| `Throwable` (subtype) | *(Exception handlers only)* The thrown exception |
| `Optional<T>` | Any of the above wrapped in Optional; `Optional.empty()` when unavailable |

> `BotChatStateService` is **not** a method parameter — no argument resolver supports it. Inject it
> (and any other Spring bean) through the controller's constructor.

### Validating handler arguments

When a Jakarta Bean Validation `Validator` is available (`core` depends on
`spring-boot-starter-validation`), resolved arguments are validated before the handler runs.
A violation throws `ConstraintViolationException`, which an `@BotExceptionHandler` can catch:

```java
@BotCommand("/age")
public String setAge(@BotCommandQueryParam @Min(1) @Max(120) int age) {
    return "Age set to " + age;
}

@BotExceptionHandler(ConstraintViolationException.class)
public String onInvalid(ConstraintViolationException ex) {
    return "⚠️ " + ex.getMessage();
}
```

## Return Types

| Return Type | Behaviour |
|---|---|
| `void` | Nothing is sent; use side-effects or `BotResponse` |
| `BotApiMethod<?>` (e.g. `SendMessage`) | Executed via the Telegram client |
| `Collection<BotApiMethod<?>>` (also `List<? extends BotApiMethod<?>>`) | Each element executed in order |
| `String` | Sent as a plain-text reply to the originating chat |
| `PlainReply` | Plain text with optional `MessageFormat` args (`PlainReply.of("Hi, {0}!", name)`), keyboard / markup ID, parse mode, edit-message and callback-answer options |
| `LocalizedReply` | Message key resolved via `BotMessageSource`, then sent like `PlainReply` (requires `core-i18n` with `easygram.i18n.enabled: true`) |
| `Collection<Object>` / `List<Object>` | **Mixed collection** — each element dispatched to the matching handler by runtime type |

> `PlainTextTemplate` (and `LocalizedTemplate` in `core-i18n`) were removed in 0.0.6 — use
> `PlainReply` / `LocalizedReply` with `{0}`-style arguments instead.

### Mixed collections

Return a heterogeneous `Collection<Object>` to send multiple different response types
from a single handler:

```java
@BotCommand("/demo")
public List<Object> onDemo(User user) {
    return List.of(
        "Hello " + user.getFirstName() + "!",         // → SendMessage (plain text)
        LocalizedReply.of("welcome"),                  // → resolved i18n SendMessage
        SendMessage.builder()                          // → BotApiMethod sent directly
                .chatId(...)
                .text("raw api message")
                .build()
    );
}
```

Any element type that has a registered `BotReturnTypeHandler` with `supportsElement`
implemented is valid. Elements with no matching handler are dropped with a `WARN` log.

## Chat State with `@BotChatState`

Restrict a handler to run only when the chat is in a specific state. Combine with
`BotChatStateService` to drive multi-step conversation flows.

```java
@BotController
public class OrderFlow {

    private final BotChatStateService states;   // injected through the constructor

    public OrderFlow(BotChatStateService states) {
        this.states = states;
    }

    @BotCommand("/order")
    public String start(Chat chat) {
        states.setState(chat.getId(), "AWAITING_PRODUCT");
        return "Which product?";
    }

    @BotTextDefault
    @BotChatState("AWAITING_PRODUCT")
    public String collectProduct(@BotTextValue String product, Chat chat) {
        states.setState(chat.getId(), "AWAITING_QTY");
        return "How many \"" + product + "\"?";
    }

    @BotTextDefault
    @BotChatState("AWAITING_QTY")
    public String collectQty(@BotTextValue String qty, Chat chat) {
        states.clearState(chat.getId());
        return "Order placed: " + qty + " unit(s). ✅";
    }
}
```

State is keyed by chat ID — the framework checks `@BotChatState` against
`BotChatStateService.getState(chat.getId())`.

Apply `@BotChatState` at the **class level** to set a default for all methods. Override
on individual methods with a different (or empty) array. See
[core-chatstate/README.md](../core-chatstate/README.md) for the full guide.

## Annotation-driven State Transitions

Instead of injecting `BotChatStateService` just to call `setState`, apply
`@BotForwardChatState` or `@BotClearChatState` **on the handler method itself**.
The framework sets the state automatically **after** the handler returns successfully.

### `@BotForwardChatState`

Moves the chat to a new state after the handler completes:

```java
@BotCommand("/start")
@BotForwardChatState("AWAITING_NAME")
public String startRegistration() {
    return "Step 1/3 — What is your full name?";
}
```

No `BotChatStateService` injection needed.

`@BotForwardChatState(BotForwardChatState.ANY)` (a blank value) clears the state instead.

### `@BotClearChatState`

Clears the chat state (`BotChatStateService.clearState`) after the handler completes:

```java
@BotTextDefault
@BotChatState("AWAITING_CITY")
@BotClearChatState
public String collectCity(@BotTextValue String city) {
    return "🎉 Registration complete! City: " + city;
}
```

### Combined example (compare with manual approach)

```java
// ── Before (manual; states = constructor-injected BotChatStateService) ──
@BotCommand("/register")
@BotChatState
public String start(Chat chat) {
    states.setState(chat.getId(), "AWAITING_NAME");
    return "What is your name?";
}

@BotTextDefault
@BotChatState("AWAITING_CITY")
public String collectCity(@BotTextValue String city, Chat chat) {
    states.clearState(chat.getId());
    return "Done! City: " + city;
}

// ── After (annotation-driven) ────────────────────────
@BotCommand("/register")
@BotChatState
@BotForwardChatState("AWAITING_NAME")
public String start() {
    return "What is your name?";
}

@BotTextDefault
@BotChatState("AWAITING_CITY")
@BotClearChatState
public String collectCity(@BotTextValue String city) {
    return "Done! City: " + city;
}
```

> **When NOT to use annotations:** if the state transition is conditional (e.g. state
> advances only when the input is valid), keep calling `BotChatStateService` directly.
> Annotations always apply unconditionally after a successful return.

See [core-chatstate/README.md](../core-chatstate/README.md) for the full chat-state guide.

## Handler Ordering with `@BotOrder`

When several methods in the same tier match an update, `@BotOrder` decides which one is invoked —
only the first match runs. **Lower = higher priority.** Default is `Integer.MAX_VALUE`.

```java
@BotController
public class PriorityExample {

    @BotCommand("/start")
    @BotOrder(1)                    // wins for "/start"
    public String onStart(User user) { ... }

    @BotCommand()                   // catch-all: every other command addressed to this bot
    @BotOrder(10)
    public String onOtherCommand(@BotCommandValue String cmd) { ... }
}
```

Two methods with an identical mapping (e.g. two `@BotCommand("/start")` without different
`@BotChatState`s) are rejected at startup — `@BotOrder` does not make them coexist.

## Exception Handling with `@BotExceptionHandler`

Declare `@BotExceptionHandler` inside a `@BotController` to handle a specific exception type
raised while **that controller** handled the update, or inside a `@BotControllerAdvice` to handle
it globally (optionally scoped with `basePackages`, `assignableTypes` or `annotations`):

```java
@BotControllerAdvice
public class GlobalErrors {

    @BotExceptionHandler(Throwable.class)
    public List<SendMessage> onError(Update update, Throwable ex) {
        if (update.getMessage() == null) return List.of();
        return List.of(SendMessage.builder()
                .chatId(update.getMessage().getChatId())
                .text("⚠️ Error: " + ex.getMessage())
                .build());
    }
}
```

Resolution rules:

1. Controller-local handlers are consulted before advice handlers; exceptions thrown by a `BotFilter`
   (no controller involved) only reach advice handlers.
2. Within each group, the most specific exception type wins.
3. If no handler matches the exception, its cause chain is searched — so
   `@BotExceptionHandler(TelegramApiException.class)` catches the `TelegramApiException` that the
   sender wraps in a `RuntimeException`.
4. An exception is routed **once**; when no handler matches it is logged and rethrown to the transport.

`@BotExceptionHandler` methods support the same parameters, return types, `@BotChatState`,
`@BotReplyMarkup` and `@BotClearMarkup` as regular handlers. Telegram `4xx` errors (except `429`)
from sending replies are logged and suppressed; `429`, `5xx` and network errors are rethrown.

## Custom Filters

`BotFilter` intercepts every update **before** it reaches handlers. Filters run in ascending `getOrder()` order.

### Built-in filter execution order

The following built-in filters are registered automatically (lower order = runs first):

| Order constant | Value | Filter | Module | Description |
|---|---|---|---|---|
| `BotFilterOrder.MDC_CONTEXT` | `Integer.MIN_VALUE` | `BotMdcFilter` | `core` | Sets MDC keys `bot.update.id` and `bot.transport`; cleared in `finally` after the chain. |
| `BotFilterOrder.CONTEXT_SETTER` | `Integer.MIN_VALUE + 1` | `BotContextSetterFilter` | `core` | Resolves `Chat` and `User` from the update; enriches MDC with `bot.chat.id` / `bot.user.id`. |
| `BotFilterOrder.OBSERVATION` | `Integer.MIN_VALUE + 2` | `BotObservabilityFilter` | `core-observability` | Wraps the remaining pipeline in a Micrometer `Observation` (timer metric + trace span). |
| `BotFilterOrder.API_SENDER` | `Integer.MIN_VALUE + 3` | `BotApiMethodsSenderFilter` | `core` | Calls downstream, then sends all accumulated `BotApiMethod` responses via `TelegramClient`. |
| — | `Integer.MIN_VALUE + 100` | `BotLocaleSetterFilter` | `core-i18n` | Sets `LocaleContextHolder` to the user's locale (only with `easygram.i18n.enabled: true`). |
| `BotFilterOrder.PUBLISHING` | `Integer.MIN_VALUE + 1000` | `BotUpdatePublishingFilter` | `messaging-api` | Forwards the raw update to a broker (Kafka / RabbitMQ). Only active when a broker is configured. |

**Safe order ranges for custom filters:**

| Where to run | Recommended range |
|---|---|
| Early, after User/Chat are resolved and inside the sender (e.g. auth, rate-limiting) | `Integer.MIN_VALUE + 10` to `Integer.MIN_VALUE + 99` |
| After the locale is set, before broker publishing (e.g. metrics, A/B) | `Integer.MIN_VALUE + 101` to `Integer.MIN_VALUE + 999` |
| After all built-in filters | `0` and above (the default `getOrder()` is `Integer.MAX_VALUE`) |

```java
@Component
public class AuthFilter implements BotFilter {

    @Override
    public int getOrder() { return 1; }

    @Override
    public boolean shouldFilter(BotRequest request, BotResponse response) {
        return request.getUpdate().hasMessage();
    }

    @Override
    public void doFilter(BotRequest request, BotResponse response, BotFilterChain chain) {
        Long userId = request.getUpdate().getMessage().getFrom().getId();
        if (!isAllowed(userId)) {
            response.addBotApiMethod(SendMessage.builder()
                    .chatId(userId).text("⛔ Access denied.").build());
            return; // short-circuit — handler never invoked
        }
        chain.doFilter(request, response);
    }

    private boolean isAllowed(Long userId) { return true; }
}
```

Declare as `@Component` or `@Bean` — the framework picks it up automatically.

## Overriding Default Beans

Every framework bean is guarded by `@ConditionalOnMissingBean`. Declare a bean of the same type
to replace any default without forking the library.

### Provider model

Infrastructure concerns are each exposed as a fine-grained `@FunctionalInterface` provider.
Override only what you need — everything else uses its default.

#### Common providers (all transports)

| Provider | Default | Typical override |
|---|---|---|
| `EasygramOkHttpClientProvider` | `new OkHttpClient()` | Custom timeouts, proxy, interceptors |
| `EasygramExecutorServiceProvider` | `ThreadPoolExecutor` with `max(2, availableProcessors())` threads, a 500-update queue and `CallerRunsPolicy` (used by long polling) | Custom pool size, virtual threads |
| `EasygramTelegramUrlProvider` | `TelegramUrl.DEFAULT_URL`, or built from `easygram.telegram-url.*` when `host` is set | Local Telegram mock in tests |
| `EasygramObjectMapperProvider` | shared Spring `ObjectMapper` | JavaTime module, custom serialisers |
| `EasygramTelegramClientProvider` | `OkHttpTelegramClient` | Custom `TelegramClient` wrapper |

Create executors, HTTP clients and object mappers once and return the **same** instance from every
`provide()` call — the framework shuts the executors down when the context closes.

#### Long-polling-specific providers

| Provider | Default | Typical override |
|---|---|---|
| `EasygramScheduledExecutorServiceProvider` | `newSingleThreadScheduledExecutor()` | Named threads, custom pool size |
| `EasygramBackOffProvider` | `new ExponentialBackOff()` | Fixed interval, max elapsed time |
| `EasygramGetUpdatesGeneratorProvider` | `easygram.update.long-polling.limit` (100) and `timeout-seconds` (50) | Lower limit, allowed updates filter |

### Core configuration properties

| Property | Default | Description |
|---|---|---|
| `easygram.token` | — | **Required.** Bot token from @BotFather (startup fails when blank) |
| `easygram.update.transport` | `LONG_POLLING` | `LONG_POLLING`, `WEBHOOK`, `KAFKA_CONSUMER`, `RABBIT_CONSUMER` or `NONE` |
| `easygram.telegram-url.host` | — | Self-hosted / local Bot API server host; when unset the official URL is used |
| `easygram.telegram-url.schema` | — | URL schema, e.g. `http` or `https` |
| `easygram.telegram-url.port` | — | Bot API server port |
| `easygram.telegram-url.test-server` | `false` | Target Telegram's test environment |

### Example: tune HTTP timeouts

```java
@Bean
public EasygramOkHttpClientProvider botOkHttpClientProvider() {
    OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build();
    return () -> client;
}
```

### Example: custom `GetUpdates` parameters

```java
@Bean
public EasygramGetUpdatesGeneratorProvider botGetUpdatesGeneratorProvider() {
    return () -> offset -> GetUpdates.builder()
            .offset(offset + 1)
            .limit(10)
            .timeout(100)
            .allowedUpdates(List.of("message", "callback_query"))
            .build();
}
```

### Custom Jackson ObjectMapper

```java
@Bean
public EasygramObjectMapperProvider botObjectMapperProvider() {
    ObjectMapper om = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    return () -> om;
}
```

### Custom startup hook

```java
@Component
public class MyStartTrigger implements BotStartTrigger {

    @Override
    public void execute(User bot, TelegramClient telegramClient) {
        log.info("Bot @{} started", bot.getUserName());
    }
}
```

## Transport × Messaging Matrix

The table below describes all valid transport + messaging combinations so you can
pick the right setup without trial and error.

| `easygram.update.transport` | `messaging.producer.type` | `messaging.forward-only` | Behaviour |
|-----------------------------|---------------------------|--------------------------|-----------|
| `LONG_POLLING` *(default)*  | *(none)*                  | —                        | Classic standalone bot. Updates polled and dispatched to `@BotController` handlers only. |
| `LONG_POLLING`              | `KAFKA` or `RABBIT`       | `false` *(default)*      | Polls updates, dispatches to local handlers **and** publishes to broker. Useful for analytics, auditing. |
| `LONG_POLLING`              | `KAFKA` or `RABBIT`       | `true`                   | Polls updates and **only** publishes to broker. All `@BotController` handlers are skipped. Use for relay/proxy bots. |
| `WEBHOOK`                   | *(none)*                  | —                        | Classic standalone bot. Telegram pushes updates via HTTP POST. |
| `WEBHOOK`                   | `KAFKA` or `RABBIT`       | `false`                  | Receives via webhook, dispatches locally **and** publishes to broker. |
| `WEBHOOK`                   | `KAFKA` or `RABBIT`       | `true`                   | Receives via webhook, **only** publishes to broker. Local handlers skipped. |
| `KAFKA_CONSUMER`            | *(none)*                  | —                        | Consumes updates from Kafka, dispatches to `@BotController` handlers. No Telegram polling. |
| `RABBIT_CONSUMER`           | *(none)*                  | —                        | Consumes updates from RabbitMQ, dispatches to `@BotController` handlers. No Telegram polling. |
| `NONE`                      | *(none)*                  | —                        | No transport active. Provide your own update ingestion — e.g. a custom `Bot` subclass bean that calls `handleUpdate(update)` — or a test harness. |

> **Startup checks**: The framework emits `WARN` logs for the most common misconfigurations:
> - `easygram.messaging.producer.type` set but no `BotUpdatePublisher` created (broker library missing) → updates are not forwarded
> - `forward-only=true` with no producer configured → updates are handled locally and not forwarded
> - `forward-only=true` with `LONG_POLLING`/`WEBHOOK` → local handlers will be skipped
> - `transport=NONE` with no `Bot` or `BotUpdatePublisher` beans → no updates will ever arrive
>
> `KAFKA_CONSUMER` / `RABBIT_CONSUMER` without a consumer `Bot` bean (e.g. `spring-kafka` or
> `spring-boot-starter-amqp` missing) **fails startup** with an `IllegalStateException`.

## See Also

- [core-api/README.md](../core-api/README.md) — full annotation & interface reference
- [longpolling/README.md](../longpolling/README.md) — long-polling transport
- [webhook/README.md](../webhook/README.md) — webhook transport
- [core-chatstate/README.md](../core-chatstate/README.md) — chat state management (`@BotChatState`)
- [core-i18n/README.md](../core-i18n/README.md) — internationalisation
