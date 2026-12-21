# samples

Runnable Spring Boot applications demonstrating every transport, chat-state-driven
multi-step flows, and broker-forwarding (producer) patterns.

---

## Table of Contents

- [Sample Overview](#sample-overview)
- [Build & Run](#build--run)
- [Samples](#samples)
  - [longpolling-bot](#longpolling-bot)
  - [webhook-bot](#webhook-bot)
  - [chatstate-bot](#chatstate-bot)
  - [i18n-registration-bot](#i18n-registration-bot)
  - [longpolling-as-producer](#longpolling-as-producer)
  - [webhook-as-producer](#webhook-as-producer)
  - [kafka-consumer-bot](#kafka-consumer-bot)
  - [rabbit-consumer-bot](#rabbit-consumer-bot)
  - [linkedlist-bot](#linkedlist-bot)
  - [tracing-bot](#tracing-bot)
  - [producer-bot](#producer-bot)
- [Architecture Patterns](#architecture-patterns)

---

## Sample Overview

| Sample | Transport | Broker | Chat State | Description |
|---|---|---|---|---|
| `longpolling-bot` | Long-polling | — | — | Minimal echo bot |
| `webhook-bot` | Webhook | — | — | Echo bot over HTTPS webhook |
| `chatstate-bot` | Long-polling | — | ✅ | Multi-step registration wizard |
| `i18n-registration-bot` | Long-polling | — | ✅ | i18n wizard: `LocalizedReply`, `@BotTextPattern`, `@BotReplyButton`, observability |
| `longpolling-as-producer` | Long-polling | Kafka / RabbitMQ | — | Forwards updates to a broker |
| `webhook-as-producer` | Webhook | Kafka / RabbitMQ | — | Forwards updates to a broker |
| `kafka-consumer-bot` | Kafka consumer | Kafka | — | Processes updates from a Kafka topic |
| `rabbit-consumer-bot` | RabbitMQ consumer | RabbitMQ | — | Processes updates from a RabbitMQ queue |
| `linkedlist-bot` | Long-polling | In-memory queue | — | Custom `BotUpdatePublisher` + consumer thread, traces in Tempo |
| `tracing-bot` | Kafka consumer | Kafka | — | Metrics, traces and logs in Grafana (Prometheus, Tempo, Loki) |
| `producer-bot` | Long-polling / Webhook | Kafka / RabbitMQ | — | Standalone, Docker-ready forwarder configured by properties only |

Every sample depends on the Easygram `spring-boot-starter` (`uz.osoncode.easygram`, version
`0.1.0` from Maven Central); samples that need a broker, Actuator or tracing add those libraries
themselves.

---

## Build & Run

From the repository root, build all sample apps (skipping tests):

```bash
cd samples
mvn package -DskipTests
```

`producer-bot` is not part of this reactor — build it with `mvn -f producer-bot/pom.xml package`.

Run a specific sample — every sample reads the token from the `BOT_TOKEN` environment variable
(get one from [@BotFather](https://t.me/BotFather)):

```bash
cd samples/longpolling-bot
BOT_TOKEN=<your-token> mvn spring-boot:run
```

Samples that need a broker or an observability stack ship a `docker-compose.yml` next to their
`pom.xml`; start it first with `docker compose up -d`.

---

## Samples

### longpolling-bot

**Module:** `samples/longpolling-bot`

The simplest possible bot. Uses the default long-polling transport; no extra infrastructure needed.

**Key classes:**
- `LongpollingBotApplication` — Spring Boot entry point that overrides `EasygramOkHttpClientProvider` to tune OkHttp timeouts
- `EchoBotController` — handles `/start`, `/help`, plain text, and an unknown-update fallback

**Configuration snippet:**
```yaml
easygram:
  token: "${BOT_TOKEN}"
  # update.transport defaults to LONG_POLLING — no need to set it
```

**Dependencies:** `spring-boot-starter`

---

### webhook-bot

**Module:** `samples/webhook-bot`

Echo bot using the webhook transport. Requires a public HTTPS URL (e.g. from [jprq](https://jprq.site), [ngrok](https://ngrok.com), or a real domain) so Telegram can POST updates.

**Key classes:**
- `WebhookBotApplication` — plain Spring Boot entry point
- `EchoBotController` — same handlers as the long-polling sample

**Configuration snippet** (replace `url` with your public HTTPS address):
```yaml
easygram:
  token: "${BOT_TOKEN}"
  update:
    transport: WEBHOOK
    webhook:
      url: "https://example.com/webhook"
      path: /webhook
      # secret-token: "your-secret-token"
      drop-pending-updates: false
      unregister-on-shutdown: false

server:
  port: 8080
```

**Dependencies:** `spring-boot-starter`

---

### chatstate-bot

**Module:** `samples/chatstate-bot`

Demonstrates multi-step conversation flows using `@BotChatState` and `BotChatStateService`.
A three-step registration wizard collects a user's **name → age → city**, with `/cancel`
available at any step.

**Registration flow:**

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> AWAITING_NAME : /register
    AWAITING_NAME --> AWAITING_AGE : user sends name
    AWAITING_AGE --> AWAITING_CITY : user sends valid age
    AWAITING_AGE --> AWAITING_AGE : invalid input (re-prompt)
    AWAITING_CITY --> Idle : user sends city (done ✅)
    AWAITING_NAME --> Idle : /cancel
    AWAITING_AGE --> Idle : /cancel
    AWAITING_CITY --> Idle : /cancel
```

**Key classes:**

| Class | Purpose |
|---|---|
| `ChatStateBotApplication` | Spring Boot entry point |
| `RegistrationState` | Enum defining wizard stages (`AWAITING_NAME`, `AWAITING_AGE`, `AWAITING_CITY`) |
| `RegistrationFlowController` | `@BotChatState`-guarded handlers for each wizard step |
| `GlobalCommandController` | `/start`, `/status`, `/cancel`, and default handler |
| `RegistrationMarkups` | `@BotMarkup("kb_cancel")` reply keyboard with a "❌ Cancel" button |

**What this sample teaches:**

1. **Class-level `@BotChatState`** — restricts all methods in `RegistrationFlowController` to
   run only during registration states.
2. **Method-level override** — `/register` uses bare `@BotChatState` (empty array) to accept
   any state, overriding the class restriction and allowing restart.
3. **Declarative transitions** — `@BotForwardChatState("AWAITING_NAME")` moves the chat to the
   next state after the handler succeeds; `@BotClearChatState` (on `/cancel`, the
   "❌ Cancel" button and the last step) ends the wizard.
4. **Enum-based states** — `chatStateService.setState(userId, RegistrationState.AWAITING_CITY)`
   (only after a valid age) and `chatStateService.getStateAs(userId, RegistrationState.class)`
   for type-safe state access.
5. **Keyboards** — `@BotReplyMarkup("kb_cancel")` attaches the cancel keyboard;
   `@BotClearMarkup` removes it at the end.
6. **Multiple controllers** — the two controllers cooperate seamlessly; the framework routes
   to the correct handler based on current state.

**Configuration snippet:**
```yaml
easygram:
  token: "${BOT_TOKEN}"
  # InMemoryBotChatStateService is registered automatically — no extra config needed.
```

**Dependencies:** `spring-boot-starter` (`core-chatstate` comes transitively through `core`)

**Interaction example:**
```
User:  /register
Bot:   📝 Let's get you registered! Step 1/3 — What is your full name?

User:  Alice Smith
Bot:   ✅ Name saved: Alice Smith. Step 2/3 — How old are you?

User:  abc
Bot:   ⚠️ That doesn't look like a number. Please enter your age as digits only.

User:  30
Bot:   ✅ Age saved: 30. Step 3/3 — Which city do you live in?

User:  /status
Bot:   📝 Wizard in progress — waiting for your city (step 3/3).

User:  Tashkent
Bot:   🎉 Registration complete! City: Tashkent ...

User:  /status
Bot:   ℹ️ You have no active registration wizard.
```

---

### i18n-registration-bot

**Module:** `samples/i18n-registration-bot`

Internationalised multi-step registration wizard. Builds on the chat-state concepts from
`chatstate-bot` and layers in every i18n feature: `LocalizedReply` (with message arguments),
`BotMessageSource`, `BotKeyboardFactory`, `@BotReplyButton` with message-key matching,
`@BotTextPattern` for declarative input validation routing, and Spring Boot Actuator /
Micrometer observability.

**Registration flow:**

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> AWAITING_NAME : /register
    AWAITING_NAME --> AWAITING_PHONE : name sent
    AWAITING_PHONE --> AWAITING_CITY : valid phone / @BotContact
    AWAITING_PHONE --> AWAITING_PHONE : invalid input (re-prompt)
    AWAITING_CITY --> Idle : city sent (done ✅)
    AWAITING_NAME --> Idle : cancel button
    AWAITING_PHONE --> Idle : cancel button
    AWAITING_CITY --> Idle : cancel button
```

**Key classes:**

| Class | Purpose |
|---|---|
| `I18nRegistrationBotApplication` | Spring Boot entry point |
| `RegistrationState` | Enum: `AWAITING_NAME`, `AWAITING_PHONE`, `AWAITING_CITY` |
| `RegistrationController` | Wizard steps; uses `LocalizedReply` and `@BotTextPattern` for phone routing |
| `GlobalController` | `/start` (built with `BotMessageSource`), `/status`, `/cancel`; demonstrates `Locale` injection |
| `RegistrationMarkups` | `@BotMarkup` keyboards built with `BotKeyboardFactory` and bound to chat states (cancel button, phone request) |

**i18n patterns demonstrated:**

1. **`LocalizedReply`** — every step prompt is a single translated message key
2. **Message arguments** — `LocalizedReply.of("register.complete", "(saved)", "(saved)", city)`
   fills the `{0}`, `{1}`, `{2}` placeholders (`java.text.MessageFormat`) of the translated summary
3. **`@BotReplyButton("btn.cancel")`** — one annotation matches "❌ Cancel", "❌ Bekor qilish", and "❌ Отмена" automatically
4. **`@BotTextPattern`** — routes valid phone numbers (`^\+\d{7,15}$`) to one handler and invalid input to another, eliminating if/else validation
5. **`Locale` injection** — injected directly as a method parameter via `BotLocaleArgumentResolver`
6. **`@BotContact`** — accepts a Telegram contact share as an alternative to typing a number
7. **Bean Validation** — `@NotBlank` / `@Size` on handler parameters; caught by a local `@BotExceptionHandler(ConstraintViolationException.class)` that returns localised error messages
8. **State-bound keyboards** — `@BotMarkup` methods annotated with `@BotChatState` are attached
   automatically to replies sent while the chat is in that state

**Observability included** — the sample ships with a `docker-compose.yml` running the bot,
Prometheus (`:9090`) and Grafana (`:3000`, `admin`/`admin`). The pre-built Grafana dashboard
visualises `easygram.update` latency histograms (`easygram_update_seconds_*`) and error rates.
The bot image is built from the packaged jar, so package it first:

```bash
mvn -f samples/pom.xml -pl i18n-registration-bot package -DskipTests
cd samples/i18n-registration-bot
BOT_TOKEN=<your-token> docker compose up --build
```

**Configuration snippet:**

```yaml
easygram:
  token: "${BOT_TOKEN}"
  i18n:
    enabled: true          # required — i18n support is off by default

spring:
  messages:
    basename: messages/bot
    encoding: UTF-8

management:
  endpoints:
    web:
      exposure:
        include: health,info,prometheus,metrics
```

**Dependencies:** `spring-boot-starter` (includes `core-i18n` and `core-chatstate` transitively), `core-observability` (declared explicitly — it is optional in the starter), `spring-boot-starter-actuator`, `micrometer-registry-prometheus`

**Supported locales:** English (`en`), Uzbek (`uz`), Russian (`ru`)

---

### longpolling-as-producer

**Module:** `samples/longpolling-as-producer`

Long-polling bot that **forwards every update to a broker** instead of (or in addition to)
processing it locally. Demonstrates the `messaging-api` producer + `forward-only` pattern:

```mermaid
flowchart LR
    TG[Telegram API] -->|getUpdates| LP[Long-polling bot]
    LP -->|publish| K[(Kafka topic\nor RabbitMQ queue)]
    K -->|consume| CB[Consumer bot\ne.g. kafka-consumer-bot]
```

Set `easygram.messaging.forward-only: true` to skip local handlers entirely.
Set it to `false` to both publish and handle locally.

**Switch broker** by changing `easygram.messaging.producer.type`:
```yaml
easygram:
  messaging:
    forward-only: true
    producer:
      type: RABBIT   # or: KAFKA
```

The sample publishes to RabbitMQ by default; its `docker-compose.yml` starts RabbitMQ
(`localhost:5672`, management UI on `:15672`, `rabbit`/`rabbit`). Pair it with
`rabbit-consumer-bot`. For `KAFKA`, start a Kafka broker on `localhost:9092` (e.g. the
`kafka-consumer-bot` compose file).

**Dependencies:** `spring-boot-starter`, `spring-kafka`, `spring-boot-starter-amqp`

---

### webhook-as-producer

**Module:** `samples/webhook-as-producer`

Same forward-only pattern as `longpolling-as-producer`, but using the webhook transport.

```mermaid
flowchart LR
    TG[Telegram API] -->|POST /webhook| WB[Webhook bot]
    WB -->|publish| K[(Kafka topic\nor RabbitMQ queue)]
    K -->|consume| CB[Consumer bot]
```

The sample publishes to Kafka by default (`producer.type: KAFKA`); its `docker-compose.yml`
starts Kafka (`localhost:9092`) and Kafka UI (`:8090`). Pair it with `kafka-consumer-bot`.
Set `easygram.update.webhook.url` to a public HTTPS URL that reaches port `8080`.

**Dependencies:** `spring-boot-starter`, `spring-kafka`, `spring-boot-starter-amqp`

---

### kafka-consumer-bot

**Module:** `samples/kafka-consumer-bot`

Processes Telegram updates consumed from a **Kafka topic**. Intended to run alongside a
producer sample (`longpolling-as-producer` or `webhook-as-producer`).

```mermaid
flowchart LR
    P[Producer bot] -->|publish JSON| T[(Kafka topic)]
    T -->|botKafkaListenerContainer| C[kafka-consumer-bot]
    C -->|sendMessage| TG[Telegram API]
```

**Configuration snippet:**
```yaml
easygram:
  token: "${BOT_TOKEN}"
  update:
    transport: KAFKA_CONSUMER
  messaging:
    kafka:
      topic: easygram-updates      # default
      group-id: my-telegram-bot    # default: easygram-bot
      create-if-absent: true

spring:
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      auto-offset-reset: earliest
```

Its `docker-compose.yml` starts Kafka (`localhost:9092`) and Kafka UI (`:8090`).

**Dependencies:** `spring-boot-starter`, `spring-kafka`

---

### rabbit-consumer-bot

**Module:** `samples/rabbit-consumer-bot`

Processes Telegram updates consumed from a **RabbitMQ queue**. Intended to run alongside a
producer sample.

```mermaid
flowchart LR
    P[Producer bot] -->|publish JSON| E[(RabbitMQ exchange)]
    E -->|routing key| Q[(Queue)]
    Q -->|botRabbitListenerContainer| C[rabbit-consumer-bot]
    C -->|sendMessage| TG[Telegram API]
```

**Configuration snippet:**
```yaml
easygram:
  token: "${BOT_TOKEN}"
  update:
    transport: RABBIT_CONSUMER
  messaging:
    rabbit:
      queue: easygram-updates
      exchange: easygram-exchange
      routing-key: easygram.updates
      create-if-absent: true

spring:
  rabbitmq:
    host: localhost
    port: 5672
    username: rabbit
    password: rabbit
```

Its `docker-compose.yml` starts RabbitMQ with the `rabbit`/`rabbit` user (management UI on
`:15672`). A message that fails processing is rejected without requeue.

**Dependencies:** `spring-boot-starter`, `spring-boot-starter-amqp`

---

### linkedlist-bot

**Module:** `samples/linkedlist-bot`

Shows that a broker is just a `BotUpdatePublisher`: the "broker" here is an in-memory
`LinkedBlockingDeque`. Long polling receives the updates; with `forward-only: true` the
publishing filter hands each one to the queue instead of the handlers, and a consumer thread
dispatches it through the filter chain. The trace context is carried with each queue entry, so
the producer and consumer halves form one trace.

```mermaid
flowchart LR
    TG[Telegram API] -->|getUpdates| LP[Long-polling transport]
    LP -->|LinkedListBotUpdatePublisher| Q[(LinkedBlockingDeque)]
    Q -->|LinkedListBotConsumer thread| H[EchoBotController]
    H -->|sendMessage| TG
```

**Key classes:**

| Class | Purpose |
|---|---|
| `LinkedListBotUpdatePublisher` | `BotUpdatePublisher` that enqueues the update with the current trace headers |
| `LinkedListBotConsumer` | Background thread that dequeues, restores the trace context and runs the filter chain (minus the publishing filter) |
| `BotQueueConfig` | Declares the shared queue bean |
| `EchoBotController` | `/start`, `/help`, echo and fallback handlers |

**Configuration snippet:**
```yaml
easygram:
  token: "${BOT_TOKEN}"
  update:
    transport: LONG_POLLING
  messaging:
    forward-only: true      # no producer.type — the custom publisher bean is enough

management:
  tracing:
    sampling:
      probability: 1.0
  otlp:
    tracing:
      endpoint: http://localhost:4318/v1/traces
```

Its `docker-compose.yml` starts Tempo (OTLP on `:4318`) and Grafana (`:3000`).

**Dependencies:** `spring-boot-starter`, `core-observability`, `spring-boot-starter-actuator`,
`micrometer-tracing-bridge-otel`, `opentelemetry-exporter-otlp`

---

### tracing-bot

**Module:** `samples/tracing-bot`

A Kafka consumer bot with the full observability stack: `easygram.update` metrics in
Prometheus, `easygram.update` spans (children of the Kafka listener's span, continuing the
producer's trace when the producer is traced too) in Tempo, and logs with `traceId` / MDC keys
in Loki — all browsable in Grafana with pre-built dashboards (bot metrics, JVM, logs, traces). Pair it with a producer that publishes to Kafka (`producer-bot`,
`webhook-as-producer`, or `longpolling-as-producer` with `producer.type: KAFKA`).

**Configuration snippet:**
```yaml
easygram:
  token: "${BOT_TOKEN}"
  update:
    transport: KAFKA_CONSUMER

management:
  tracing:
    sampling:
      probability: 1.0
  otlp:
    tracing:
      endpoint: http://localhost:4318/v1/traces
  metrics:
    tags:
      application: ${spring.application.name}

server:
  port: 8086
```

Its `docker-compose.yml` starts Kafka (`:9092`), Kafka UI (`:8090`), Tempo (`:3200`, OTLP
`:4318`), Prometheus (`:9090`, scraping the bot on `host.docker.internal:8086`), Loki (`:3100`)
and Grafana (`:3000`).

**Dependencies:** `spring-boot-starter`, `core-observability`, `spring-kafka`,
`spring-boot-starter-actuator`, `micrometer-tracing-bridge-otel`, `opentelemetry-exporter-otlp`,
`micrometer-registry-prometheus`, `loki-logback-appender`

---

### producer-bot

**Module:** `samples/producer-bot` (standalone project — not part of the `samples` reactor)

A Docker-ready forwarder with no bot code: it receives updates by long polling or webhook and
publishes them to Kafka or RabbitMQ, configured entirely through Spring properties in a `.env`
file. See [producer-bot/README.md](producer-bot/README.md).

**Dependencies:** `spring-boot-starter`, `spring-kafka`, `spring-boot-starter-amqp`

---

## Architecture Patterns

### Pattern 1 — Standalone bot (long-polling or webhook)

```mermaid
flowchart TD
    TG[Telegram API] -->|updates| T[Transport\nlongpolling / webhook]
    T --> F[BotFilter chain]
    F --> D[BotDispatcher]
    D --> H[BotController handlers]
    H -->|BotApiMethod| TG
```

### Pattern 2 — Fan-out: ingest → broker → processor

```mermaid
flowchart TD
    TG[Telegram API] -->|updates| P[Producer\nlongpolling / webhook]
    P -->|BotUpdatePublishingFilter| B[(Kafka / RabbitMQ)]
    B -->|deserialise| C[Consumer bot\nkafka-consumer / rabbit-consumer]
    C --> F[BotFilter chain]
    F --> D[BotDispatcher]
    D --> H[BotController handlers]
    H -->|BotApiMethod| TG
```

### Pattern 3 — Chat-state-driven conversation

```mermaid
flowchart TD
    U[User message] --> F[BotFilter chain]
    F --> D[BotDispatcher]
    D -->|check @BotChatState| S{Current state?}
    S -->|AWAITING_NAME| H1[collectName handler]
    S -->|AWAITING_AGE| H2[collectAge handler]
    S -->|AWAITING_CITY| H3[collectCity handler]
    S -->|null / any| H4[Global handler]
    H1 & H2 & H3 --> CS[(BotChatStateService\nIn-memory / Redis / JDBC)]

