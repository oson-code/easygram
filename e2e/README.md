# End-to-end environment

Runs every sample bot in Docker against a **mock Telegram Bot API**, with real Kafka, RabbitMQ and
Tempo, and checks each sample's behaviour from the Telegram side: the updates a user sends and
the Bot API calls the bot makes back.

```bash
e2e/run.sh                      # build everything, start, run all scenarios, tear down
e2e/run.sh --keep               # same, but leave the containers running
e2e/run.sh --no-build -- --only kafka,rabbit   # reuse built jars, run two groups
```

Requirements: JDK 17, Maven (`MVN=/path/to/mvn` if it is not on `PATH`), Docker with Compose v2,
Python 3 (standard library only). About 5 GB of free memory for the 15 containers.

`run.sh` options: `--no-build` (reuse the jars in `*/target`; images are still rebuilt from
them), `--keep` (leave the environment running; inspect it with
`docker compose -p easygram-e2e ps`). Everything after `--` goes to `tests/run_e2e.py`:
`--only <group,group>` (groups from the [topology](#topology)), `--skip-restart` (skip the
scenarios that restart a bot), `--mock <url>` (default `http://localhost:8081`, or `MOCK_URL`).
`E2E_PROJECT` sets the Compose project name (default `easygram-e2e`). When the environment does
not become healthy or a scenario fails, every container's log is saved to `e2e/target/logs/`.

With `--keep` (or after starting the environment yourself) the scenarios can be re-run directly:
`python3 e2e/tests/run_e2e.py --only webhook`.

## Layout

| Path | What it is |
|---|---|
| `telegram-mock-server/` | Spring Boot app that speaks the Bot API (`/bot{token}/{method}`) and a control API (`/mock/...`) for tests |
| `docker-compose.infra.yml` | Mock, Kafka (KRaft), RabbitMQ, Tempo — start it alone to run bots from the IDE |
| `docker-compose.yml` | Includes the infra and adds one container per sample, each pointed at the mock |
| `tests/mockclient.py` | Python client for the control API |
| `tests/run_e2e.py` | The scenarios; groups run in parallel, one bot token per group |
| `run.sh` | Build → start → test → collect logs on failure → tear down |

## Topology

| Group | Containers | Token | Covers |
|---|---|---|---|
| longpolling | longpolling-bot | `1001:…` | long polling, commands (`/start payload`, `/start@bot`), callbacks, edited messages, 4xx handling, bursts, backlog after restart |
| webhook | webhook-bot | `1002:…` | `setWebhook` + secret token, 401 on wrong/missing secret, 200 on malformed JSON, 413 on > 1 MiB, 429 → 500 → Telegram redelivery |
| chatstate | chatstate-bot | `1003:…` | chat-state wizard, state-scoped handlers, reply/remove keyboards, per-chat isolation |
| i18n | i18n-registration-bot | `1004:…` | en/ru/uz bundles and fallback, localized buttons, contact sharing, validation messages, actuator health + metrics |
| rabbit | longpolling-as-producer → RabbitMQ → rabbit-consumer-bot | `1005:…` | forward-only producer, RabbitMQ consumer, backlog while the consumer is down |
| kafka | webhook-as-producer → Kafka → kafka-consumer-bot | `1006:…` | webhook producer, Kafka consumer, 429 retry by the consumer, backlog while the consumer is down |
| linkedlist | linkedlist-bot | `1007:…` | custom in-memory `BotUpdatePublisher` + consumer |
| tracing | producer-bot → Kafka → tracing-bot | `1008:…` | standalone producer image, `core-observability` metrics, health indicator, `easygram.update` spans in Tempo |

The groups run in parallel; afterwards a cross-cutting check (`zz-all`) fails the run if any bot
called a Bot API method the mock does not know.

A producer and its consumer share one token, like two halves of one real bot. Bots reach the mock
through `EASYGRAM_TELEGRAMURL_SCHEMA/HOST/PORT` (all three are required). Webhook bots register
`https://<name>.e2e/webhook`; the mock rewrites that to the container's `http` port when delivering
(`MOCK_WEBHOOK_URLREWRITES`).

Host ports: mock `8081`, Kafka `29092`, RabbitMQ `5672`/`15672`, Tempo `3200`/`4318`,
i18n actuator `18084`, tracing actuator `18086`, linkedlist actuator `18087`.

## The Telegram mock

Bot API side — what the bots call:

- `getMe`, `getUpdates` (real long polling, with `offset` confirmation; 409 while a webhook is set),
  `setWebhook` (https only, secret-token charset checked, multipart or JSON), `deleteWebhook`,
  `getWebhookInfo`.
- `sendMessage` (validates `chat_id` and the 4096-character limit), `editMessageText`/`Caption`/
  `ReplyMarkup` ("message is not modified", "message to edit not found"), `answerCallbackQuery`,
  `setMyCommands`, `getChat`, any other `send*`.
- Unknown methods answer `true` and are flagged (`knownMethod: false`); the suite fails if any bot
  calls one.

Control side — what tests call (`/mock`):

| Endpoint | Purpose |
|---|---|
| `POST /bots/{token}/messages` | user message `{chatId, text, firstName, languageCode, contact, location, editMessageId, extra}` |
| `POST /bots/{token}/callbacks` | button press `{chatId, data, messageId, inline}` |
| `POST /bots/{token}/updates` | any raw update |
| `GET /bots/{token}/calls?method&chatId&since&count&waitMs` | recorded Bot API calls, long-polls until `count` match |
| `POST /bots/{token}/errors` | inject `{method, errorCode, description, retryAfter, times}` (`times: -1` = until cleared) |
| `DELETE /bots/{token}/errors` | clear injected errors |
| `GET /bots/{token}/webhook/deliveries` | webhook delivery attempts and their HTTP status |
| `POST /bots/{token}/webhook/send` | post a raw body to the bot's webhook with a chosen secret header |
| `GET /bots/{token}/chats/{chatId}/messages` | the chat as Telegram would show it |
| `GET /bots`, `GET /bots/{token}` | known bots and their state |
| `PUT /bots/{token}` | set the identity `getMe` returns |
| `DELETE /bots/{token}/history` | forget one bot's history |
| `POST /reset` | forget history (bots keep their identity and webhook) |
| `GET /health` | health check (used by the container healthcheck) |

`mvn -f e2e/telegram-mock-server/pom.xml test` checks the mock against the real telegrambots
client (`OkHttpTelegramClient`, `BotSession`, multipart `setWebhook`).
