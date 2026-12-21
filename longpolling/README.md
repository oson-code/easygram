# longpolling

> Long-polling transport for the Easygram framework.
> Connects to the Telegram `getUpdates` API and feeds updates into the bot processing pipeline.

## Maven Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>longpolling</artifactId>
    <version>0.1.0</version>
</dependency>
```

## What It Does

The `longpolling` module registers an autoconfigured background worker that repeatedly calls Telegram's `getUpdates` API using an `OkHttpClient`. Each received `Update` is dispatched into the bot's filter and handler pipeline. It is the default transport and requires no additional infrastructure beyond a bot token.

## How It Works

`LongPollingBot` calls `getMe` and runs the `BotStartTrigger` beans when it is initialised, but
polling only starts from the application-context lifecycle (`SmartLifecycle.start()`), after
every handler, markup and exception handler has been registered — so updates Telegram queued
while the bot was down are dispatched normally. On shutdown polling stops first; updates already
fetched are still processed before the executors shut down.

The polling loop is managed by a `ScheduledExecutorService` (one thread by default). Received
updates are handed to the update-processing `ExecutorService` (see
[Available providers](#available-providers)). Each polling cycle:

1. Issues a `getUpdates` request with the current `offset`, `limit` (default: 100), and `timeout` (default: 50 seconds — the long-poll window)
2. If updates arrive before the timeout, they are returned immediately
3. If no updates arrive within the timeout window, Telegram responds with an empty list after ~50 seconds — the scheduler then issues the next request immediately
4. After processing, the offset is advanced to `lastUpdateId + 1` to acknowledge receipt and avoid re-delivering the same updates

> **Restart behavior:** If the process restarts, the offset resets to 0 and Telegram re-delivers all unacknowledged updates from the last 24 hours. This is safe — updates will be delivered at most once per `GetUpdates` call because Telegram only re-delivers updates that were never confirmed.

## Back-Off on Errors

When a polling request fails (network error, Telegram API error, etc.), the scheduler applies telegrambots' `ExponentialBackOff` (`org.telegram.telegrambots.longpolling.util`) before retrying:

- **Initial interval:** 500 ms, with ±50 % random jitter
- **Multiplier:** each successive failure multiplies the wait by 1.5, capped at 60 seconds
- **Max attempts:** unlimited — once failures have lasted 15 minutes, every retry waits 15 minutes; a successful request resets the back-off

Override back-off behavior by registering a custom `EasygramBackOffProvider` bean. It is called
for a fresh `BackOff` instance, so build a new one each time:

```java
import org.telegram.telegrambots.longpolling.util.ExponentialBackOff;

@Bean
public EasygramBackOffProvider botBackOffProvider() {
    return () -> new ExponentialBackOff.Builder()
            .setInitialIntervalMillis(1_000)  // 1 second
            .setMultiplier(2.0)
            .setMaxIntervalMillis(30_000)     // cap at 30 seconds
            .build();
}
```

## Minimal Configuration

```yaml
easygram:
  token: ${BOT_TOKEN}              # required
  # update.transport defaults to LONG_POLLING — nothing else needed
```

## All Properties

| Property | Required | Default | Description |
|---|---|---|---|
| `easygram.token` | ✅ | — | Bot token from @BotFather (shared across transports) |
| `easygram.update.transport` | ❌ | `LONG_POLLING` | Update transport. Must be `LONG_POLLING` (or omitted) to activate this module |
| `easygram.update.long-polling.limit` | ❌ | `100` | Max updates per `getUpdates` request (1–100) |
| `easygram.update.long-polling.timeout-seconds` | ❌ | `50` | Long-poll timeout in seconds; `0` = short polling (not recommended for production) |
| `easygram.telegram-url.schema` / `host` / `port` / `test-server` | ❌ | — | Point the bot at a local or self-hosted Bot API server (set `schema`, `host` and `port` together) |

## Customizing Infrastructure

Every infrastructure concern is exposed as a separate `@ConditionalOnMissingBean` provider bean.
Declare only the ones you need to override — everything else keeps its default.
The provider interfaces live in `uz.osoncode.easygram.core.provider` (shared by all transports)
and `uz.osoncode.easygram.longpolling.provider` (scheduler, back-off, `GetUpdates` generator).

### Available providers

| Provider interface | Default | Override example use-case |
|---|---|---|
| `EasygramOkHttpClientProvider` | `new OkHttpClient()` | Custom timeouts / proxy |
| `EasygramExecutorServiceProvider` | `ThreadPoolExecutor` with `max(2, CPU cores)` threads (`easygram-update-N`), a 500-slot queue and `CallerRunsPolicy` | Custom update-processing pool |
| `EasygramTelegramUrlProvider` | from `easygram.telegram-url.*`, else `TelegramUrl.DEFAULT_URL` | Test / local Telegram mock |
| `EasygramObjectMapperProvider` | shared Spring `ObjectMapper` | Custom serialisation modules |
| `EasygramTelegramClientProvider` | `OkHttpTelegramClient` | Custom client implementation |
| `EasygramScheduledExecutorServiceProvider` | `newSingleThreadScheduledExecutor()` | Custom polling scheduler |
| `EasygramBackOffProvider` | `new ExponentialBackOff()` | Custom retry strategy |
| `EasygramGetUpdatesGeneratorProvider` | from `easygram.update.long-polling.*` (limit=100, timeout=50) | Custom `GetUpdates` parameters (e.g. `allowedUpdates`) |

### Example: tune HTTP timeouts only

The long-poll request is held open for up to `timeout-seconds`, so the polling client needs a
longer read timeout than OkHttp's 10 s default. When the configured client's read or call
timeout is shorter than `timeout-seconds + 15 s` (65 s by default), the long-polling session
uses a derived client (same connection pool and interceptors) with that timeout instead; the
client you provide is still used unchanged for every other Bot API call.

```java
@Configuration
public class BotConfig {

    @Bean
    public EasygramOkHttpClientProvider botOkHttpClientProvider() {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build();
        return () -> client;
    }
}
```

### Example: fixed thread pool + custom GetUpdates

```java
@Configuration
public class BotConfig {

    @Bean
    public EasygramExecutorServiceProvider botExecutorServiceProvider() {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        return () -> pool;
    }

    @Bean
    public EasygramGetUpdatesGeneratorProvider botGetUpdatesGeneratorProvider() {
        return () -> offset ->
                GetUpdates.builder()
                        .offset(offset + 1)
                        .limit(10)
                        .timeout(100)
                        .build();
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

Declaring any of these `@Bean` methods replaces only that provider; all other defaults remain active.

## Long-Polling vs. Webhook

| | Long-Polling | Webhook |
|---|---|---|
| Infrastructure | None (just a token) | Public HTTPS URL required |
| Latency | ~50 ms + network | Near real-time |
| Updates missed on restart | Re-delivered by Telegram (< 24 h) | Lost unless Telegram retries |
| Best for | Development, single-server deployments | Production, serverless, high-throughput |

## See Also

- [core/README.md](../core/README.md) — handler annotations and processing pipeline
- [webhook/README.md](../webhook/README.md) — alternative webhook transport

