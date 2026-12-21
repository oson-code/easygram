# spring-boot-starter

> One-stop dependency for the Easygram framework.

This starter pulls in the core engine, all transport modules, and i18n support with a single Maven or Gradle dependency. It is the recommended starting point for most bots.

---

## Table of Contents

- [Maven Dependency](#maven-dependency)
- [What's Included](#whats-included)
- [Transport Selection](#transport-selection)
- [Minimal Configuration](#minimal-configuration)
- [All Configuration Properties](#all-configuration-properties)
- [Starter vs. Individual Modules](#starter-vs-individual-modules)
- [Module Documentation](#module-documentation)
- [See Also](#see-also)

---

## Maven Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>
```

### Gradle (Kotlin DSL)

```kotlin
implementation("uz.osoncode.easygram:spring-boot-starter:0.1.0")
```

---

## What's Included

The starter pulls in every module except `core-observability` transitively — you get all of these with the single dependency above:

| Module | Artifact ID | What it provides |
|---|---|---|
| Core API | `core-api` | Annotations, interfaces, model classes |
| Core Engine | `core` | Dispatching, filter pipeline, MDC tracing, argument/return-type handling |
| Chat State | `core-chatstate` | `InMemoryBotChatStateService` |
| i18n | `core-i18n` | `BotMessageSource`, `BotKeyboardFactory`, `Locale` injection (active only with `easygram.i18n.enabled: true`) |
| Long-Polling | `longpolling` | `getUpdates` polling transport (default) |
| Webhook | `webhook` | Spring MVC endpoint transport — brings `spring-boot-starter-web` |
| Messaging | `messaging-api` | Kafka + RabbitMQ publisher and consumer transports (broker libraries are optional, see below) |

**Optional runtime dependencies** (not pulled transitively — add only what you use):

| Library | Required when | Notes |
|---|---|---|
| `uz.osoncode.easygram:core-observability` | Actuator health/info or Micrometer metrics | Health indicator, info contributor, `BotObservabilityFilter` |
| `spring-kafka` | `KAFKA_CONSUMER` transport or Kafka publisher | Kafka client + Spring Kafka |
| `spring-boot-starter-amqp` | `RABBIT_CONSUMER` transport or RabbitMQ publisher | RabbitMQ client + Spring AMQP |

`spring-boot-starter-web` needs no separate declaration — the `webhook` module brings it in, so an
application built on the starter runs an embedded web server.

> For a lean classpath (e.g., long-polling only — no Spring MVC), depend on the specific transport module directly — see [Starter vs. Individual Modules](#starter-vs-individual-modules).

---

## Transport Selection

Only **one** transport is active at a time, controlled by `easygram.update.transport`:

| Value | Default? | Description |
|---|---|---|
| `LONG_POLLING` | ✅ | Polls `getUpdates` API — no public URL required |
| `WEBHOOK` | | Spring MVC endpoint — requires a public HTTPS URL |
| `KAFKA_CONSUMER` | | Consumes `Update` JSON from a Kafka topic |
| `RABBIT_CONSUMER` | | Consumes `Update` JSON from a RabbitMQ queue |
| `NONE` | | No transport — the application feeds updates to the framework itself |

Publishing received updates to Kafka or RabbitMQ is configured separately with
`easygram.messaging.producer.type` — see [messaging-api/README.md](../messaging-api/README.md).

---

## Minimal Configuration

### Long-polling (default)

```yaml
easygram:
  token: ${BOT_TOKEN}
```

No other properties are required. Long-polling starts automatically.

### Webhook

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: WEBHOOK
    webhook:
      url: https://bot.example.com/webhook
      secret-token: ${WEBHOOK_SECRET}   # strongly recommended
```

### Kafka consumer

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: KAFKA_CONSUMER
  messaging:
    kafka:
      topic: easygram-updates
      group-id: my-bot-group

spring:
  kafka:
    bootstrap-servers: kafka:9092
```

Requires `spring-kafka` on the classpath.

### RabbitMQ consumer

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: RABBIT_CONSUMER
  messaging:
    rabbit:
      queue: easygram-updates

spring:
  rabbitmq:
    host: rabbitmq
    username: guest
    password: guest
```

Requires `spring-boot-starter-amqp` on the classpath.

---

## All Configuration Properties

| Property | Default | Description |
|---|---|---|
| `easygram.token` | — | **Required.** Bot token from @BotFather |
| `easygram.update.transport` | `LONG_POLLING` | Active transport: `LONG_POLLING`, `WEBHOOK`, `KAFKA_CONSUMER`, `RABBIT_CONSUMER`, `NONE` |
| `easygram.telegram-url.host` / `.schema` / `.port` / `.test-server` | — / — / — / `false` | Custom (self-hosted or local) Bot API server; the official URL is used when `host` is unset |
| `easygram.update.long-polling.limit` | `100` | Max updates per `getUpdates` call (1–100) |
| `easygram.update.long-polling.timeout-seconds` | `50` | Long-poll timeout in seconds |
| `easygram.update.webhook.url` | — | Public HTTPS URL for webhook registration (required for `WEBHOOK`) |
| `easygram.update.webhook.path` | `/webhook` | Local request path Spring MVC listens on |
| `easygram.update.webhook.secret-token` | — | Header validation secret (recommended) |
| `easygram.update.webhook.require-secret-token` | `false` | Fail startup when no secret token is configured |
| `easygram.update.webhook.max-body-bytes` | `1048576` | Larger request bodies are rejected with `413` |
| `easygram.update.webhook.max-connections` | `40` | Max simultaneous Telegram connections (1–100) |
| `easygram.update.webhook.drop-pending-updates` | `false` | Drop queued updates on webhook registration |
| `easygram.update.webhook.unregister-on-shutdown` | `false` | Call `DeleteWebhook` on graceful shutdown |
| `easygram.messaging.producer.type` | — | `KAFKA` or `RABBIT`: publish every received update to a broker |
| `easygram.messaging.forward-only` | `false` | Publish only; skip local `@BotController` handlers |
| `easygram.messaging.fail-on-publish-error` | `false` | Propagate broker publish failures instead of logging them |
| `easygram.messaging.kafka.topic` | `easygram-updates` | Kafka topic (producer and consumer) |
| `easygram.messaging.kafka.group-id` | `easygram-bot` | Consumer group of the Kafka consumer transport |
| `easygram.messaging.kafka.create-if-absent` | `true` | Auto-create the topic on startup |
| `easygram.messaging.kafka.partitions` | `1` | Partitions for the auto-created topic |
| `easygram.messaging.kafka.replication-factor` | `1` | Replication factor for the auto-created topic |
| `easygram.messaging.rabbit.queue` | `easygram-updates` | RabbitMQ queue (producer and consumer) |
| `easygram.messaging.rabbit.exchange` | `easygram-exchange` | Exchange for the auto-created queue binding |
| `easygram.messaging.rabbit.routing-key` | `easygram.updates` | Routing key for the auto-created binding |
| `easygram.messaging.rabbit.create-if-absent` | `true` | Auto-create exchange/queue/binding |
| `easygram.i18n.enabled` | `false` | Activate `core-i18n` (message bundles, localised keyboards, `Locale` injection) |
| `easygram.i18n.default-locale` | `en` | Fallback locale when user locale cannot be resolved |

---

## Starter vs. Individual Modules

Use individual modules for a **minimal dependency tree**:

```xml
<!-- Long-polling only — no Spring MVC, no Kafka, no AMQP -->
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>longpolling</artifactId>
    <version>0.1.0</version>
</dependency>
```

The starter is convenient but brings `spring-boot-starter-web` (through `webhook`) and the `messaging-api` and `core-i18n` modules onto your classpath even if you use only one transport. For production bots where classpath size matters, depend on the specific transport module directly — and add `core-i18n` yourself if you need it.

| Scenario | Recommended dependency |
|---|---|
| Development / quick start | `spring-boot-starter` (this module) |
| Long-polling only | `longpolling` |
| Webhook only | `webhook` |
| Kafka consumer only | `messaging-api` + `spring-kafka` |
| RabbitMQ consumer only | `messaging-api` + `spring-boot-starter-amqp` |
| Custom extension module | `core-api` only |

---

## Module Documentation

| Module | Documentation |
|---|---|
| Core API | [core-api/README.md](../core-api/README.md) |
| Core Engine | [core/README.md](../core/README.md) |
| Long-Polling | [longpolling/README.md](../longpolling/README.md) |
| Webhook | [webhook/README.md](../webhook/README.md) |
| Chat State | [core-chatstate/README.md](../core-chatstate/README.md) |
| i18n | [core-i18n/README.md](../core-i18n/README.md) |
| Observability | [core-observability/README.md](../core-observability/README.md) |
| Messaging (Kafka + RabbitMQ) | [messaging-api/README.md](../messaging-api/README.md) |
| Samples | [samples/README.md](../samples/README.md) |

---

## See Also

- [Root README](../README.md) — project overview, features, quick start
- [samples/README.md](../samples/README.md) — runnable example applications for each transport

