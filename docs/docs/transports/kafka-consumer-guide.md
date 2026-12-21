---
id: kafka-consumer-guide
title: Kafka Consumer Transport
description: Run a Kafka consumer bot with Easygram — configure easygram.update.transport=KAFKA_CONSUMER, topic, group-id, bootstrap-servers, and Docker Compose with KRaft.
keywords: [telegram bot kafka consumer, easygram kafka consumer, spring boot telegram kafka transport, kafka consumer telegram bot java, easygram update.transport kafka_consumer]
---

# Kafka Consumer Transport

The Kafka consumer transport lets your bot receive Telegram updates from an Apache Kafka topic instead of polling Telegram directly. A separate **producer bot** publishes updates to the topic; this bot only processes them.

This pattern decouples your processing logic from Telegram's API, enables horizontal scaling (multiple consumer instances on the same consumer group), and integrates naturally with event-driven architectures.

**Full source:** [`samples/kafka-consumer-bot`](https://github.com/oson-code/easygram/tree/main/samples/kafka-consumer-bot) — run it together with [`samples/webhook-as-producer`](https://github.com/oson-code/easygram/tree/main/samples/webhook-as-producer), which publishes to Kafka.

## Architecture

```
Telegram API
    ↓  (long-polling or webhook)
Producer Bot  →  [Kafka Topic: easygram-updates]
                            ↓
          ┌─────────────────┼─────────────────┐
    Consumer Bot #1   Consumer Bot #2   Consumer Bot #3
    (same group — Kafka distributes partitions)
```

## Add Dependencies

`messaging-api` handles both Kafka producer and consumer functionality, but `spring-kafka` is **optional** in `messaging-api` to avoid unwanted broker connections. Declare it explicitly:

```xml
<!-- Easygram starter (already includes messaging-api) -->
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>

<!-- Required: spring-kafka is marked optional in messaging-api -->
<dependency>
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka</artifactId>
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
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka</artifactId>
</dependency>
```

## Configuration

**application.yml:**
```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: KAFKA_CONSUMER
  messaging:
    kafka:
      topic: easygram-updates
      group-id: my-bot-group
      create-if-absent: true
      partitions: 1
      replication-factor: 1

spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    consumer:
      # A new consumer group starts at the end of the topic by default ("latest") and skips
      # updates published before its first start. The sample reads from the beginning instead.
      auto-offset-reset: earliest
```

:::info Consumer transport
When `easygram.update.transport=KAFKA_CONSUMER`, the bot receives updates from Kafka — not from
Telegram directly. Long-polling and webhook transports are not started. The bot still calls
`getMe` at startup and sends its replies straight to the Telegram Bot API, so it needs the same
token as the producer. If `spring-kafka` is missing, startup fails because no consumer bot bean
can be created.
:::

## Configuration Reference

### `easygram.update.*`

| Property | Required | Default | Description |
|---|---|---|---|
| `easygram.update.transport` | **Yes** | — | Must be `KAFKA_CONSUMER` |

### `easygram.messaging.kafka.*`

| Property | Required | Default | Description |
|---|---|---|---|
| `easygram.messaging.kafka.topic` | No | `easygram-updates` | Kafka topic to consume updates from |
| `easygram.messaging.kafka.group-id` | No | `easygram-bot` | Kafka consumer group ID |
| `easygram.messaging.kafka.create-if-absent` | No | `true` | Auto-create topic if it does not exist |
| `easygram.messaging.kafka.partitions` | No | `1` | Partitions for auto-created topic |
| `easygram.messaging.kafka.replication-factor` | No | `1` | Replication factor for auto-created topic |

### Standard Spring Kafka properties

| Property | Required | Default | Description |
|---|---|---|---|
| `spring.kafka.bootstrap-servers` | No | `localhost:9092` | Kafka broker address(es) |
| `spring.kafka.consumer.auto-offset-reset` | No | `latest` | Where a new consumer group starts reading |

The record value is read as a string, so keep Spring Boot's default `StringDeserializer` for
keys and values. The listener container is created by Easygram (bean `botKafkaListenerContainer`),
so the `spring.kafka.listener.*` properties, which configure Spring Boot's own container factory,
do not apply to it.

## Message Format

The producer serialises each `Update` as JSON with the Bot API's snake_case field names, and uses
`update_id` as the record key. The consumer expects the same format:

```json
{
  "update_id": 123456789,
  "message": {
    "message_id": 42,
    "date": 1700000000,
    "chat": { "id": 987654321, "type": "private" },
    "from": { "id": 111222333, "first_name": "Alice", "is_bot": false },
    "text": "Hello bot"
  }
}
```

## Error Handling

`KafkaBotUpdateListener` logs a record that fails — malformed JSON, or an exception that no
`@BotExceptionHandler` handled — and rethrows the exception to the listener container. The
container then applies its error handler: Spring Kafka's default `DefaultErrorHandler` redelivers
the record up to 9 more times without delay and then logs it and moves on. Each redelivery runs
your handlers again, so replies they already sent may be sent again. To change this (back-off,
dead-letter topic), declare your own `ConcurrentMessageListenerContainer` bean named
`botKafkaListenerContainer`.

## Example Bot

```java
@SpringBootApplication
public class KafkaConsumerBotApp {
    public static void main(String[] args) {
        SpringApplication.run(KafkaConsumerBotApp.class, args);
    }
}

@BotController
public class KafkaConsumerBot {

    @BotCommand("/start")
    public String onStart(User user) {
        return "Hello " + user.getFirstName() + " — update received from Kafka!";
    }

    @BotDefaultHandler
    public String onAny(@BotTextValue String text) {
        return "Processed via Kafka: " + text;
    }
}
```

## Docker Deployment

The following `docker-compose.yml` uses **Apache Kafka in KRaft mode** (no ZooKeeper required); the
broker is reachable inside the compose network as `kafka:9092`:

```yaml
services:
  kafka:
    image: apache/kafka:3.9.1
    environment:
      KAFKA_NODE_ID: "1"
      KAFKA_PROCESS_ROLES: broker,controller
      KAFKA_CONTROLLER_QUORUM_VOTERS: 1@kafka:9093
      KAFKA_LISTENERS: PLAINTEXT://:9092,CONTROLLER://:9093
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:9092
      KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: PLAINTEXT:PLAINTEXT,CONTROLLER:PLAINTEXT
      KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
      KAFKA_INTER_BROKER_LISTENER_NAME: PLAINTEXT
      # Single broker: internal topics must use replication factor 1.
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
    healthcheck:
      test: ["CMD-SHELL", "/opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server localhost:9092 > /dev/null 2>&1"]
      interval: 10s
      timeout: 5s
      retries: 10

  kafka-ui:
    image: provectuslabs/kafka-ui:latest
    ports:
      - "8090:8080"
    environment:
      KAFKA_CLUSTERS_0_NAME: local
      KAFKA_CLUSTERS_0_BOOTSTRAPSERVERS: kafka:9092
    depends_on:
      kafka:
        condition: service_healthy

  bot:
    build: .
    environment:
      easygram.token: ${BOT_TOKEN}
      easygram.update.transport: KAFKA_CONSUMER
      easygram.messaging.kafka.topic: easygram-updates
      easygram.messaging.kafka.group-id: my-bot-group
      spring.kafka.bootstrap-servers: kafka:9092
    depends_on:
      kafka:
        condition: service_healthy
    restart: unless-stopped
```

**Run:**
```bash
BOT_TOKEN="your_token" docker compose up
```

Open Kafka UI at [http://localhost:8090](http://localhost:8090) to inspect topics and messages.

## Horizontal Scaling

All instances with the same `group-id` share a consumer group. Kafka distributes topic partitions across them — each update is processed by exactly one instance:

```bash
# Three instances, same group — partitions distributed among them
easygram.messaging.kafka.group-id=my-bot-group

# A second group processes every update independently (e.g., for analytics)
easygram.messaging.kafka.group-id=analytics-group
```

```yaml
easygram:
  messaging:
    kafka:
      topic: easygram-updates
      partitions: 3            # supports up to 3 concurrent consumer instances
      create-if-absent: true
```

`create-if-absent` creates the topic only when it does not exist yet; an existing topic keeps its
partition count.

:::caution Ordering and chat state
Records are keyed by `update_id`, so with several partitions the updates of one chat are spread
across partitions and can be processed out of order, by different instances. The default
`InMemoryBotChatStateService` is also local to each instance. For multi-step flows across
instances, provide a shared `BotChatStateService`, and keep the topic at one partition if a chat's
updates must be processed in order.
:::

## Use Cases

| Use case | Pattern |
|---|---|
| Decoupled microservices | Producer bot forwards; multiple consumer bots handle specific domains |
| Event replay | Consumer reads from earliest offset to re-process historical updates |
| Analytics pipeline | Second consumer group reads all updates for logging/analytics |
| Horizontal scaling | Multiple consumer instances in same group share the load |

---

Next: Learn about [RabbitMQ Consumer Transport](rabbitmq-consumer-guide).

