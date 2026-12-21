# Easygram — Observability

## MDC Correlation Context

`BotMdcFilter` (order `Integer.MIN_VALUE`, first in the filter chain) automatically
populates SLF4J MDC for every incoming `Update`. All subsequent log statements —
including those in custom `BotFilter` beans, argument resolvers, and handler methods —
carry these keys automatically.

### MDC Keys

| Key | Type | Description |
|-----|------|-------------|
| `bot.update.id` | String (integer) | Telegram update ID |
| `bot.transport` | String (enum name) | Active transport: `LONG_POLLING`, `WEBHOOK`, `KAFKA_CONSUMER`, `RABBIT_CONSUMER`, `NONE` |
| `bot.user.id` | String (long) | Telegram user ID (set after `BotContextSetterFilter`) |
| `bot.chat.id` | String (long) | Telegram chat ID (set after `BotContextSetterFilter`) |

Keys are always cleared in `finally` at the end of filter chain execution.

### Using MDC keys in Logback

```xml
<!-- logback-spring.xml -->
<configuration>
  <appender name="STDOUT" class="ch.qos.logback.core.ConsoleAppender">
    <encoder>
      <pattern>
        %d{yyyy-MM-dd HH:mm:ss.SSS} %highlight(%-5level) [upd:%X{bot.update.id}] [chat:%X{bot.chat.id}] [user:%X{bot.user.id}] [%X{bot.transport}] %cyan(%logger{36}) - %msg%n
      </pattern>
    </encoder>
  </appender>

  <root level="INFO">
    <appender-ref ref="STDOUT"/>
  </root>

  <!-- Enable TRACE logging for argument resolution and method invocation -->
  <logger name="uz.osoncode.easygram" level="DEBUG"/>
</configuration>
```

### Log level guide

| Level | What you see |
|-------|-------------|
| `ERROR` | Processing failures, publish failures, unhandled exceptions (including a parameter no argument resolver supports) |
| `WARN` | No handler matched for update; ambiguous dispatch (two equally ranked handlers); webhook without a secret token; rejected webhook requests (wrong secret, body too large) |
| `INFO` | Bot startup: handler count, markup count, transport type |
| `DEBUG` | Handler matched per update; chat state transitions; markup applied; per-controller registration |
| `TRACE` | Per-parameter argument resolution; method invocation entry/exit; return type dispatch |

### Recommended production configuration

```yaml
logging:
  level:
    root: WARN
    uz.osoncode.easygram: INFO   # startup events, no per-request noise
```

### Recommended debugging configuration

```yaml
logging:
  level:
    uz.osoncode.easygram: DEBUG  # shows handler matching and state transitions
    # uz.osoncode.easygram: TRACE  # adds argument resolution detail
```

---

## Micrometer Metrics

`core-observability` provides a `BotObservabilityFilter` that wraps every processed update in a
Micrometer `Observation` named `easygram.update`. It is registered when an `ObservationRegistry`
bean exists (e.g. from `spring-boot-starter-actuator`). `core-observability` is optional in
`spring-boot-starter`, so declare it explicitly. The following metrics are emitted:

| Metric | Type | Tags | Description |
|--------|------|------|-------------|
| `easygram.update` | Timer | `update.type`, `transport.type`, `error` | Count, processing time and failures per update (Prometheus: `easygram_update_seconds_count` / `_sum` / `_max`) |
| `easygram.handler.errors` | Counter | `exception` (simple class name) | Failed updates, whether or not an `@BotExceptionHandler` handled the exception (Prometheus: `easygram_handler_errors_total`); needs a `MeterRegistry` bean |

`user.id` and `chat.id` are added to spans only (high cardinality), never to metric tags.
Add `management.metrics.distribution.percentiles-histogram.easygram.update: true` for
`histogram_quantile()` latency panels.

### Tracing

With a tracing bridge on the classpath (`micrometer-tracing-bridge-otel` or
`micrometer-tracing-bridge-brave`) every update becomes an `easygram.update` span. The
observation is current while the rest of the chain runs, so spans created while the update is
processed (broker publishes, instrumented code in handlers) become its children and log lines
carry `traceId` / `spanId` in the MDC. The Kafka and RabbitMQ
templates and listener containers of `messaging-api` have observation enabled, so a trace
continues from a producer bot to its consumer bot.

### Chat State Metrics

`core-chatstate` emits per-operation counters automatically whenever `micrometer-core` and
a `MeterRegistry` bean are present. No additional dependency is required — the instrumented
service is wired by `ChatStateAutoConfiguration` only when Micrometer is on the classpath.

| Metric | Type | Tags | Description |
|--------|------|------|-------------|
| `easygram.chatstate.get` | Counter | `result=hit` | State look-ups that returned a value |
| `easygram.chatstate.get` | Counter | `result=miss` | State look-ups with no stored value |
| `easygram.chatstate.set` | Counter | — | State writes |
| `easygram.chatstate.clear` | Counter | — | State removals |

These counters are useful for tracking conversation funnel depth and identifying stuck
chat sessions. Use them in dashboards alongside the per-update `easygram.update`
timer to correlate processing time with state-machine activity.

### Spring Boot Actuator: health and info

`core-observability` adds no custom endpoint. With `spring-boot-actuator` on the classpath and a
transport `Bot` bean in the context, it contributes to the standard endpoints:

- `BotHealthIndicator` — health component `bot`: `UP` with `id`, `username`, `firstName` and
  `transport` once `getMe` succeeded, `UNKNOWN` while the bot is still starting.
- `BotInfoContributor` — the same details under the `easygram` key of `/actuator/info`.

```yaml
management:
  endpoints:
    web:
      exposure:
        include: health, info, prometheus
  endpoint:
    health:
      show-details: always
```

---

## Accessing MDC Keys in Custom Code

The MDC key name constants are public on `BotMdcFilter`:

```java
import uz.osoncode.easygram.core.filter.BotMdcFilter;

// In a custom BotFilter:
String updateId = MDC.get(BotMdcFilter.MDC_UPDATE_ID);
String chatId   = MDC.get(BotMdcFilter.MDC_CHAT_ID);
String userId   = MDC.get(BotMdcFilter.MDC_USER_ID);
String transport = MDC.get(BotMdcFilter.MDC_TRANSPORT);
```

---

## Replacing the MDC Filter

Override the default by declaring your own bean:

```java
@Configuration
public class MyObservabilityConfig {

    @Bean
    public BotMdcFilter botMdcFilter(BotConfigurer botConfigurer) {
        return new MyCustomMdcFilter(botConfigurer); // your subclass
    }
}
```
