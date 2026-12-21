# producer-bot

A Docker-ready Telegram bot that forwards every incoming update to **Kafka** or **RabbitMQ**.  
No code required — configure everything via Spring property names in your `.env` file.

Supports all four deployment combinations:

| Update source | Broker |
|---|---|
| Long-polling *(default)* | Kafka *(default)* |
| Long-polling | RabbitMQ |
| Webhook | Kafka |
| Webhook | RabbitMQ |

---

## Quick start

### 1. Prepare your `.env`

```bash
cp .env.example .env
# Edit .env and set your bot token:
# easygram.token=<your_token>
```

### 2. Run — Long-polling → Kafka (default)

```bash
docker compose -f docker-compose.kafka.yml up --build
```

Kafka UI is available at **http://localhost:8090**.

### 3. Run — Long-polling → RabbitMQ

```bash
docker compose -f docker-compose.rabbit.yml up --build
```

RabbitMQ Management UI is available at **http://localhost:15672** (`rabbit` / `rabbit`).

### 4. Run — Webhook → Kafka

Add to `.env`:
```
easygram.update.transport=WEBHOOK
easygram.update.webhook.url=https://your-domain.com/webhook
```

Then:
```bash
docker compose -f docker-compose.kafka.yml up --build
```

Port `8080` is exposed for the webhook endpoint.

### 5. Run — Webhook → RabbitMQ

Add to `.env`:
```
easygram.update.transport=WEBHOOK
easygram.update.webhook.url=https://your-domain.com/webhook
easygram.messaging.producer.type=RABBIT
```

Then:
```bash
docker compose -f docker-compose.rabbit.yml up --build
```

---

## Property reference

All properties are Spring Boot property names — set them directly in `.env` or as container
environment variables. See `.env.example` for the complete list with defaults.

> The compose files pass `.env` through `env_file`, but the `bot` service also sets some
> properties in its `environment:` block (`forward-only`, `producer.type`, the Kafka topic or
> RabbitMQ exchange/queue/routing key, `create-if-absent`, and the broker connection). Compose
> gives `environment:` precedence over `env_file`, so change those in the compose file, not in
> `.env`.

| Property | Default | Description |
|---|---|---|
| `easygram.token` | *(required)* | Bot token from @BotFather |
| `easygram.update.transport` | `LONG_POLLING` | `LONG_POLLING` or `WEBHOOK` |
| `easygram.update.webhook.url` | *(required for WEBHOOK)* | Public HTTPS URL |
| `easygram.update.webhook.path` | `/webhook` | Local endpoint path |
| `easygram.update.webhook.secret-token` | — | Optional shared secret Telegram sends in the `X-Telegram-Bot-Api-Secret-Token` header |
| `easygram.messaging.producer.type` | `KAFKA` | `KAFKA` or `RABBIT` |
| `easygram.messaging.forward-only` | `true` | Skip local handlers after publish |
| `easygram.messaging.fail-on-publish-error` | `false` | Rethrow broker publish failures instead of logging them |
| `easygram.messaging.kafka.topic` | `easygram-updates` | Kafka topic name |
| `easygram.messaging.kafka.create-if-absent` | `true` | Auto-create topic |
| `easygram.messaging.kafka.partitions` | `1` | Partitions when auto-creating |
| `easygram.messaging.kafka.replication-factor` | `1` | Replication factor when auto-creating |
| `spring.kafka.bootstrap-servers` | `kafka:9092` | Kafka bootstrap servers |
| `easygram.messaging.rabbit.exchange` | `easygram-exchange` | RabbitMQ exchange |
| `easygram.messaging.rabbit.queue` | `easygram-updates` | RabbitMQ queue |
| `easygram.messaging.rabbit.routing-key` | `easygram.updates` | Routing key |
| `easygram.messaging.rabbit.create-if-absent` | `true` | Auto-create exchange, queue and binding |
| `spring.rabbitmq.host` | `rabbitmq` | RabbitMQ hostname |
| `spring.rabbitmq.port` | `5672` | RabbitMQ port |
| `spring.rabbitmq.username` | `rabbit` | RabbitMQ username |
| `spring.rabbitmq.password` | `rabbit` | RabbitMQ password |

---

## Build manually

The image builds the project with Maven inside Docker, resolving Easygram `0.1.0` from Maven
Central — no local library build is needed.

```bash
# Build the Docker image (from samples/producer-bot)
docker build -t easygram-producer-bot .

# Run against an existing Kafka
docker run --rm \
  -e "easygram.token=<token>" \
  -e "easygram.messaging.producer.type=KAFKA" \
  -e "spring.kafka.bootstrap-servers=my-kafka:9092" \
  easygram-producer-bot

# Run against an existing RabbitMQ
docker run --rm \
  -e "easygram.token=<token>" \
  -e "easygram.messaging.producer.type=RABBIT" \
  -e "spring.rabbitmq.host=my-rabbit" \
  easygram-producer-bot
```

---

## How it works

1. The bot starts the configured transport (long-polling or webhook).
2. Every incoming Telegram `Update` passes through `BotUpdatePublishingFilter`.
3. Because `easygram.messaging.forward-only=true`, the update is serialised to JSON
   and published to the broker **without** running any local handler.
4. A downstream consumer bot (see `kafka-consumer-bot` / `rabbit-consumer-bot` samples)
   deserialises the update and dispatches it to `@BotController` handlers.
