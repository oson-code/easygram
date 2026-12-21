---
id: architecture
title: System Architecture
description: Explore Easygram's layered architecture — filter chain, dispatcher, argument resolvers, return-type handlers, and pluggable transports. Understand how each module fits together.
keywords: [easygram architecture, spring boot bot framework internals, telegram bot filter chain, bot dispatcher java, bot module structure]
---

# Easygram Architecture

## System Overview

Easygram is built on a **modular, multi-module Maven architecture** where each module has a specific responsibility. This design ensures flexibility, testability, and easy customization.

```

  Your Bot (@BotController with handler methods)

                   Update (from any transport)

  Telegram Update → Filter Chain (ordered by priority)
   BotContextSetterFilter (resolve User + Chat)
   BotUpdatePublishingFilter (forward to broker, optional)
   BotApiMethodsSenderFilter (execute response API calls)

  BotDispatcher (route to matching handler)
   Tier 1: State Handlers (@BotChatState with values)
   Tier 2: Spec Handlers (no state restriction)
   Tier 3: Default Handlers (@BotDefaultHandler)

  Handler Method Invocation
   Argument Resolution (inject User, Chat, params, etc)
   Method Execution
   Return-Type Handling (convert to BotApiMethod calls)

  Response to Telegram API

```

## Module Structure

### core-api
**Pure contracts—no Spring configuration, no business logic.**

Contains:
- All custom annotations (`@BotCommand`, `@BotText`, etc.)
- Handler interfaces (`BotFilter`, `BotArgumentResolver`, `BotReturnTypeHandler`)
- Model classes (`BotRequest`, `BotResponse`, `BotMetadata`); `Update`, `User` and `Chat` come from the telegrambots library
- Reply types (`PlainReply`) and the `BotChatStateService` interface
- Configuration interfaces (`BotConfigurer`)

Every module depends on `core-api`.

### core
**The processing engine.**

Contains:
- `Bot` abstract base class
- `BotDispatcher` (routes updates to handlers)
- Filter chain implementation
- Built-in `BotArgumentResolver` implementations
- Built-in `BotReturnTypeHandler` implementations
- Handler scanning and registration (`BotHandlerLoader`, `BotHandlerRegistry`)
- Spring auto-configuration (`CoreAutoConfiguration`)

Depends on: `core-api`, `core-chatstate`

### core-chatstate
**Default chat state service (in-memory).** A dependency of `core`, so every transport module brings it.

Contains:
- `InMemoryBotChatStateService` (thread-safe, for development/single-instance), registered by `ChatStateAutoConfiguration` when no other `BotChatStateService` bean exists

Replaceable with custom `BotChatStateService` implementations (Redis, JDBC, etc.) by providing your own `@Bean`.

Depends on: `core-api`

### core-i18n
**Internationalization support.**

Contains:
- `BotMessageSource` (locale-aware message lookup)
- `BotKeyboardFactory` (localized keyboard creation)
- `LocalizedReply` return type
- Locale argument resolver

Disabled by default — set `easygram.i18n.enabled: true` to register these beans.

Depends on: `core-api`

### core-observability
**Observability hooks.**

Contains:
- `BotObservabilityFilter` — a Micrometer `Observation` per update (`easygram.update` timer and span) and the `easygram.handler.errors` counter
- `BotHealthIndicator` and `BotInfoContributor` for Spring Boot Actuator

Optional in `spring-boot-starter` — declare it explicitly to use it.

Depends on: `core`

### Transports
- **longpolling** — Polling updates from Telegram API (default)
- **webhook** — Receiving updates via HTTPS webhooks (Spring MVC)
- Kafka consumer transport — included in `messaging-api`
- RabbitMQ consumer transport — included in `messaging-api`

### Brokers / Messaging
- **messaging-api** — Unified broker module: `BotUpdatePublisher` SPI, Kafka publisher (`KafkaTemplate`), RabbitMQ publisher (`RabbitTemplate`), smart routing, and both consumer transports. All broker functionality consolidated since 0.0.5.

### spring-boot-starter
**One-stop dependency.**

Pulls in:
- `core`, `core-chatstate`, `core-i18n`
- All transports (`longpolling`, `webhook` — and with it `spring-boot-starter-web`)
- `messaging-api` (Kafka + RabbitMQ publishing and consuming; add `spring-kafka` or `spring-boot-starter-amqp` yourself)

`core-observability` is declared as an optional dependency, so it is **not** pulled in — add it
explicitly if you need metrics, tracing or the health indicator.

### samples
**Runnable Spring Boot applications** demonstrating each transport and pattern.

## Update Processing Pipeline

### 1. Transport-Specific Bot (e.g., LongPollingBot)
Receives updates from Telegram and calls `Bot.handleUpdate(Update)`.

Handlers, markups and exception handlers are registered once all singletons are created, before
any update source starts (long polling, the embedded web server, broker listener containers), so
the first updates — including a backlog queued while the bot was down — find a complete registry.

### 2. Filter Chain
Each update passes through an ordered chain of `BotFilter` implementations:

```java
public interface BotFilter extends Comparable<BotFilter> {
    void doFilter(BotRequest botRequest, BotResponse botResponse, BotFilterChain filterChain);
    default int getOrder() { return Integer.MAX_VALUE; } // Lower value = higher priority
    default boolean shouldFilter(BotRequest botRequest, BotResponse botResponse) { return true; }
}
```

Built-in filters (in order):
1. **BotMdcFilter** *(order `Integer.MIN_VALUE`)* — Set MDC keys: `bot.update.id`, `bot.transport`, `bot.user.id`, `bot.chat.id`
2. **BotContextSetterFilter** *(order `MIN_VALUE+1`)* — Resolve `User` and `Chat` from update
3. **BotObservabilityFilter** *(order `MIN_VALUE+2`)* — Wrap update in Micrometer `Observation`
4. **BotApiMethodsSenderFilter** *(order `MIN_VALUE+3`)* — Execute queued API calls
5. **BotLocaleSetterFilter** *(order `MIN_VALUE+100`, `core-i18n` with i18n enabled)* — Store the user's locale in `LocaleContextHolder`
6. **BotUpdatePublishingFilter** *(order `MIN_VALUE+1000`)* — Publish update to broker (if a producer is configured)

Custom filters can be inserted at any priority level.

### 3. Handler Dispatch (Three Tiers)

The dispatcher searches in order, stopping at first match:

**Tier 1: State Handlers**
- Methods with an effective `@BotChatState` (method-level, else class-level) naming at least one state — routing and default annotations alike; they match only when the chat is in one of those states
- Always executed first (highest priority)
- Ensures stateful handlers take precedence

**Tier 2: Bot Handlers**
- Spec-type handlers (`@BotCommand`, `@BotText`, `@BotCallbackQuery`, etc.)
- No state restriction (an empty or `BotChatState.ANY` value counts as none)
- Executed only if no Tier 1 match
- An empty value — `@BotCommand()`, `@BotText()`, `@BotCallbackQuery()` — is a catch-all for its update kind and, at equal `@BotOrder`, is tried after the specific mappings
- In groups, a command addressed to another bot (`/start@OtherBot`) does not match

**Tier 3: Default Handlers**
- `@BotDefaultHandler`, `@BotTextDefault`, `@BotDefaultCallbackQuery`, etc.
- No state restriction
- Executed only if no Tier 1 or Tier 2 match
- Fallback for unmatched updates; the global `@BotDefaultHandler` yields to the per-kind defaults
- When no tier matches, dispatch fails with `IllegalStateException("No handler found for update: …")`

### 4. Handler Method Invocation

#### Argument Resolution
The framework resolves method parameters automatically:

```java
@BotCommand("/start")
public String handleStart(
    User user, // Resolved from Update
    @BotCommandValue String command, // The matched "/start"
    @BotCommandQueryParam Integer code // Query param (e.g., /start 42)
) { ... }
```

All resolvable parameters:
- `Update` — Raw Telegram update
- `User` — Sender
- `Chat` — Chat context
- `Message` — The message of the update; for edited messages, channel posts and business messages it is taken from that field
- `BotRequest` — Internal request (filter context); also carries `setAttribute`/`getAttribute` for cross-cutting data
- `BotResponse` — Internal response accumulator; also carries `setAttribute`/`getAttribute`
- `TelegramClient` — API client
- `BotMetadata` — Bot's own info (id, username)
- `Throwable` — Exception being handled (in `@BotExceptionHandler` only)
- `Contact` — Shared contact (in `@BotContact` handlers only)
- `Location` — Shared location (in `@BotLocation` handlers only)
- `BotMarkupContext` — Markup factory params (in `@BotMarkup` factory methods only)
- `Locale` — User's locale (requires `core-i18n`)
- Annotated scalars (`@BotCommandValue`, `@BotTextValue`, `@BotCallbackQueryData`, `@BotCommandQueryParam`)
- Custom types via `BotArgumentResolver`

#### Method Execution
Handler method is invoked with resolved arguments. Any exceptions are caught and routed to `@BotExceptionHandler` methods if defined.

#### Return-Type Handling
The return value is converted to `BotApiMethod` calls:

```java
// Return type → Handler behavior
String → SendMessage to current chat
PlainReply → SendMessage + optional keyboard; PlainReply.of(text, args...) applies MessageFormat {0}, {1}, …
BotApiMethod<?> → Enqueued and executed directly
Collection<BotApiMethod<?>> → All executed in insertion order
Collection<Object> → Per-element dispatch to matching handler
void / null → No response sent
LocalizedReply → MessageSource key lookup with MessageFormat args + SendMessage (core-i18n)
```

### 5. Response Execution
Queued `BotApiMethod` calls are executed by `BotApiMethodsSenderFilter`.

## Handler Dispatch Tiers (Detailed Example)

Suppose user is in `"REGISTRATION"` state and sends text "John":

```java
@BotController
public class RegistrationBot {
    // Tier 1: State handler — MATCHES (state is "REGISTRATION")
    @BotText("John")
    @BotChatState("REGISTRATION")
    public String handleRegistrationText() {
        return "Name saved!";
    }
    
    // Would not be reached (Tier 1 matched first)
    @BotText("John")
    public String handleGeneralText() {
        return "Generic response";
    }
    
    // Would not be reached (Tier 1 matched first)
    @BotTextDefault
    public String handleDefault() {
        return "Default";
    }
}
```

Result: "Name saved!" is returned (Tier 1 handler executed).

## Exception / Error Flow

When a handler method throws an exception, the framework follows this path:

```
Handler method (or a filter) throws Exception
  
  
DefaultBotFilterChain catches it — once, in the innermost chain link
  
   @BotExceptionHandler in the @BotController that was handling the update?
        YES → invoke exception handler method → its reply is still sent
  
   @BotExceptionHandler in any @BotControllerAdvice?
        YES → invoke advice exception handler → its reply is still sent
  
   No handler for the exception itself → repeat both checks for each cause
     (outermost first), e.g. a TelegramApiException wrapped in a RuntimeException
  
   NO handler found → exception is logged once and rethrown to the transport
        long polling: logged, nothing sent to the user
        webhook: HTTP 500, Telegram redelivers the update
        Kafka consumer: record redelivered by the container's error handler
        RabbitMQ consumer: message rejected without requeue (dead-lettered if a DLX is set)
```

Within each group the most specific exception type wins. A controller's handlers only see
exceptions raised while that controller handled the update; exceptions from filters or other
controllers go to `@BotControllerAdvice` handlers.

:::tip Best Practice
Always define a catch-all `@BotExceptionHandler(Exception.class)` in a `@BotControllerAdvice`
so users receive a friendly error message instead of silence.
:::

```java
@BotControllerAdvice
public class GlobalErrorHandler {

    @BotExceptionHandler(Exception.class)
    public String onAnyError(Exception ex, User user) {
        log.error("Unhandled error for user {}", user.getId(), ex);
        return " Something went wrong. Please try again later.";
    }
}
```

## Extension Points

### 1. Custom BotFilter
Intercept all updates for middleware logic (auth, logging, rate-limiting).

### 2. Custom BotArgumentResolver
Inject custom types into handler methods.

### 3. Custom BotReturnTypeHandler
Support new return types beyond built-in ones.

### 4. Custom Transport
Subclass `Bot` for a new update source.

### 5. Custom BotChatStateService
Replace in-memory implementation with Redis, JDBC, etc.

## Configuration

### Required Property
```yaml
easygram:
  token: YOUR_BOT_TOKEN
```

### Optional Properties
```yaml
# Update delivery transport (defaults to LONG_POLLING — omit block entirely for long-polling bots)
easygram:
  update:
    transport: LONG_POLLING   # LONG_POLLING | WEBHOOK | KAFKA_CONSUMER | RABBIT_CONSUMER | NONE
    webhook:                  # only needed when transport: WEBHOOK
      url: https://example.com/webhook
      path: /webhook
      secret-token: ${WEBHOOK_SECRET}

# Long-polling tuning (longpolling module)
easygram:
  update:
    long-polling:
      limit: 100             # 1–100
      timeout-seconds: 50

# Internationalisation (core-i18n module) — disabled unless enabled: true
easygram:
  i18n:
    enabled: true
    default-locale: en

# Broker integration (messaging-api module — omit block for standalone bots)
# Producer pattern: poll/webhook + publish to broker
easygram:
  messaging:
    forward-only: false      # true = skip local handlers, publish only
    fail-on-publish-error: false
    producer:
      type: KAFKA    # KAFKA | RABBIT
    kafka:
      topic: easygram-updates
      group-id: easygram-bot   # consumer group ID (KAFKA_CONSUMER transport)
    rabbit:
      exchange: easygram-exchange
      queue: easygram-updates
      routing-key: easygram.updates

# Consumer pattern: set transport to receive from broker
# easygram.update.transport: KAFKA_CONSUMER   # or RABBIT_CONSUMER
```

## Request/Response Model

### BotRequest
```java
Update update // Raw Telegram update
TelegramClient telegramClient // Telegram API client
User user // Resolved sender (set by BotContextSetterFilter)
Chat chat // Resolved chat (set by BotContextSetterFilter)
Throwable throwable // Populated when routing to @BotExceptionHandler
BotMetadata botMetadata // Bot's own info (token, id, username)

// Request-scoped attribute store — share data between filters, resolvers, and handlers:
void setAttribute(String key, Object value) // null removes the key
<T> T getAttribute(String key)
Map<String,Object> getAttributes() // unmodifiable view
```

### BotResponse
```java
// Accumulates API calls to execute; methods:
void addBotApiMethod(BotApiMethod<?> method)
void addBotApiMethods(Collection<BotApiMethod<?>> methods)
Collection<BotApiMethod<?>> getBotApiMethods()

// Response-scoped attribute store (shared with filters and return-type handlers):
void setAttribute(String key, Object value) // null removes the key
<T> T getAttribute(String key)
Map<String,Object> getAttributes() // unmodifiable
```

## Concurrency Model

- **Thread-safe** — All framework components are thread-safe
- **Filter chain** — Executed serially per update
- **Bot handler registry** — Shared and immutable after startup
- **Chat state service** — Pluggable (in-memory default is thread-safe)
- **Argument resolvers** — Must be thread-safe
- **ExecutorService** — Long polling hands every update of a batch to the bot's executor (`EasygramExecutorServiceProvider`); the webhook transport processes an update on the HTTP request thread, and broker consumers on the listener container thread

## Dependency Injection

All framework components use Spring dependency injection:
- Auto-wired via `@Autowired` or constructor injection
- `@ConditionalOnMissingBean` allows easy bean overrides
- Custom filters, resolvers, and handlers are auto-scanned and registered

