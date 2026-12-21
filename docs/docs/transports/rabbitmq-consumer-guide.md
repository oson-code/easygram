---
id: rabbitmq-consumer-guide
title: RabbitMQ Consumer Transport
description: Run a RabbitMQ consumer bot with Easygram — configure easygram.update.transport=RABBIT_CONSUMER, exchange, queue, routing-key, spring.rabbitmq, and Docker Compose setup.
keywords: [telegram bot rabbitmq consumer, easygram rabbitmq transport, spring boot telegram rabbitmq, AMQP telegram bot java, easygram rabbit consumer]
---

# RabbitMQ Consumer Transport

The RabbitMQ consumer transport lets your bot receive Telegram updates from a RabbitMQ queue instead of polling Telegram directly. A separate **producer bot** publishes updates to the exchange; this bot only processes them.

**Full source:** [`samples/rabbit-consumer-bot`](https://github.com/oson-code/easygram/tree/main/samples/rabbit-consumer-bot) — run it together with [`samples/longpolling-as-producer`](https://github.com/oson-code/easygram/tree/main/samples/longpolling-as-producer), which publishes to RabbitMQ.

## Architecture

```
Telegram API
    ↓  (long-polling or webhook)
Producer Bot  →  [RabbitMQ Exchange]  →  [Queue: easygram-updates]
                                                 ↓
                                         Consumer Bot instance(s)
```

## Add Dependencies

`messaging-api` includes RabbitMQ consumer support, but `spring-boot-starter-amqp` is **optional** in `messaging-api` to avoid unwanted broker connections. Declare it explicitly:

```xml
<!-- Easygram starter (already includes messaging-api) -->
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>

<!-- Required: spring-amqp is marked optional in messaging-api -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

Or without the starter:

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>messaging-api</artifactId>
    <version>0.1.0</version>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

## Configuration

**application.yml:**
```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: RABBIT_CONSUMER
  messaging:
    rabbit:
      exchange: easygram-exchange
      queue: easygram-updates
      routing-key: easygram.updates
      create-if-absent: true

spring:
  rabbitmq:
    host: ${RABBITMQ_HOST:localhost}
    port: 5672
    username: ${RABBITMQ_USER:guest}
    password: ${RABBITMQ_PASS:guest}
```

:::info Consumer transport
When `easygram.update.transport=RABBIT_CONSUMER`, the bot receives updates from RabbitMQ — not from
Telegram directly. Long-polling and webhook transports are not started. The bot still calls
`getMe` at startup and sends its replies straight to the Telegram Bot API, so it needs the same
token as the producer. If `spring-boot-starter-amqp` is missing, startup fails because no consumer
bot bean can be created.
:::

## Configuration Reference

### `easygram.update.*`

| Property | Required | Default | Description |
|---|---|---|---|
| `easygram.update.transport` | **Yes** | — | Must be `RABBIT_CONSUMER` |

### `easygram.messaging.rabbit.*`

| Property | Required | Default | Description |
|---|---|---|---|
| `easygram.messaging.rabbit.exchange` | No | `easygram-exchange` | RabbitMQ exchange to bind the queue to |
| `easygram.messaging.rabbit.queue` | No | `easygram-updates` | Queue name for consuming updates |
| `easygram.messaging.rabbit.routing-key` | No | `easygram.updates` | Routing key for the exchange binding |
| `easygram.messaging.rabbit.create-if-absent` | No | `true` | Auto-create exchange, queue, and binding on startup |

### Standard Spring RabbitMQ properties

| Property | Required | Description |
|---|---|---|
| `spring.rabbitmq.host` | No | RabbitMQ server hostname (default: `localhost`) |
| `spring.rabbitmq.port` | No | Port (default: 5672) |
| `spring.rabbitmq.username` | No | Username (default: `guest`) |
| `spring.rabbitmq.password` | No | Password (default: `guest`) |
| `spring.rabbitmq.virtual-host` | No | Virtual host (default: `/`) |

## Example Bot

```java
@SpringBootApplication
public class RabbitConsumerBotApp {
    public static void main(String[] args) {
        SpringApplication.run(RabbitConsumerBotApp.class, args);
    }
}

@BotController
public class RabbitConsumerBot {

    @BotCommand("/start")
    public String onStart(User user) {
        return "Hello " + user.getFirstName() + " — update received from RabbitMQ!";
    }

    @BotDefaultHandler
    public String onAny(@BotTextValue String text) {
        return "Processed via RabbitMQ: " + text;
    }
}
```

## Docker Deployment

```yaml
services:
  rabbitmq:
    image: rabbitmq:3-management
    ports:
      - "5672:5672"
      - "15672:15672"   # Management UI
    environment:
      RABBITMQ_DEFAULT_USER: rabbit
      RABBITMQ_DEFAULT_PASS: rabbit
    healthcheck:
      test: ["CMD", "rabbitmq-diagnostics", "ping"]
      interval: 10s
      timeout: 5s
      retries: 5

  bot:
    build: .
    environment:
      easygram.token: ${BOT_TOKEN}
      easygram.update.transport: RABBIT_CONSUMER
      easygram.messaging.rabbit.exchange: easygram-exchange
      easygram.messaging.rabbit.queue: easygram-updates
      easygram.messaging.rabbit.routing-key: easygram.updates
      spring.rabbitmq.host: rabbitmq
      spring.rabbitmq.username: rabbit
      spring.rabbitmq.password: rabbit
    depends_on:
      rabbitmq:
        condition: service_healthy
    restart: unless-stopped
```

**Run:**
```bash
BOT_TOKEN="your_token" docker compose up
```

Open the RabbitMQ Management UI at [http://localhost:15672](http://localhost:15672) (user: `rabbit`, password: `rabbit`) to inspect exchanges, queues, and message rates.

## Error Handling & Reliability {#error-handling--reliability}

### Reject-without-requeue policy (no infinite requeue loops)

When processing a message fails, `RabbitBotUpdateListener` logs the error and throws
`AmqpRejectAndDontRequeueException`, so the AMQP container **rejects the message without
requeueing it**:

- A message with **malformed JSON**, or one that fails during dispatch, would fail the same way
  on every redelivery. Requeueing it would create a poison-message loop, so it is never requeued.
- If the queue has a **Dead-Letter Exchange (DLX)**, the rejected message is routed there for
  inspection or replay. Without a DLX, the broker discards it.
- Telegram **4xx** rejections never reach this point: they are suppressed at the sender layer
  (see below), so the update counts as processed and the message is ACKed normally.

The failed message is logged at `ERROR` level with the full stack trace:

```
ERROR [botRabbitListenerContainer-1] — [messageId=263056385] Failed to process RabbitMQ message
  — rejecting without requeue (dead-lettered if the queue has a DLX)
```

### Dead-Letter Exchange (DLX) for failed-message routing

To keep failed messages instead of dropping them, the update queue needs the
`x-dead-letter-exchange` argument. With `create-if-absent: true` (the default) both the consumer
and a RabbitMQ producer bot declare the queue on startup **without** arguments, and RabbitMQ
refuses to redeclare an existing queue with different arguments (`PRECONDITION_FAILED`). Pick one
of two setups:

**Replace the queue declaration.** Declare a `Queue` bean named `rabbitConsumerQueue` — the
auto-configured one backs off, and the binding uses yours. On a RabbitMQ producer bot, override
`rabbitPublisherQueue` the same way, or set `create-if-absent: false` there:

```java
@Bean
public Queue rabbitConsumerQueue(EasygramRabbitProperties props) {
    return QueueBuilder.durable(props.queue())
            .deadLetterExchange("easygram-dlx")
            .deadLetterRoutingKey("failed")
            .build();
}
```

**Or declare everything on the broker** and set `create-if-absent: false` on every bot that uses
the queue. The exchange and the binding are then not created for you either:

```bash
# Using rabbitmqadmin or management UI:
rabbitmqadmin declare exchange name=easygram-exchange type=topic durable=true
rabbitmqadmin declare queue name=easygram-updates durable=true \
  arguments='{"x-dead-letter-exchange":"easygram-dlx","x-dead-letter-routing-key":"failed"}'
rabbitmqadmin declare binding source=easygram-exchange destination=easygram-updates \
  routing_key=easygram.updates
```

In both cases the dead-letter exchange (`easygram-dlx` here) and a queue bound to it must exist.

:::info Why reject-without-requeue
Automatic requeue would retry a broken message thousands of times per second. Rejecting without
requeue avoids the loop, and with a DLX you still get visibility into failed messages.
:::

### 4xx Telegram errors: suppressed at the sender layer

`BotApiMethodsSenderFilter` (the built-in filter that calls the Telegram API) classifies
Telegram errors before they can reach the AMQP layer:

| Error type | Behavior |
|---|---|
| **4xx (400–499) except 429** | Logged as `ERROR`, **suppressed** — not propagated to exception handlers |
| **429 Too Many Requests, 5xx, network errors** | Logged as `ERROR`, **re-thrown** — reaches your `@BotExceptionHandler` |

This means a `400 Bad Request: can't parse entities` error is silently dropped (after
logging) and the message is ACKed normally. Only transient errors (429, 5xx, network) are
surfaced to your exception handlers:

```java
// Receives 429, 5xx and network errors only — other 4xx are suppressed before this runs
@BotExceptionHandler(TelegramApiException.class)
public void onTelegramError(TelegramApiException e) {
    log.error("Transient Telegram error: {}", e.getMessage());
}
```

---

## Use Cases

| Use case | Pattern |
|---|---|
| Microservice integration | Producer bot forwards; consumer bots specialise |
| Work queue | Multiple consumer instances share the load |
| Dead-letter handling | Route failed messages to a dead-letter exchange for retry |
| Priority queues | Use RabbitMQ priority queues to handle urgent updates first |

---

All transports covered! Next: [Broker Publishing](../advanced/broker-publishing) to set up a producer bot.

