# core-api

> Pure contracts module — all annotations, interfaces, and model classes for the
> Easygram framework. No Spring autoconfiguration, no business logic.
> Every other module depends on `core-api`.

---

## Table of Contents

- [Maven Dependency](#maven-dependency)
- [Controller Annotations](#controller-annotations)
- [Handler Annotations](#handler-annotations)
- [Parameter Injection Annotations](#parameter-injection-annotations)
- [Chat State](#chat-state)
- [Filter Pipeline](#filter-pipeline)
- [Request & Response Models](#request--response-models)
- [Replies & Markup](#replies--markup)
- [Exception Handling](#exception-handling)
- [Infrastructure Providers](#infrastructure-providers)
- [Extension Points](#extension-points)
- [Package Map](#package-map)

---

## Maven Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>core-api</artifactId>
    <version>0.1.0</version>
</dependency>
```

> **Note:** `core-api` is pulled in transitively by every other module. You only need
> this explicit dependency when writing a custom extension (e.g. a custom transport or
> argument resolver) without depending on the full engine.

---

## Controller Annotations

### `@BotController`

Marks a class as a Telegram bot controller. Doubles as a Spring `@Component`, so it is
picked up automatically by component scanning.

```java
@BotController
public class MyHandler {
    // handler methods
}
```

### `@BotControllerAdvice`

Marks a class as a **global** exception handler advice, applied across all `@BotController`
beans — analogous to Spring Web's `@ControllerAdvice`.

Optionally restricts which controllers it applies to via `basePackages`, `assignableTypes`,
or `annotations`:

```java
@BotControllerAdvice                          // global
public class GlobalExceptionAdvice { ... }

@BotControllerAdvice(basePackages = "com.example.payment")  // scoped
public class PaymentExceptionAdvice { ... }
```

### `@BotOrder`

Decides which handler wins when several handlers in the same dispatch tier match an update —
only **one** handler is invoked per update. **Lower value = higher priority.** Default: `Integer.MAX_VALUE`.

```java
@BotTextPattern("^\\d+$")
@BotOrder(1)          // "42" matches both patterns — this handler wins
public String onNumber(@BotTextValue String text) { ... }

@BotTextPattern("\\d")
@BotOrder(100)
public String onTextWithDigits(@BotTextValue String text) { ... }
```

> Two methods with the **same** mapping (same annotation, value and effective chat state), such as
> two `@BotCommand("/start")` handlers, fail application startup with a `BeanCreationException` —
> `@BotOrder` does not disambiguate them.

### `@BotConfiguration` and `@BotMarkup`

`@BotConfiguration` marks a component (also a Spring `@Component`) whose `@BotMarkup("id")` methods
are registered as reusable keyboards in the `BotMarkupRegistry`. Handlers attach them with
`@BotReplyMarkup("id")` or `PlainReply.withMarkup("id")`. A `@BotMarkup` method that also carries
`@BotChatState("STATE")` becomes the default keyboard for that state.

---

## Handler Annotations

All of these annotations are placed on **methods** inside a `@BotController`.

| Annotation | Matches | Example |
|---|---|---|
| `@BotCommand` | Bot command messages | `@BotCommand("/start")` |
| `@BotDefaultCommand` | Any command not matched by `@BotCommand` | `@BotDefaultCommand` |
| `@BotText` | Exact plain-text message | `@BotText("hello")` |
| `@BotTextPattern` | Text matching a regular expression (`find()` semantics) | `@BotTextPattern("^\\d+$")` |
| `@BotTextDefault` | Any non-command text not matched by a more specific handler | `@BotTextDefault` |
| `@BotCallbackQuery` | Callback query by `data` value | `@BotCallbackQuery("btn_ok")` |
| `@BotDynamicCallbackQuery` | Callback query whose stored `BotDynamicCallbackData` has the given type | `@BotDynamicCallbackQuery("product")` |
| `@BotDefaultCallbackQuery` | Any callback query not matched by a more specific handler | `@BotDefaultCallbackQuery` |
| `@BotContact` | Contact-sharing message | `@BotContact` |
| `@BotLocation` | Location-sharing message | `@BotLocation` |
| `@BotReplyButton` | Reply keyboard button by exact text (by message key when `core-i18n` is enabled) | `@BotReplyButton("menu.btn.settings")` |
| `@BotInlineQuery` | Inline query (by exact query text, or any with no value) | `@BotInlineQuery` |
| `@BotDefaultHandler` | Global fallback — any update not matched | `@BotDefaultHandler` |

Every other update type has a value-less annotation: `@BotEditedMessage`, `@BotChannelPost`,
`@BotEditedChannelPost`, `@BotChosenInlineResult`, `@BotShippingQuery`, `@BotPreCheckoutQuery`,
`@BotPoll`, `@BotPollAnswer`, `@BotMyChatMember`, `@BotChatMemberUpdate`, `@BotChatJoinRequest`,
`@BotBusinessConnection`, `@BotBusinessMessage`, `@BotEditedBusinessMessage`,
`@BotDeletedBusinessMessages` and `@BotPaidMediaPurchased`.

Matching rules worth knowing:

- An **empty value** — `@BotCommand()`, `@BotText()`, `@BotCallbackQuery()` — is a catch-all for
  every update of that kind; at equal `@BotOrder` it loses to handlers with a specific value.
- `@BotCommand` ignores commands addressed to another bot (`/start@OtherBot` in a group); a
  `@username` suffix is accepted only when it names this bot. The command ends at the first whitespace.

### Handler dispatch flow

```mermaid
flowchart TD
    U[Incoming Update] --> FC[BotFilter chain]
    FC --> D[BotDispatcher]
    D --> ST{1 · state handlers\nnon-empty @BotChatState\nand state matches?}
    ST -->|match| INVOKE[Invoke the first matching handler\nordered by @BotOrder]
    ST -->|no match| SP{2 · specific handlers\n@BotCommand, @BotText, …}
    SP -->|match| INVOKE
    SP -->|no match| DF{3 · default handlers\n@BotTextDefault, @BotDefaultCommand,\n@BotDefaultCallbackQuery, @BotDefaultHandler}
    DF -->|match| INVOKE
    DF -->|no match| ERR[IllegalStateException\nrouted to @BotExceptionHandler]
```

---

## Parameter Injection Annotations

Place these annotations on **method parameters** to have the framework inject the value automatically.

| Annotation | Injects | Parameter type |
|---|---|---|
| `@BotCommandValue` | The full command string (e.g. `"/start"`) | `String` |
| `@BotCommandQueryParam` | The argument after the command (e.g. `"42"` from `/start 42`) | Any type convertible by `ObjectMapper`; a missing value is `null`, or `0` / `false` for primitives |
| `@BotTextValue` | The full message text (also for edited, channel and business messages) | `String` |
| `@BotCallbackQueryData` | The `data` field of the callback query | `String` |
| `@BotInlineQueryValue` | The inline query text | `String` |
| `@BotChosenInlineResultId` | The `result_id` of a chosen inline result | `String` |
| `@BotShippingPayload` | The invoice payload of a shipping query | `String` |
| `@BotPreCheckoutPayload` | The invoice payload of a pre-checkout query | `String` |

In addition, these parameter types are injected **by type** without an annotation:

| Type | Description |
|---|---|
| `Update` | Raw Telegram `Update` |
| `Message` | The update's message — also resolved from edited, channel-post and business-message updates |
| `User` | Resolved sender (`update.getMessage().getFrom()` etc.) |
| `Chat` | Resolved chat |
| `Contact` | Shared contact (`update.getMessage().getContact()`) |
| `Location` | Shared location (`update.getMessage().getLocation()`) |
| `CallbackQuery` | Full callback query object |
| `InlineQuery`, `ChosenInlineQuery`, `ShippingQuery`, `PreCheckoutQuery`, `Poll`, `PollAnswer`, `ChatMemberUpdated`, `ChatJoinRequest`, `BusinessConnection`, `BusinessMessagesDeleted` | The matching part of the update |
| `BotDynamicCallbackData` | Payload of the button that triggered a `@BotDynamicCallbackQuery` handler |
| `BotMarkupContext` | Parameters passed to a `@BotMarkup` factory method |
| `TelegramClient` | Telegram API client for direct calls |
| `BotRequest` | Full request context |
| `BotResponse` | Mutable response accumulator |
| `BotMetadata` | Current bot context (token, ID, username). Not registered by default in 0.1.0: declare a `BotMetadataArgumentResolver` bean, or use `BotRequest.getBotMetadata()` |
| `Locale` | *(`core-i18n`, with `easygram.i18n.enabled: true`)* Resolved user locale |
| `Throwable` (subtype) | *(Exception handlers only)* Thrown exception |

Wrap any of these in `Optional<T>` to receive `Optional.empty()` when the value is absent.
A required parameter whose type no resolver supports makes the handler fail when it is invoked —
`BotChatStateService` and other Spring beans are **not** resolved as method parameters; inject
them through the controller's constructor.

```java
@BotCommand("/start")
public void onStart(
        User user,
        Chat chat,
        TelegramClient client,
        BotRequest request,
        @BotCommandQueryParam String param) {
    // all parameters resolved automatically
}
```

---

## Chat State

### `@BotChatState`

Restricts a handler method (or all methods in a class) to run only when the chat is in one of
the specified states. See [`core-chatstate/README.md`](../core-chatstate/README.md) for the
full guide.

```java
@BotTextDefault
@BotChatState("AWAITING_NAME")       // only runs when state == "AWAITING_NAME"
public String collectName(@BotTextValue String name) { ... }
```

An empty `@BotChatState` (or `@BotChatState(BotChatState.ANY)`) places no state restriction — use it
on a method to opt out of a class-level restriction.

### `@BotForwardChatState` / `@BotClearChatState`

Applied to a handler method, they move the chat to a new state (`@BotForwardChatState("NEXT")`) or
clear it (`@BotClearChatState`) after the handler returns without an exception.
`@BotForwardChatState(BotForwardChatState.ANY)` also clears the state.

### `BotChatStateService`

Interface for reading and writing per-chat state:

```java
public interface BotChatStateService {
    String getState(Long chatId);
    void setState(Long chatId, String state);          // null is rejected — use clearState
    default void setState(Long chatId, Enum<?> state); // enum overload
    void clearState(Long chatId);
    default <T extends Enum<T>> T getStateAs(Long chatId, Class<T> type);
}
```

---

## Filter Pipeline

### `BotFilter`

Intercepts every update **before** it reaches the dispatcher. Filters are sorted by
`getOrder()` in ascending order (lower = earlier; the default is `Integer.MAX_VALUE`).
Short-circuit by not calling `filterChain.doFilter(...)`.

```java
@Component
public class RateLimitFilter implements BotFilter {

    @Override
    public int getOrder() { return 10; }   // after the built-in filters, so User and Chat are resolved

    @Override
    public boolean shouldFilter(BotRequest req, BotResponse res) {
        return req.getUpdate().hasMessage();
    }

    @Override
    public void doFilter(BotRequest req, BotResponse res, BotFilterChain chain) {
        if (isRateLimited(req.getUser().getId())) {
            res.addBotApiMethod(SendMessage.builder()
                    .chatId(req.getChat().getId())
                    .text("⏳ Too many requests. Please wait.")
                    .build());
            return;   // chain NOT called → handler skipped
        }
        chain.doFilter(req, res);
    }
}
```

### `BotFilterChain`

```java
@FunctionalInterface
public interface BotFilterChain {
    void doFilter(BotRequest request, BotResponse response);
}
```

### Built-in filters

The order constants live in `BotFilterOrder`.

| Filter | Order | Module | Purpose |
|---|---|---|---|
| `BotMdcFilter` | `MDC_CONTEXT` = `Integer.MIN_VALUE` | `core` | Sets MDC keys (`bot.update.id`, `bot.transport`, `bot.user.id`, `bot.chat.id`) for log correlation |
| `BotContextSetterFilter` | `CONTEXT_SETTER` = `MIN_VALUE + 1` | `core` | Resolves `User` and `Chat` from the update and stores them on `BotRequest` |
| `BotObservabilityFilter` | `OBSERVATION` = `MIN_VALUE + 2` | `core-observability` | Wraps the rest of the pipeline in a Micrometer `Observation` |
| `BotApiMethodsSenderFilter` | `API_SENDER` = `MIN_VALUE + 3` | `core` | Runs the rest of the chain, then sends every `BotApiMethod` queued on `BotResponse` |
| `BotLocaleSetterFilter` | `MIN_VALUE + 100` | `core-i18n` | Sets `LocaleContextHolder` to the user's locale |
| `BotUpdatePublishingFilter` | `PUBLISHING` = `MIN_VALUE + 1000` | `messaging-api` | Forwards the update to the configured `BotUpdatePublisher` (broker) |

Any custom filter ordered after `API_SENDER` runs inside the sender, so `BotApiMethod`s it adds to
the response are still delivered.

---

## Request & Response Models

### `BotRequest`

Passed through the entire filter and handler chain. Contains:

| Field | Type | Description |
|---|---|---|
| `update` | `Update` | The raw Telegram update |
| `telegramClient` | `TelegramClient` | API client for direct calls |
| `user` | `User` | Resolved sender (populated by `BotContextSetterFilter`) |
| `chat` | `Chat` | Resolved chat (populated by `BotContextSetterFilter`) |
| `throwable` | `Throwable` | Exception raised during processing (set before exception handlers run) |
| `botMetadata` | `BotMetadata` | Token, ID and username of the bot that received the update |
| `attributes` | `Map<String, Object>` | Per-request attributes shared between filters and handlers (`setAttribute` / `getAttribute`; keys in `BotRequestAttributes`) |

### `BotResponse`

A mutable accumulator for `BotApiMethod<?>` instances (`addBotApiMethod`, `addBotApiMethods`), plus
its own attribute map. The `BotApiMethodsSenderFilter` executes all queued methods after the rest of
the chain has returned.

```java
@BotTextDefault
public void onText(BotResponse response, BotRequest request) {
    response.addBotApiMethod(SendMessage.builder()
            .chatId(request.getChat().getId())
            .text("Message 1")
            .build());
    response.addBotApiMethod(SendMessage.builder()
            .chatId(request.getChat().getId())
            .text("Message 2")
            .build());
    // both messages sent at chain end
}
```

---

## Replies & Markup

`PlainReply` (package `uz.osoncode.easygram.core.reply`) is a return type for plain-text replies with
Java `MessageFormat` arguments, keyboards and delivery options; `LocalizedReply` in `core-i18n` is
its message-key counterpart.

```java
return PlainReply.of("Hello, {0}!", user.getFirstName()).withMarkup("main_menu");
return PlainReply.of("Updated").withEditMessage();          // edit the callback's message
return PlainReply.of("Saved").asAnswerCallbackQuery();      // answer the callback query
```

| Annotation (on handler methods) | Effect |
|---|---|
| `@BotReplyMarkup("id")` | Attaches the `@BotMarkup` keyboard with that ID when the reply sets none |
| `@BotClearMarkup` | Removes the reply keyboard (`ReplyKeyboardRemove`) |
| `@BotParseMode("HTML")` | Sets the parse mode of `String` / `PlainReply` / `LocalizedReply` replies |

---

## Exception Handling

### `@BotExceptionHandler`

Declare inside `@BotController` (local) or `@BotControllerAdvice` (global) to handle a
specific exception type:

- A **local** handler only handles exceptions raised while its own controller handled the update,
  and is consulted before any advice handler. Exceptions thrown by filters reach advice handlers only.
- Within each group the most specific exception type wins.
- When no handler matches the exception itself, its **cause chain** is searched (as in Spring MVC).
- An unhandled exception is routed to the handlers **once**; if none matches, it is logged and rethrown.

```java
@BotController
public class PaymentController {

    @BotCommand("/pay")
    public String pay() {
        throw new PaymentException("Insufficient funds");
    }

    @BotExceptionHandler(PaymentException.class)
    public String onPaymentError(Throwable ex, BotRequest request) {
        return "💳 Payment failed: " + ex.getMessage();
    }
}

@BotControllerAdvice
public class GlobalErrorHandler {

    @BotExceptionHandler(Throwable.class)
    public String onAnyError(Throwable ex, Update update) {
        return "⚠️ An unexpected error occurred.";
    }
}
```

### `BotHandlerException`

Unchecked exception thrown by the framework when a handler's arguments cannot be resolved or an
exception-handler method cannot be invoked; the original failure is its cause. (An update that no
handler matches raises an `IllegalStateException` from the dispatcher instead.)

---

## Infrastructure Providers

The framework exposes all infrastructure concerns as fine-grained `@FunctionalInterface` provider
beans, each guarded by `@ConditionalOnMissingBean`. Override exactly the one you need; everything
else keeps its default.

### Common providers (package `uz.osoncode.easygram.core.provider`)

| Interface | Method | Description |
|---|---|---|
| `EasygramObjectMapperProvider` | `ObjectMapper provide()` | Jackson mapper for (de)serialisation |
| `EasygramTelegramUrlProvider` | `TelegramUrl provide()` | Telegram API base URL (default built from `easygram.telegram-url.*`) |
| `EasygramOkHttpClientProvider` | `OkHttpClient provide()` | HTTP transport client |
| `EasygramExecutorServiceProvider` | `ExecutorService provide()` | Update-handling thread pool (long polling) |
| `EasygramTelegramClientProvider` | `TelegramClient provide(String botToken)` | Outbound API client; token-parameterised for future multi-bot support |

### Long-polling-specific providers (package `uz.osoncode.easygram.longpolling.provider`, module `longpolling`)

| Interface | Method | Description |
|---|---|---|
| `EasygramScheduledExecutorServiceProvider` | `ScheduledExecutorService provide()` | Polling scheduler |
| `EasygramBackOffProvider` | `BackOff provide()` | Retry back-off strategy |
| `EasygramGetUpdatesGeneratorProvider` | `Function<Integer, GetUpdates> provide()` | `GetUpdates` factory function |

### Usage pattern

```java
// Override one provider; everything else uses the default
@Bean
public EasygramOkHttpClientProvider botOkHttpClientProvider() {
    OkHttpClient client = new OkHttpClient.Builder()
            .readTimeout(60, TimeUnit.SECONDS)
            .build();
    return () -> client;          // return a singleton-equivalent value
}
```

See the transport-specific READMEs for full customisation examples.

---

## Extension Points

### `BotArgumentResolver`

Implement to inject custom types into handler method parameters:

```java
@Component
public class CurrentUserResolver implements BotArgumentResolver {

    @Override
    public boolean supportsParameter(Parameter parameter) {
        return parameter.getType().equals(AppUser.class);
    }

    @Override
    public Object resolveArgument(Parameter parameter, BotRequest req, BotResponse res) {
        return userService.findByTelegramId(req.getUser().getId());
    }
}
```

### `BotReturnTypeHandler`

Implement to handle a custom method return type:

```java
@Component
public class MyReturnHandler implements BotReturnTypeHandler {

    @Override
    public boolean supportsReturnType(Method method) {
        return MyResult.class.isAssignableFrom(method.getReturnType());
    }

    @Override
    public void handleReturnType(BotRequest req, BotResponse res, Object returnValue) {
        MyResult result = (MyResult) returnValue;
        res.addBotApiMethod(SendMessage.builder()
                .chatId(req.getChat().getId())
                .text(result.toText())
                .build());
    }

    @Override
    public boolean supportsElement(Object element) {   // optional: allows MyResult in mixed collections
        return element instanceof MyResult;
    }
}
```

### `BotHandlerInvocationFilter`

Wraps the invocation of a single handler method (unlike `BotFilter`, which wraps the whole update).
Filters run in `getOrder()` order around the built-in stages from `BotHandlerInvocationFilterOrder`:
`METHOD_INVOCATION` (0), `MARKUP_APPLICATION` (100), `RETURN_TYPE_DISPATCH` (200) and
`CHAT_STATE_UPDATE` (300). Use a negative order to run before the handler method; the default
`Integer.MAX_VALUE` runs after all built-in stages.

```java
@Component
public class AuditInvocationFilter implements BotHandlerInvocationFilter {

    @Override
    public int getOrder() { return -100; }   // before the handler method is invoked

    @Override
    public void invoke(BotHandlerInvocationContext ctx, BotHandlerInvocationChain chain)
            throws InvocationTargetException, IllegalAccessException {
        log.info("Invoking {}", ctx.getMethod().getName());
        chain.proceed(ctx);
    }
}
```

> **Changed in 0.1.0:** the constants were `Integer.MIN_VALUE + 0…3` and `getOrder()` was ignored;
> filters now run sorted by `getOrder()`.

### `BotHandlerConditionContributor`

Adds custom `BotHandlerCondition`s to every handler method at startup — e.g. a feature flag or a
role check read from your own annotation. A handler only matches when all of its conditions match.

### `BotStartTrigger`

Called once after the bot has successfully connected to Telegram (after `getMe`). Use it to register
commands, send a startup notification, etc.:

```java
@Component
public class BotStartupHook implements BotStartTrigger {

    @Override
    public void execute(User bot, TelegramClient telegramClient) {
        log.info("Bot @{} is live", bot.getUserName());
    }
}
```

### `BotConfigurer`

A record exposing the `ObjectMapper` (taken from `EasygramObjectMapperProvider`) and the active
`BotTransportType`. The `ObjectMapper` also converts `@BotCommandQueryParam` values. To customise
JSON handling, override the provider rather than `BotConfigurer`:

```java
@Bean
public EasygramObjectMapperProvider botObjectMapperProvider() {
    ObjectMapper om = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    return () -> om;
}
```

---

## Package Map

```
uz.osoncode.easygram.core
├── stereotype/                     @BotController, @BotControllerAdvice
├── annotation/                     @BotConfiguration, @BotMarkup, @BotOrder
├── bind/annotation/                @BotCommand, @BotText, @BotCallbackQuery,
│                                   @BotExceptionHandler, @BotCommandValue,
│                                   @BotTextValue, @BotReplyMarkup, etc.
├── argumentresolver/               SPI for custom parameter injection
├── bot/
│   ├── BotConfigurer               ObjectMapper + active transport type (record)
│   └── BotTransportType            Enum: LONG_POLLING, WEBHOOK, KAFKA_CONSUMER, RABBIT_CONSUMER, NONE
├── chatstate/
│   ├── BotChatState                Chat-state guard annotation
│   └── BotChatStateService         State read/write interface (+ enum overloads)
├── dynamiccallback/                BotDynamicCallbackData, BotDynamicCallbackQueryService
├── exception/
│   └── BotHandlerException         Framework-level unchecked exception
├── filter/
│   ├── BotFilter                   Filter SPI
│   ├── BotFilterChain              Chain delegation interface
│   └── BotFilterOrder              Order constants of the built-in filters
├── handler/
│   ├── BotHandler                  Handler metadata SPI
│   ├── BotHandlerCondition(Contributor)  Custom matching conditions
│   └── invocation/                 BotHandlerInvocationFilter SPI + order constants
├── markup/                         BotMarkupRegistry, BotMarkupContext, MarkupAware
├── model/
│   ├── BotRequest                  Update + context (User, Chat, TelegramClient, Throwable, BotMetadata)
│   └── BotResponse                 BotApiMethod accumulator
├── provider/                       Easygram*Provider infrastructure SPIs
├── reply/
│   └── PlainReply                  Plain-text reply with markup and delivery options
├── returntypehandler/
│   └── BotReturnTypeHandler        SPI for custom return types
└── trigger/
    └── BotStartTrigger             Post-startup hook
```

---

## See Also

- [core/README.md](../core/README.md) — processing engine implementation
- [core-chatstate/README.md](../core-chatstate/README.md) — chat state guide
- [core-i18n/README.md](../core-i18n/README.md) — internationalisation
