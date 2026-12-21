# messaging-api

> Unified broker module for the Easygram framework.
> Contains the publisher SPI, Kafka publisher, RabbitMQ publisher,
> and both Kafka/RabbitMQ consumer transports.

---

## Table of Contents

- [Maven Dependency](#maven-dependency)
- [What's Included](#whats-included)
- [Configuration Overview](#configuration-overview)
- [Publisher SPI](#publisher-spi)
- [Kafka Producer (messaging.producer.type: KAFKA)](#kafka-producer)
- [RabbitMQ Producer (messaging.producer.type: RABBIT)](#rabbitmq-producer)
- [Kafka Consumer Transport (update.transport: KAFKA_CONSUMER)](#kafka-consumer-transport)
- [RabbitMQ Consumer Transport (update.transport: RABBIT_CONSUMER)](#rabbitmq-consumer-transport)
- [Forward-Only Mode](#forward-only-mode)
- [Custom Publisher](#custom-publisher)

---

## Maven Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>messaging-api</artifactId>
    <version>0.1.0</version>
</dependency>
```

Kafka and RabbitMQ are declared `optional` — add only the broker(s) you use:

```xml
<!-- Required for Kafka publishing or consuming -->
<dependency>
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka</artifactId>
</dependency>

<!-- Required for RabbitMQ publishing or consuming -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

`spring-boot-starter` already includes `messaging-api`, but optional dependencies are not
transitive: add `spring-kafka` and/or `spring-boot-starter-amqp` yourself in that case too.
Without the broker library the producer or consumer is simply not created — a consumer transport
then fails at startup, and a configured `producer.type` logs a warning that updates are not
forwarded.

---

## What's Included

| Component | Package | Description |
|-----------|---------|-------------|
| `BotUpdatePublisher` | `messaging` | SPI interface for publishing raw updates |
| `BotUpdatePublishingFilter` | `messaging` | Filter that invokes the publisher |
| `KafkaBotUpdatePublisher` | `messaging.kafka` | Publishes to Kafka topic via `KafkaTemplate` |
| `KafkaMessagingAutoConfiguration` | `messaging.kafka.autoconfigure` | Auto-configures Kafka producer |
| `RabbitBotUpdatePublisher` | `messaging.rabbit` | Publishes to RabbitMQ via `RabbitTemplate` |
| `RabbitMessagingAutoConfiguration` | `messaging.rabbit.autoconfigure` | Auto-configures RabbitMQ producer |
| `KafkaConsumerAutoConfiguration` | `messaging.kafka.consumer.autoconfigure` | Activates Kafka consumer transport |
| `RabbitConsumerAutoConfiguration` | `messaging.rabbit.consumer.autoconfigure` | Activates RabbitMQ consumer transport |
| `Easygram*Provider` | `messaging.kafka.provider`, `messaging.rabbit.provider` | Override hooks: `EasygramKafkaProducerFactoryProvider`, `EasygramKafkaTemplateProvider`, `EasygramKafkaConsumerFactoryProvider`, `EasygramRabbitConnectionFactoryProvider`, `EasygramRabbitTemplateProvider` (defaults wrap Spring Boot's `ProducerFactory` / `ConsumerFactory` / `ConnectionFactory`) |

All packages are under `uz.osoncode.easygram`. Every bean is `@ConditionalOnMissingBean`; the
listener containers are registered as `botKafkaListenerContainer` and
`botRabbitListenerContainer`.

---

## Configuration Overview

The role of the application is set by two properties:

| Role | Config | Receives updates from |
|------|--------|-----------------------|
| **Producer** — receives from Telegram, publishes to broker | `easygram.messaging.producer.type: KAFKA` or `RABBIT` | Telegram, via `easygram.update.transport` (`LONG_POLLING` by default, or `WEBHOOK`); local handlers also run unless `forward-only: true` |
| **Consumer** — reads from broker, dispatches to `@BotController` | `easygram.update.transport: KAFKA_CONSUMER` or `RABBIT_CONSUMER` | The broker — the consumer transport replaces long polling / webhook |

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: LONG_POLLING  # producer: LONG_POLLING or WEBHOOK; consumer: KAFKA_CONSUMER or RABBIT_CONSUMER
  messaging:
    producer:
      type: KAFKA            # or RABBIT  (producer only)

    kafka:                   # shared by producer + consumer
      topic: easygram-updates
      create-if-absent: true
      partitions: 1
      replication-factor: 1

    rabbit:                  # shared by producer + consumer
      exchange: easygram-exchange
      queue: easygram-updates
      routing-key: easygram.updates
      create-if-absent: true
```

| Property | Default | Description |
|---|---|---|
| `easygram.messaging.producer.type` | — | `KAFKA` or `RABBIT`; setting it turns publishing on |
| `easygram.messaging.forward-only` | `false` | Publish only — skip local handlers (see [Forward-Only Mode](#forward-only-mode)) |
| `easygram.messaging.fail-on-publish-error` | `false` | Rethrow a publish failure instead of logging it at `ERROR` and continuing |
| `easygram.messaging.kafka.topic` | `easygram-updates` | Topic to publish to / consume from |
| `easygram.messaging.kafka.group-id` | `easygram-bot` | Consumer group id (consumer only; set on the listener container, so it wins over `spring.kafka.consumer.group-id`) |
| `easygram.messaging.kafka.create-if-absent` | `true` | Declare the topic (`NewTopic`) on startup |
| `easygram.messaging.kafka.partitions` | `1` | Partitions of the declared topic |
| `easygram.messaging.kafka.replication-factor` | `1` | Replication factor of the declared topic (a value below 2 logs a warning on the producer) |
| `easygram.messaging.rabbit.exchange` | `easygram-exchange` | Topic exchange to publish to / bind the queue to |
| `easygram.messaging.rabbit.queue` | `easygram-updates` | Durable queue to consume from |
| `easygram.messaging.rabbit.routing-key` | `easygram.updates` | Routing key for publishing and for the binding |
| `easygram.messaging.rabbit.create-if-absent` | `true` | Declare the exchange, queue and binding on startup |

Connection settings come from the standard `spring.kafka.*` and `spring.rabbitmq.*` properties.

When a Micrometer `ObservationRegistry` bean is present, observation is enabled on the
`KafkaTemplate` / `RabbitTemplate` and on both listener containers, so the trace started by the
producer bot continues in the consumer bot.

---

## Publisher SPI

`BotUpdatePublisher` is the core SPI. The `BotUpdatePublishingFilter` calls it at order
`BotFilterOrder.PUBLISHING` (`Integer.MIN_VALUE + 1000`), after context filters have run.

```java
public interface BotUpdatePublisher {
    void publish(Update update);
}
```

The filter is registered whenever a `BotUpdatePublisher` bean exists, except when
`easygram.update.transport` is `KAFKA_CONSUMER` or `RABBIT_CONSUMER` — a consumer never
re-publishes the updates it consumes. A publish failure is logged at `ERROR` and processing
continues, unless `fail-on-publish-error: true`, in which case it is rethrown to the transport.

---

## Kafka Producer

Activate by setting `easygram.messaging.producer.type: KAFKA`:

```yaml
easygram:
  token: ${BOT_TOKEN}
  messaging:
    producer:
      type: KAFKA
    kafka:
      topic: easygram-updates
      create-if-absent: true
      partitions: 3
      replication-factor: 1

spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
      acks: all
      retries: 3
```

---

## RabbitMQ Producer

Activate by setting `easygram.messaging.producer.type: RABBIT`:

```yaml
easygram:
  token: ${BOT_TOKEN}
  messaging:
    producer:
      type: RABBIT
    rabbit:
      exchange: easygram-exchange
      routing-key: easygram-updates
      create-if-absent: true

spring:
  rabbitmq:
    host: ${RABBIT_HOST:localhost}
    port: 5672
    username: guest
    password: guest
```

---

## Kafka Consumer Transport

Activate by setting `easygram.update.transport: KAFKA_CONSUMER`. The consumer transport replaces
long polling — the bot does not poll Telegram itself.

```yaml
easygram:
  token: ${BOT_TOKEN}           # still required to send replies via Telegram API
  update:
    transport: KAFKA_CONSUMER
  messaging:
    kafka:
      topic: easygram-updates
      group-id: my-bot-group

spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    consumer:
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
```

Each record is processed on the listener thread. When processing throws — including a Telegram
429 or 5xx while sending the reply — the exception is rethrown and the offset is not committed,
so the container's error handler retries the record.

---

## RabbitMQ Consumer Transport

Activate by setting `easygram.update.transport: RABBIT_CONSUMER`:

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: RABBIT_CONSUMER
  messaging:
    rabbit:
      queue: easygram-updates
      exchange: easygram-exchange
      routing-key: easygram-updates

spring:
  rabbitmq:
    host: ${RABBIT_HOST:localhost}
```

Each message is processed on the listener thread. When processing throws, the message is
rejected **without requeue** (`AmqpRejectAndDontRequeueException`): it is dropped, or routed to a
dead-letter exchange if the queue has one — it never loops back into the queue. To keep failed
updates, give the queue a dead-letter exchange: a RabbitMQ policy, or your own `Queue` bean named
`rabbitConsumerQueue` (it replaces the default declaration) with an `x-dead-letter-exchange`
argument.

---

## Forward-Only Mode

By default, updates are both published to the broker **and** processed locally. Set
`forward-only: true` to skip local bot handlers entirely — useful for a dedicated
forwarding instance:

```yaml
easygram:
  messaging:
    forward-only: true       # publish ONLY, skip local handlers
    producer:
      type: KAFKA
```

---

## Custom Publisher

Implement your own publisher (SNS, SQS, Redis Pub/Sub, NATS, …) and register it as a `@Bean`:

```java
@Component
public class MyCustomPublisher implements BotUpdatePublisher {

    @Override
    public void publish(Update update) {
        // forward to any system
    }
}
```

Because `KafkaBotUpdatePublisher` and `RabbitBotUpdatePublisher` are both `@ConditionalOnMissingBean`,
your custom bean takes precedence automatically. A custom publisher needs no
`easygram.messaging.producer.type`: any `BotUpdatePublisher` bean activates
`BotUpdatePublishingFilter` (see `samples/linkedlist-bot`).

---

## See Also

- [spring-boot-starter/README.md](../spring-boot-starter/README.md) — one-stop dependency
- [samples/README.md](../samples/README.md) — producer and consumer examples

