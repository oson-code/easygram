# webhook

> Webhook transport for the Easygram framework.
> Registers a Spring MVC endpoint and receives updates pushed by Telegram over HTTPS.

## Maven Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>webhook</artifactId>
    <version>0.1.0</version>
</dependency>
```

> The module brings `spring-boot-starter-web` (embedded Tomcat) transitively. Telegram needs a
> public HTTPS URL that reaches it.

## What It Does

The `webhook` module autoconfigures a Spring MVC controller that listens at a configurable path for incoming `Update` POSTs from Telegram. On startup it registers the webhook URL with Telegram (and optionally validates requests via a secret token). Each received `Update` is dispatched into the bot's filter and handler pipeline.

## How It Works

1. **Startup:** `WebhookBot.afterPropertiesSet()` calls `getMe`, runs the `BotStartTrigger` beans, then calls Telegram's `setWebhook` method, registering `webhook.url` (plus `drop-pending-updates`, `max-connections` and — when not blank — `secret-token`) as the endpoint Telegram should call for every new update
2. **Receiving updates:** Telegram POSTs a JSON `Update` to `webhook.path` (default `/webhook`). `WebhookController` checks the secret token and the body size before reading the body, deserializes it with the configured `ObjectMapper` and runs the handler pipeline on the request thread, so the response is sent after the update has been processed:

   | Response | When |
   |---|---|
   | `200 OK` | Update processed — or the body is not valid JSON (logged and dropped, so Telegram does not retry) |
   | `401 Unauthorized` | A secret token is configured and the `X-Telegram-Bot-Api-Secret-Token` header is missing or wrong (compared in constant time) |
   | `413 Payload Too Large` | Body larger than `max-body-bytes` — rejected from `Content-Length` up front, otherwise while streaming (at most `max-body-bytes + 1` bytes are buffered) |
   | `500 Internal Server Error` | The pipeline threw an exception no `@BotExceptionHandler` handled (e.g. a Telegram 429/5xx while sending the reply) — Telegram redelivers the update |

3. **Shutdown:** If `unregister-on-shutdown: true`, `WebhookBot` calls `deleteWebhook` on graceful shutdown, so Telegram stops sending updates to this URL

## Security: Why `secret-token` Is Important

Without a secret token, any party who guesses your webhook URL can send arbitrary JSON payloads to your bot. The `secret-token` option instructs Telegram to include an `X-Telegram-Bot-Api-Secret-Token` header on every request it sends. The framework validates this header and rejects requests that don't match, ensuring only Telegram can trigger your bot.

```yaml
easygram:
  update:
    webhook:
      secret-token: ${WEBHOOK_SECRET}   # generate a long random string
```

Use a cryptographically random value (e.g. `openssl rand -hex 32`) and store it as an environment variable or secret.
Telegram accepts 1–256 characters from `A-Z`, `a-z`, `0-9`, `_` and `-`.

Without a secret token the bot logs a warning at startup. Set `require-secret-token: true` to
make a blank token a startup error instead — useful in production profiles. A blank
`secret-token` counts as not configured: it is not sent to `setWebhook` and requests are not
checked.

## HTTPS Requirement

Telegram requires that webhook URLs use HTTPS with a valid TLS certificate. Options:

- **Public domain with a CA certificate** — standard production setup
- **Self-signed certificate** — supported by Telegram if you upload the certificate via the `certificate` parameter of `setWebhook`; `WebhookBot` does not send one, so register the webhook yourself in that case
- **Reverse proxy** — run Spring Boot on HTTP internally, terminate TLS at nginx/Caddy/AWS ALB
- **Local development** — use [ngrok](https://ngrok.com/) or [localtunnel](https://localtunnel.me/) to expose your local server (see example below)

## Local Development with ngrok

```bash
# Start your bot locally on port 8080
./mvnw spring-boot:run

# In another terminal, expose it via ngrok
ngrok http 8080
```

Set the forwarding URL as your webhook URL:

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: WEBHOOK
    webhook:
      url: https://abc123.ngrok.io/webhook
      path: /webhook
```

> ngrok generates a new URL on each restart — update `webhook.url` accordingly or use a paid ngrok plan with a fixed subdomain.

## Minimal Configuration

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: WEBHOOK
    webhook:
      url: https://bot.example.com/webhook
```

## All Properties

| Property | Required | Default | Description |
|---|---|---|---|
| `easygram.token` | ✅ | — | Bot token (shared across transports) |
| `easygram.update.webhook.url` | ✅ | — | Public HTTPS URL Telegram calls (must start with `https://`) |
| `easygram.update.webhook.path` | ❌ | `/webhook` | Local request path Spring MVC listens on |
| `easygram.update.webhook.secret-token` | ❌ | — | Header validation secret (strongly recommended) |
| `easygram.update.webhook.require-secret-token` | ❌ | `false` | Fail startup when `secret-token` is blank |
| `easygram.update.webhook.max-body-bytes` | ❌ | `1048576` (1 MiB) | Larger request bodies are rejected with `413` |
| `easygram.update.webhook.max-connections` | ❌ | `40` | 1–100 simultaneous connections, sent to `setWebhook` |
| `easygram.update.webhook.drop-pending-updates` | ❌ | `false` | Drop queued updates on registration |
| `easygram.update.webhook.unregister-on-shutdown` | ❌ | `false` | Delete webhook on shutdown |

### Full Example

```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: WEBHOOK
    webhook:
      url: https://bot.example.com/webhook
      path: /webhook
      secret-token: ${WEBHOOK_SECRET}           # optional but recommended
      require-secret-token: true                # refuse to start without a secret token
      max-body-bytes: 1048576
      max-connections: 40
      drop-pending-updates: false
      unregister-on-shutdown: false
```

## Customizing Infrastructure

Every infrastructure concern is exposed as a separate `@ConditionalOnMissingBean` provider bean.
Declare only the ones you need to override — everything else keeps its default.

### Available providers

| Provider interface | Default | Override example use-case |
|---|---|---|
| `EasygramTelegramClientProvider` | `OkHttpTelegramClient` | Custom client implementation |
| `EasygramExecutorServiceProvider` | `ThreadPoolExecutor` with `max(2, CPU cores)` threads | Shut down with the bot; webhook updates themselves run on the servlet request thread |
| `EasygramOkHttpClientProvider` | `new OkHttpClient()` | Custom timeouts / proxy |
| `EasygramTelegramUrlProvider` | from `easygram.telegram-url.*`, else `TelegramUrl.DEFAULT_URL` | Test / local Telegram mock |
| `EasygramObjectMapperProvider` | shared Spring `ObjectMapper` | Custom serialisation modules (also used to read the webhook body) |

The provider interfaces live in `uz.osoncode.easygram.core.provider`. To size the threads that
process webhook updates, tune the servlet container (e.g. `server.tomcat.threads.max`).

### Example: custom HTTP client

```java
@Configuration
public class BotConfig {

    @Bean
    public EasygramOkHttpClientProvider botOkHttpClientProvider() {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
        return () -> client;
    }
}
```

### Example: point to a local Telegram mock

```java
@Bean
public EasygramTelegramUrlProvider botTelegramUrlProvider() {
    return () -> new TelegramUrl("http", "localhost", 8080, false); // schema, host, port, testServer
}
```

The same works without code through `easygram.telegram-url.schema`, `host` and `port`.

### Example: startup hook

```java
@Slf4j
@Component
public class MyStartTrigger implements BotStartTrigger {

    @Override
    public void execute(User bot, TelegramClient telegramClient) {
        log.info("Bot @{} started", bot.getUserName());
    }
}
```

`BotStartTrigger` beans run once, after `getMe` and before `setWebhook`.

Declaring any of these `@Bean` methods replaces only that provider (or adds a trigger); all other defaults remain active.

## Webhook vs. Long-Polling

| | Webhook | Long-Polling |
|---|---|---|
| Infrastructure | Public HTTPS URL required | None (just a token) |
| Latency | Near real-time | ~50 ms + network |
| Updates missed on restart | Lost unless Telegram retries | Re-delivered by Telegram (< 24 h) |
| Best for | Production, serverless, high-throughput | Development, simple deployments |

## See Also

- [core/README.md](../core/README.md) — handler annotations and processing pipeline
- [longpolling/README.md](../longpolling/README.md) — alternative long-polling transport

