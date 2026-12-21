---
id: broker-publishing
title: Broker Publishing
description: Publish Telegram bot updates to Apache Kafka or RabbitMQ using Easygram's messaging API — BotUpdatePublisher, producer configuration, forward-only mode, and multi-transport setup.
keywords: [telegram bot kafka rabbitmq, spring boot telegram message broker, BotUpdatePublisher, easygram messaging, forward telegram updates broker]
---

# Broker Publishing

Easygram can forward every incoming Telegram update to a message broker (Apache Kafka or
RabbitMQ) before — or instead of — running local handlers. This enables event-driven
architectures where multiple downstream services consume the same Telegram updates.

## Architecture

```
Telegram
  ↓ transport (long-polling or webhook)
BotMdcFilter           ← sets MDC: bot.update.id, bot.transport
BotContextSetterFilter ← extracts Chat + User
BotObservabilityFilter ← core-observability (optional)
BotApiMethodsSenderFilter ← sends queued replies after the rest of the chain
  ↓
BotUpdatePublishingFilter ← messaging-api, order BotFilterOrder.PUBLISHING (Integer.MIN_VALUE + 1000)
   KafkaBotUpdatePublisher  (messaging-api, requires spring-kafka)
   RabbitBotUpdatePublisher (messaging-api, requires spring-amqp)
  ↓
  forward-only: true → STOP (local handlers skipped)
  forward-only: false → continue to BotDispatcher
```

## Dependencies

`spring-boot-starter` includes `messaging-api` automatically. For targeted setups:

```xml
<!-- All broker functionality: Kafka + RabbitMQ publishing and consuming -->
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>messaging-api</artifactId>
    <version>0.1.0</version>
</dependency>

<!-- Required for Kafka: spring-kafka is optional in messaging-api -->
<dependency>
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka</artifactId>
</dependency>

<!-- Required for RabbitMQ: spring-amqp is optional in messaging-api -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

Publishing is switched on by `easygram.messaging.producer.type` (`KAFKA` or `RABBIT`),
independently of how the bot receives updates (`easygram.update.transport`, `LONG_POLLING`
by default, or `WEBHOOK`).

## Kafka Producer Configuration

```yaml
easygram:
  token: ${BOT_TOKEN}
  messaging:
    forward-only: true    # Skip local handlers; updates go to Kafka only
    producer:
      type: KAFKA
    kafka:
      topic: easygram-updates
      create-if-absent: true
      partitions: 1
      replication-factor: 1

spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
```

## RabbitMQ Producer Configuration

```yaml
easygram:
  token: ${BOT_TOKEN}
  messaging:
    forward-only: true
    producer:
      type: RABBIT
    rabbit:
      exchange: easygram-exchange
      routing-key: easygram.updates
      queue: easygram-updates
      create-if-absent: true

spring:
  rabbitmq:
    host: ${RABBITMQ_HOST:localhost}
    port: ${RABBITMQ_PORT:5672}
    username: ${RABBITMQ_USER:guest}
    password: ${RABBITMQ_PASS:guest}
```

## forward-only Mode

| `forward-only` | Effect |
|---|---|
| `true` | Updates are published to the broker. The `BotDispatcher` (and all local `@BotController` handlers) is **never called**. The bot acts as a pure ingest gateway. |
| `false` | Updates are published to the broker **and** the local handler pipeline also runs. Useful for hybrid setups (quick local reply + broker for analytics). |

**Pure ingest gateway** — all processing in downstream services:
```yaml
easygram:
  messaging:
    forward-only: true
```

**Hybrid** — local quick-reply + broker for analytics / audit:
```yaml
easygram:
  messaging:
    forward-only: false
```

## Property Reference

| Property | Default | Description |
|---|---|---|
| `easygram.messaging.producer.type` | — | `KAFKA` or `RABBIT`. Activates the matching built-in publisher. |
| `easygram.messaging.forward-only` | `false` | `true` = publish only, skip local handlers. |
| `easygram.messaging.fail-on-publish-error` | `false` | `true` = rethrow a publish failure so the transport sees it; `false` = log it at ERROR and continue. |
| `easygram.messaging.kafka.topic` | `easygram-updates` | Topic to publish to / consume from. |
| `easygram.messaging.kafka.group-id` | `easygram-bot` | Consumer group (consumer transport only). |
| `easygram.messaging.kafka.create-if-absent` | `true` | Declare the topic on startup (`NewTopic`). |
| `easygram.messaging.kafka.partitions` | `1` | Partitions of the auto-created topic. |
| `easygram.messaging.kafka.replication-factor` | `1` | Replication factor of the auto-created topic. A value below 2 logs a warning when the Kafka publisher is created. |
| `easygram.messaging.rabbit.exchange` | `easygram-exchange` | Topic exchange to publish to / bind the queue to. |
| `easygram.messaging.rabbit.queue` | `easygram-updates` | Queue declared and bound to the exchange. |
| `easygram.messaging.rabbit.routing-key` | `easygram.updates` | Routing key for publishing and for the binding. |
| `easygram.messaging.rabbit.create-if-absent` | `true` | Declare the exchange, queue and binding on startup. |

## Message Format

Updates are serialized as JSON using the configured `ObjectMapper`. Example Kafka message:

```json
{
  "update_id": 123456789,
  "message": {
    "message_id": 42,
    "from": { "id": 12345, "first_name": "Alice", "language_code": "en" },
    "chat": { "id": 12345, "type": "private" },
    "date": 1718000000,
    "text": "/start"
  }
}
```

- **Kafka key**: `update_id` as a string
- **RabbitMQ routing key**: configured via `rabbit.routing-key`; the AMQP message id is the
  `update_id` and the content type is `application/json`

## Custom BotUpdatePublisher

To publish to a different broker (Google Pub/Sub, Amazon SNS, NATS, etc.), implement
`BotUpdatePublisher`:

```java
package uz.osoncode.easygram.messaging;

public interface BotUpdatePublisher {
    void publish(Update update);
}
```

Register as a bean:

```java
@Bean
public BotUpdatePublisher pubSubPublisher(PubSubTemplate pubSub,
                                          ObjectMapper objectMapper) {
    return update -> {
        try {
            String json = objectMapper.writeValueAsString(update);
            pubSub.publish("easygram-updates", json).get();
        } catch (Exception e) {
            throw new IllegalStateException("Pub/Sub publish failed for update " + update.getUpdateId(), e);
        }
    };
}
```

A `BotUpdatePublisher` bean on its own is enough to activate `BotUpdatePublishingFilter` — no
`producer.type` is needed. The built-in Kafka/RabbitMQ publishers are
`@ConditionalOnMissingBean(BotUpdatePublisher.class)`, so a custom publisher also replaces them.
The filter is not registered when `easygram.update.transport` is `KAFKA_CONSUMER` or
`RABBIT_CONSUMER` (re-publishing consumed updates would loop); declare your own
`BotUpdatePublishingFilter` bean to override this.

## Factory Provider SPI

Use the factory provider SPI to inject a fully configured Kafka or RabbitMQ client factory,
replacing the Spring Boot auto-configured defaults. This is useful when you need custom SSL,
SASL, a separate cluster, or specific serializer configuration.

All providers are `@ConditionalOnMissingBean` — declare only the ones you need. Besides the
three factory providers below, `EasygramKafkaTemplateProvider`
(`KafkaTemplate<String, String> provide()`) and `EasygramRabbitTemplateProvider`
(`RabbitTemplate provide()`) let you replace the template the built-in publishers send with;
by default it is built from the factory provider, so customising the factory is usually enough.

### `EasygramKafkaProducerFactoryProvider`

Replaces the `ProducerFactory` used to build the internal Kafka template:

```java
@Bean
public EasygramKafkaProducerFactoryProvider easygramKafkaProducerFactoryProvider() {
    return () -> {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "kafka-cluster:9093");
        props.put(ProducerConfig.SECURITY_PROTOCOL_CONFIG, "SASL_SSL");
        // ... additional SASL / SSL settings
        return new DefaultKafkaProducerFactory<>(props,
            new StringSerializer(), new StringSerializer());
    };
}
```

### `EasygramKafkaConsumerFactoryProvider`

Replaces the `ConsumerFactory` used to build the Kafka listener container:

```java
@Bean
public EasygramKafkaConsumerFactoryProvider easygramKafkaConsumerFactoryProvider() {
    return () -> {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, "kafka-cluster:9093");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        // the group id is set on the listener container from easygram.messaging.kafka.group-id
        return new DefaultKafkaConsumerFactory<>(props); // provide() returns ConsumerFactory<Object, Object>
    };
}
```

### `EasygramRabbitConnectionFactoryProvider`

Replaces the RabbitMQ `ConnectionFactory` for both publishing and consuming:

```java
@Bean
public EasygramRabbitConnectionFactoryProvider easygramRabbitConnectionFactoryProvider() {
    return () -> {
        CachingConnectionFactory factory = new CachingConnectionFactory("rabbit-cluster");
        factory.setVirtualHost("/my-vhost");
        factory.setUsername("bot-user");
        factory.setPassword("secret");
        return factory;
    };
}
```

*Since 0.0.6*

## Consuming Updates from the Broker

Use the consumer transport to process updates through the full bot pipeline. A consumer bot
does **not** poll Telegram directly — it reads from the broker topic/queue. The consumer is
selected with `easygram.update.transport` (`KAFKA_CONSUMER` or `RABBIT_CONSUMER`):

```yaml
# Consumer application.yml (Kafka)
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: KAFKA_CONSUMER
  messaging:
    kafka:
      topic: easygram-updates
      group-id: my-bot-consumer-group

spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
```

```yaml
# Consumer application.yml (RabbitMQ)
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: RABBIT_CONSUMER
  messaging:
    rabbit:
      exchange: easygram-exchange
      queue: easygram-updates

spring:
  rabbitmq:
    host: ${RABBITMQ_HOST:localhost}
```

See the [Kafka Consumer Guide](../transports/kafka-consumer-guide) and
[RabbitMQ Consumer Guide](../transports/rabbitmq-consumer-guide) for complete configuration.

## Error Handling

- **Publish failures**: `BotUpdatePublishingFilter` logs a failed `publish()` at ERROR and
  continues. Set `easygram.messaging.fail-on-publish-error: true` to rethrow it instead, so the
  transport (long-polling / webhook) sees the failure.
- **Kafka**: `KafkaTemplate.send()` is asynchronous and its result is not awaited, so broker-side
  send failures happen after the filter has returned and are not seen by
  `fail-on-publish-error`. The producer retries according to `spring.kafka.producer.retries`
  (the default producer factory is Spring Boot's); on exhaustion the update is dropped.
- **RabbitMQ**: the send is synchronous, so connection failures reach the filter. The publisher
  uses its own `RabbitTemplate` built from the connection factory, so Spring Boot's
  `spring.rabbitmq.template.*` settings (including `retry`) do not apply to it — supply an
  `EasygramRabbitTemplateProvider` to configure retries.
- **Consumers**: a failed Kafka message is rethrown so the listener container's error handler
  (retry, dead-letter topic) applies; a failed RabbitMQ message is rejected without requeue (routed to
  the queue's Dead-Letter Exchange if it has one).

:::warning
The built-in publishers do not wait for a broker acknowledgement. Configure a Dead-Letter
Topic/Queue and broker-side guarantees for workloads where update loss is unacceptable.
:::

## Full Example

See [Kafka Producer Bot Example](../examples/kafka-producer-bot) for a complete runnable sample.

---

See also:
- [Kafka Consumer Guide](../transports/kafka-consumer-guide)
- [RabbitMQ Consumer Guide](../transports/rabbitmq-consumer-guide)
- [Kafka Producer Bot Example](../examples/kafka-producer-bot)
