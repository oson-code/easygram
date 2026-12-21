---
id: kafka-producer-bot
title: Kafka Producer Bot Example
description: Configure an Easygram producer bot to forward Telegram updates to Apache Kafka — spring-kafka setup, topic auto-creation, consumer group pairing, and Docker Compose example.
keywords: [telegram bot kafka producer, spring boot telegram kafka, easygram kafka example, forward telegram updates kafka, spring kafka telegram bot]
---

# Kafka Producer Bot Example

A long-polling bot that forwards every incoming Telegram update to Apache Kafka. With
`forward-only: true`, local handlers are never called — the bot acts as a pure ingest
gateway. A downstream Kafka consumer service handles the actual processing.

**Full source:** [`samples/longpolling-as-producer`](https://github.com/oson-code/easygram/tree/main/samples/longpolling-as-producer)

:::note The sample publishes to RabbitMQ
The sample's `application.yml` sets `producer.type: RABBIT`, and its `docker-compose.yml` starts
RabbitMQ. To follow this page with Kafka, set `type: KAFKA` and start a Kafka broker on
`localhost:9092` — for example with the compose file of `samples/webhook-as-producer`, which
publishes to Kafka. The sample declares both `spring-kafka` and `spring-boot-starter-amqp`.
:::

## Architecture

```
Telegram
  ↓ long-polling
BotContextSetterFilter
  ↓
BotUpdatePublishingFilter → Kafka topic "easygram-updates"
  ↓ (forward-only: true)
  STOP — local @BotController handlers never run
```

## Use Cases

- **Audit / analytics** — persist every update to a data warehouse via Kafka Connect
- **Fan-out** — multiple consumer groups each process the same update stream differently
- **Decoupling** — scale the Telegram gateway and processing service independently
- **Event sourcing** — Kafka as the source of truth for all bot interactions

## Project Setup

### Maven

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>

<!-- Required: spring-kafka is optional in messaging-api -->
<dependency>
    <groupId>org.springframework.kafka</groupId>
    <artifactId>spring-kafka</artifactId>
</dependency>
```

Without `spring-kafka` on the classpath no publisher is created, and the application logs a
warning at startup that updates are not forwarded to any broker.

### application.yml

```yaml
easygram:
  token: "${BOT_TOKEN}"
  # transport: LONG_POLLING is the default

  messaging:
    # true  → forward ONLY to broker; local @BotController handlers are skipped
    # false → forward to broker AND run local handlers
    forward-only: true

    producer:
      type: KAFKA

    kafka:
      topic: easygram-updates
      create-if-absent: true  # Auto-create topic on startup
      partitions: 1
      replication-factor: 1

spring:
  application:
    name: longpolling-as-producer

  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    producer:
      key-serializer:   org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
      acks: all
      retries: 3

logging:
  level:
    uz.osoncode: DEBUG
    org.springframework.kafka: WARN
```

## Application Class

```java
package uz.example.producer.longpolling;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Pure long-polling producer bot.
 * All infrastructure uses framework defaults — no overrides needed.
 * Updates are forwarded to Kafka; local handlers are never called when forward-only=true.
 */
@SpringBootApplication
public class LongpollingProducerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LongpollingProducerApplication.class, args);
    }
}
```

## Optional Local Controller

You can keep a `@BotController` even in `forward-only: true` mode. It will be available when
you switch to `forward-only: false` for hybrid operation:

```java
@BotController
public class EchoBotController {

    @BotCommand("/start")
    public String onStart(User user) {
        return "Hello, " + user.getFirstName()
               + "! Updates are being forwarded to the message broker.";
    }

    @BotTextDefault
    public String onText(@BotTextValue String text) {
        return "Forwarded to broker: " + text;
    }

    @BotDefaultHandler
    public SendMessage onUnknown(BotRequest request) {
        return SendMessage.builder()
                .chatId(request.getChat().getId())
                .text("Update forwarded to broker.")
                .build();
    }
}
```

:::note
With `forward-only: true` these handlers are never invoked. Set `forward-only: false` to run
both the broker publish **and** the local handlers simultaneously.
:::

## Kafka Message Format

Each update is serialized as a JSON string using the configured `ObjectMapper`:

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

**Kafka message key**: `update_id` as a string. Every update has a different key, so with more than
one partition the default partitioner spreads the updates of one chat across partitions, and
consumers may process them out of order.

## Downstream Consumer

Use the consumer transport to process updates through the full bot pipeline
in a separate application:

```yaml
# consumer/application.yml
easygram:
  token: "${BOT_TOKEN}"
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

See the [Kafka Consumer Guide](../transports/kafka-consumer-guide) for full configuration.

## RabbitMQ Variant

Switch to RabbitMQ by adding `spring-boot-starter-amqp` to the dependencies and changing the
producer type:

```yaml
easygram:
  messaging:
    producer:
      type: RABBIT    # was: KAFKA
    rabbit:
      exchange:     easygram-exchange
      routing-key:  easygram.updates
      queue:        easygram-updates
      create-if-absent: true

spring:
  rabbitmq:
    host:     ${RABBITMQ_HOST:localhost}
    port:     5672
    username: ${RABBITMQ_USER:guest}
    password: ${RABBITMQ_PASS:guest}
```

## Running with Docker Compose

The `samples/producer-bot` module provides ready-to-use compose files with Apache Kafka in KRaft
mode (no ZooKeeper). For a minimal custom setup:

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

  bot:
    image: my-kafka-producer-bot:latest
    depends_on:
      kafka:
        condition: service_healthy
    environment:
      easygram.token: "${BOT_TOKEN}"
      easygram.messaging.forward-only: "true"
      easygram.messaging.producer.type: KAFKA
      easygram.messaging.kafka.topic: easygram-updates
      spring.kafka.bootstrap-servers: kafka:9092
```

See [Docker Producer Bot](./producer-bot) for the full production-ready module.

## Error Handling

- The publisher hands each record to `KafkaTemplate.send()` without waiting for the broker's
  acknowledgement. If Kafka is unavailable and the producer's retries are exhausted, Spring Kafka
  logs the failure and the update is dropped. The long-polling offset still advances — the update
  is not retried.
- An exception thrown by the publish call itself is logged at `ERROR` and processing continues.
  With `easygram.messaging.fail-on-publish-error: true` it is rethrown instead, so it reaches your
  `@BotExceptionHandler` methods; with the webhook transport an unhandled failure answers
  HTTP 500 and Telegram redelivers the update.
- Tune the producer's durability with the standard Spring Kafka properties:

```yaml
spring:
  kafka:
    producer:
      acks: all
      retries: 5
```

---

See also:
- [Broker Publishing](../advanced/broker-publishing) — full configuration reference
- [Kafka Consumer Guide](../transports/kafka-consumer-guide) — consuming updates
- [Echo Bot Example](./echo-bot) — local processing without a broker
