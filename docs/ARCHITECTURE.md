# Easygram — Architecture

## Overview

Easygram is a Spring Boot framework for building Telegram bots. It provides an
annotation-driven programming model (`@BotController`, `@BotCommand`, `@BotText`, …)
over a fully pluggable SPI so every internal component can be replaced with a custom
`@Bean`.

---

## Module Structure

```
core-api            ← SPI contracts, annotations, reply types (no broker deps)
core                ← Engine (dispatcher, filter chain, argument resolvers, autoconfiguration)
core-chatstate      ← Default in-memory BotChatStateService (+ Micrometer counters)
core-i18n           ← i18n support (BotMessageSource, LocalizedReply, Locale injection)
core-observability  ← Micrometer observation (metrics + tracing), Actuator health and info
longpolling         ← Long-polling transport
webhook             ← Webhook transport (Spring MVC)
messaging-api       ← Broker integration (Kafka + RabbitMQ publishers and consumers)
spring-boot-starter ← Aggregator (longpolling, webhook, messaging-api, core-i18n; core-observability optional)
```

### Dependency direction

```
core-api
  ├── core-chatstate
  │     └── core  (also depends on core-api)
  │           ├── core-observability
  │           ├── longpolling ─────┐
  │           ├── webhook ─────────┤
  │           └── messaging-api ───┤
  └── core-i18n ───────────────────┴── spring-boot-starter (core-observability: optional)
```

`core-api` depends on no other Easygram module and on no broker library — it is the stable SPI
boundary. Like every module it inherits `spring-boot-starter`, `telegrambots-client` and Lombok
from the parent POM (`@BotController` is a Spring `@Component`).

---

## Request Processing Pipeline

Every incoming Telegram `Update` is processed through the following pipeline:

```
Transport (longpolling / webhook / Kafka consumer / Rabbit consumer)
  │
  ▼
BotFilterChain (DefaultBotFilterChain — ordered list of BotFilter beans)
  │
  ├── BotMdcFilter              order = MIN_VALUE      ← sets MDC: bot.update.id, bot.transport
  ├── BotContextSetterFilter    order = MIN_VALUE+1    ← extracts Chat, User; adds bot.chat.id / bot.user.id to MDC
  ├── BotObservabilityFilter    order = MIN_VALUE+2    ← Micrometer observation (core-observability)
  ├── BotApiMethodsSenderFilter order = MIN_VALUE+3    ← runs the rest of the chain, then sends queued Telegram API calls
  ├── BotLocaleSetterFilter     order = MIN_VALUE+100  ← resolves the user's Locale (core-i18n, when enabled)
  ├── BotUpdatePublishingFilter order = MIN_VALUE+1000 ← publishes to a broker (messaging-api, producers only)
  └── (custom BotFilter beans)  getOrder(), default MAX_VALUE
  │
  ▼
BotDispatcher
  │  Three-tier handler lookup (in priority order):
  │  1. State handlers   — matched by chat state AND update type/content
  │  2. Specific handlers — matched by update type/content (no state requirement)
  │  3. Default handlers  — catch-all fallback
  │
  ▼
BotMethodHandler.handle()
  │
  ▼
BotHandlerInvocationChain (BotHandlerInvocationFilter beans sorted by getOrder())
  │
  ├── MethodInvocationFilter      order = 0    ← resolves args, validates (Bean Validation), invokes method
  ├── MarkupApplicationFilter     order = 100  ← attaches keyboard to return value
  ├── ReturnTypeDispatchFilter    order = 200  ← routes return value to BotReturnTypeHandler
  └── ChatStateUpdateFilter       order = 300  ← applies @BotForwardChatState / @BotClearChatState
```

Custom invocation filters run by their `getOrder()` too (default `Integer.MAX_VALUE`, after the
built-ins); constants are in `BotHandlerInvocationFilterOrder`. A negative order runs before the
handler method is invoked.

### Exceptions

When any link of the filter chain throws, `DefaultBotFilterChain` stores the exception on the
`BotRequest` and looks for an `@BotExceptionHandler` — first for the exception itself, then for
each cause in its chain. Handlers declared in a `@BotController` apply only to exceptions raised
while that controller handled the update, and take priority over `@BotControllerAdvice` handlers,
which apply to every controller in the advice's scope. The exception is routed once:
when no handler matches, it is logged and rethrown to the transport, and outer chain links pass
it on without routing it again.

### Filter vs Invocation Filter

| Concept | Interface | Scope |
|---------|-----------|-------|
| `BotFilter` | Pre/post for every update | Runs once per Update |
| `BotHandlerInvocationFilter` | Around the controller method call | Runs once per matched handler |

---

## Three-Tier Handler Registry

`BotHandlerRegistry` maintains three independent lists:

| Tier | Key | Matches when |
|------|-----|-------------|
| **State handlers** | `(state, handlerKey)` | Chat is in a specific state AND update matches |
| **Specific handlers** | `handlerKey` | Update matches, no state requirement |
| **Default handlers** | — (ordered list) | Fallback when tiers 1 and 2 yield no match |

`BotDispatcher` checks tiers in order: state → specific → default. A `WARN` log is
emitted and `IllegalStateException` thrown if no handler matches any tier.

Within a tier, handlers are sorted by priority (`@BotOrder`). `@BotCommand`, `@BotText` and
`@BotCallbackQuery` with an empty `value()` are catch-alls: they match every update of their kind
and, at equal `@BotOrder`, sort after mappings with values, so a specific mapping always wins. A
`WARN` about ambiguous dispatch is logged only when the two best matches tie.

Handlers, markups and exception handlers are registered when all singletons have been created
— before any transport starts delivering updates.

---

## Argument Resolution

`BotArgumentResolverFactory` iterates over handler method parameters and finds the
first `BotArgumentResolver` that `supportsParameter()` returns `true` for.

Built-in resolvers cover all common types:
- Telegram types: `Update`, `Message`, `User`, `Chat`, `CallbackQuery`, `Contact`, `Location`, …
- Framework types: `BotRequest`, `BotResponse`, `TelegramClient`, `BotMarkupContext`, `Throwable` (in exception handlers)
- Annotation-bound: `@BotCommandValue`, `@BotCommandQueryParam`, `@BotTextValue`, `@BotCallbackQueryData`, `@BotInlineQueryValue`, …
- Locale injection: `java.util.Locale` (via `core-i18n`)

If **no resolver** is found for a parameter, an `Optional<…>` parameter receives
`Optional.empty()`; any other parameter fails the invocation with an `IllegalStateException`
("No BotArgumentResolver found for required parameter …").

---

## Return Type Handling

`BotReturnTypeHandlerFactory` selects the appropriate `BotReturnTypeHandler`:

| Return type | Handler |
|-------------|---------|
| `String` | `BotStringReturnHandler` — sends a plain text message (a `String` with `@BotReplyMarkup`, `@BotClearMarkup` or a state-bound keyboard is turned into a `PlainReply` first) |
| `PlainReply` | `BotPlainReplyReturnTypeHandler` — delegates to `BotReplyActionChain` |
| `LocalizedReply` | `BotLocalizedReplyReturnTypeHandler` (`core-i18n`) — i18n-aware, delegates to `BotReplyActionChain` |
| `BotApiMethod<?>` | `BotBotApiMethodReturnHandler` — queues the method as-is |
| `Collection<BotApiMethod<?>>` | `BotBotApiMethodsReturnHandler` — queues every method |
| Mixed collection | `BotMixedCollectionReturnTypeHandler` — dispatches each element to the handler that supports it (e.g. `List<LocalizedReply>`) |
| `void` / `null` | `BotVoidReturnHandler` — no-op |
| Custom | Register a `BotReturnTypeHandler` `@Bean` |

### BotReplyActionChain

`PlainReply` and `LocalizedReply` both delegate the actual Telegram API call selection to
`BotReplyActionChain` — a sorted list of `BotReplyAction` beans. Each action independently
decides whether to fire via `supports(options, request)`, so multiple actions can run for a
single reply (for example, `sendMessage` at order 10 _and_ `answerCallbackQuery` at order 20).

```
BotReplyActionChain
  ├── SendMessageReplyAction          (order=10)  → fires for normal sendMessage
  ├── EditMessageReplyAction          (order=10)  → fires for editMessageText (callback query)
  └── AnswerCallbackQueryReplyAction  (order=20)  → fires when answerCallbackQuery=true
```

Add new Bot API calls (forward, pin, react, etc.) by implementing `BotReplyAction` and
registering it as a Spring bean — no existing code changes required.

---

## Autoconfiguration

Each module registers its `@AutoConfiguration` class in:
```
src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

Spring Boot 3.x discovers these automatically. Every framework bean is annotated
`@ConditionalOnMissingBean` so users can replace any default.

---

## Chat State Machine

`BotChatStateService` stores a per-chat `String` state. The default implementation
(`InMemoryBotChatStateService`) uses a `ConcurrentHashMap`.

State transitions are declared on handler methods:

```java
@BotText("register")
@BotChatState("IDLE")                  // fires only when chat is in IDLE state
@BotForwardChatState("WAITING_NAME")   // transitions to WAITING_NAME on success
public String onRegister() { … }
```

Replace the default with a Redis- or database-backed implementation by declaring your
own `BotChatStateService` `@Bean`.

---

## MDC Tracing Keys

`BotMdcFilter` (first in the filter chain) sets these MDC keys for every Update:

| Key | Value | Set when |
|-----|-------|----------|
| `bot.update.id` | `update.getUpdateId()` | Always (before chain) |
| `bot.transport` | Transport type name | Always (before chain) |
| `bot.user.id` | `user.getId()` | After context setter resolves user |
| `bot.chat.id` | `chat.getId()` | After context setter resolves chat |

All keys are cleared in `finally` at the end of filter chain execution.

Include these fields in your Logback pattern for correlated per-update logs:
```xml
<pattern>%d{HH:mm:ss} [%X{bot.update.id}] [%X{bot.chat.id}] %-5level %logger{36} - %msg%n</pattern>
```
