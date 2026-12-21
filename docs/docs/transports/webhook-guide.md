---
id: webhook-guide
title: Webhook Transport
description: Configure Telegram webhook transport in Easygram — HTTPS URL, secret-token, easygram.update.webhook.* properties, automatic setWebhook registration, and nginx/Docker deployment.
keywords: [telegram webhook spring boot, easygram webhook transport, spring boot bot webhook configuration, setWebhook java, telegram bot nginx docker]
---

# Webhook Transport Guide

Webhook transport lets Telegram **push** updates to your bot via HTTPS POST requests, eliminating polling latency. Ideal for production deployments with public HTTPS access.

## How It Works

1. On startup, Easygram calls Telegram's `setWebhook` API with your configured URL
2. When a user sends a message, Telegram makes an HTTPS POST to your webhook endpoint
3. Your bot processes the update synchronously and returns HTTP 200
4. No polling — Telegram delivers updates immediately

The endpoint answers with these status codes:

| Status | When |
|---|---|
| `200 OK` | The update was processed, or its JSON could not be parsed (logged; Telegram does not retry) |
| `401 Unauthorized` | A `secret-token` is configured and the `X-Telegram-Bot-Api-Secret-Token` header is missing or wrong |
| `413 Payload Too Large` | The body is larger than `max-body-bytes` |
| `500 Internal Server Error` | Processing threw an exception that no `@BotExceptionHandler` handled — Telegram redelivers the update |

## Dependencies

The `webhook` module, and with it `spring-boot-starter-web`, is already part of the Easygram
starter, so no extra dependency is needed:

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>
```

Without the starter, declare `uz.osoncode.easygram:webhook:0.1.0`, which brings
`spring-boot-starter-web` transitively.

## Configuration

**application.yml:**
```yaml
easygram:
  token: ${BOT_TOKEN}
  update:
    transport: WEBHOOK
    webhook:
      url: https://your-domain.com/webhook
      path: /webhook
      secret-token: ${WEBHOOK_SECRET}
      max-connections: 40
      drop-pending-updates: false
      unregister-on-shutdown: false
```

**application.properties:**
```properties
easygram.token=${BOT_TOKEN}
easygram.update.transport=WEBHOOK
easygram.update.webhook.url=https://your-domain.com/webhook
easygram.update.webhook.path=/webhook
easygram.update.webhook.secret-token=${WEBHOOK_SECRET}
```

## Configuration Options

| Property | Required | Default | Description |
|---|---|---|---|
| `easygram.update.transport` | **Yes** | — | Must be `WEBHOOK` |
| `easygram.update.webhook.url` | **Yes** | — | Public HTTPS URL Telegram delivers updates to |
| `easygram.update.webhook.path` | No | `/webhook` | Local HTTP endpoint path that receives the POST |
| `easygram.update.webhook.secret-token` | No | — | Validates the `X-Telegram-Bot-Api-Secret-Token` header; a blank value counts as not set |
| `easygram.update.webhook.require-secret-token` | No | `false` | Fail at startup if `secret-token` is absent or blank |
| `easygram.update.webhook.max-body-bytes` | No | `1048576` | Reject requests larger than this byte limit with HTTP 413 (1 MiB by default) |
| `easygram.update.webhook.max-connections` | No | `40` | Max simultaneous Telegram connections (1–100) |
| `easygram.update.webhook.drop-pending-updates` | No | `false` | Discard queued updates on webhook registration |
| `easygram.update.webhook.unregister-on-shutdown` | No | `false` | Call `deleteWebhook` on application shutdown |

## Security

### Secret token enforcement

Telegram supports a `secret_token` parameter on `setWebhook`. When set, every webhook POST
carries an `X-Telegram-Bot-Api-Secret-Token` header that you can validate. Easygram handles
this automatically when `secret-token` is configured: it sends the token with `setWebhook` and
answers **401 Unauthorized** to any request whose header is missing or different, before reading
the request body. The comparison runs in constant time.

A blank `secret-token` (for example an unset environment variable) is treated as not configured:
it is not sent to `setWebhook`, requests are not checked, and a warning is logged at startup.

**Fail-fast validation (0.0.7+):** Set `require-secret-token: true` to ensure the application
cannot start without a configured secret token. This prevents a misconfigured deployment from
silently accepting unauthenticated requests:

```yaml
easygram:
  update:
    webhook:
      url: https://bot.example.com
      secret-token: ${WEBHOOK_SECRET}      # injected from environment
      require-secret-token: true           # startup fails if secret-token is absent
```

If `require-secret-token: true` is set but `secret-token` is blank or absent, you'll see:

```
BeanCreationException: easygram.update.webhook.require-secret-token is true but secret-token is blank.
Set easygram.update.webhook.secret-token to a non-blank value or disable the check.
```

### Body size limit

Limit the maximum webhook request body size to prevent memory exhaustion from oversized
or malformed payloads:

```yaml
easygram:
  update:
    webhook:
      max-body-bytes: 5242880   # 5 MB
```

Requests exceeding the limit are rejected with **HTTP 413 Payload Too Large** and an empty body,
without buffering the payload: a declared `Content-Length` above the limit is rejected up front,
and otherwise at most `max-body-bytes + 1` bytes are read. Both checks run after the secret-token
check. Telegram's actual update payloads are well under 1 MB; a limit of 1–10 MB is reasonable for
most bots.

## HTTPS Setup

### Option 1: Reverse Proxy with Let's Encrypt (Recommended)

Use Nginx to terminate TLS — your Spring Boot app stays on plain HTTP internally.

```bash
# Install certbot and get a certificate
certbot certonly --standalone -d your-domain.com
```

**nginx.conf:**
```nginx
server {
    listen 443 ssl;
    server_name your-domain.com;

    ssl_certificate /etc/letsencrypt/live/your-domain.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/your-domain.com/privkey.pem;

    location /webhook {
        proxy_pass http://bot:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
    }
}
```

### Option 2: Spring Boot with Embedded TLS

For environments without a reverse proxy:

```yaml
server:
  ssl:
    key-store: /path/to/keystore.p12
    key-store-password: ${KEYSTORE_PASSWORD}
    key-store-type: PKCS12

easygram:
  token: ${BOT_TOKEN}
  update:
    transport: WEBHOOK
    webhook:
      url: https://your-domain.com/webhook
      secret-token: ${WEBHOOK_SECRET}
```

## Example: Webhook Bot

```java
@SpringBootApplication
public class WebhookBotApp {
    public static void main(String[] args) {
        SpringApplication.run(WebhookBotApp.class, args);
    }
}

// Don't name the controller "WebhookBot": its bean name would clash with the
// framework's webhookBot bean and the context would fail to start.
@BotController
public class WebhookBotController {

    @BotCommand("/start")
    public String onStart(User user) {
        return "Hello via webhook, " + user.getFirstName() + "!";
    }

    @BotDefaultHandler
    public String fallback() {
        return "Send /start to begin.";
    }
}
```

**application.yml:**
```yaml
server:
  port: 8080

easygram:
  token: ${BOT_TOKEN}
  update:
    transport: WEBHOOK
    webhook:
      url: https://your-domain.com/webhook
```

## Testing Webhook Locally

Use a tunneling tool to expose your local server over HTTPS during development.

### Option 1: jprq

[jprq](https://jprq.io) is a lightweight tunneling tool.

```bash
# Install
curl -fsSL https://jprq.io/install.sh | sudo bash

# Authenticate (get your token at https://jprq.io/auth)
jprq auth <your-auth-token>

# Start tunnel
jprq http 8080
# Outputs: https://<subdomain>.jprq.app
```

Run your bot with the tunnel URL. Shell variable names cannot contain dots, so use the
upper-case environment-variable form that Spring Boot maps to the property names:

```bash
EASYGRAM_UPDATE_TRANSPORT=WEBHOOK \
EASYGRAM_UPDATE_WEBHOOK_URL=https://<subdomain>.jprq.app/webhook \
mvn spring-boot:run
```

### Option 2: ngrok

```bash
brew install ngrok
ngrok http 8080
# Outputs: https://abc123.ngrok.io
```

```bash
EASYGRAM_UPDATE_TRANSPORT=WEBHOOK \
EASYGRAM_UPDATE_WEBHOOK_URL=https://abc123.ngrok.io/webhook \
mvn spring-boot:run
```

## Docker Deployment

**Dockerfile:**
```dockerfile
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -q package -DskipTests

FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S bot && adduser -S bot -G bot
USER bot
COPY --from=build /build/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
```

**docker-compose.yml (with Nginx):**
```yaml
services:
  bot:
    build: .
    environment:
      easygram.token: ${BOT_TOKEN}
      easygram.update.transport: WEBHOOK
      easygram.update.webhook.url: https://your-domain.com/webhook
      easygram.update.webhook.secret-token: ${WEBHOOK_SECRET}
    networks:
      - botnet
    restart: unless-stopped

  nginx:
    image: nginx:latest
    ports:
      - "443:443"
      - "80:80"
    volumes:
      - ./nginx.conf:/etc/nginx/conf.d/default.conf:ro   # the server block shown above
      - /etc/letsencrypt:/etc/letsencrypt:ro             # certificates referenced by nginx.conf
    depends_on:
      - bot
    networks:
      - botnet
    restart: unless-stopped

networks:
  botnet:
```

## Advantages

- ✅ **Low latency** — Telegram pushes updates immediately on user action
- ✅ **Efficient** — No polling; Telegram only calls your server when needed
- ✅ **Scalable** — Standard HTTP POST; works with any load balancer
- ✅ **Production-grade** — Industry standard for Telegram bots

## Disadvantages

- ⚠️ Requires a valid HTTPS certificate (Let's Encrypt is free)
- ⚠️ Requires a public domain or IP address accessible from the internet
- ⚠️ More complex initial setup vs long-polling

## Production Checklist

- [ ] Valid SSL certificate (Let's Encrypt recommended)
- [ ] DNS record pointing domain to your server IP
- [ ] Firewall allows inbound port 443
- [ ] Bot token and webhook secret in environment variables (not committed to source)
- [ ] `secret-token` set, and `require-secret-token: true` so a missing secret fails the startup
- [ ] Keep `easygram.update.webhook.unregister-on-shutdown: false` for rolling or zero-downtime deploys — an old instance that shuts down would otherwise delete the webhook the new instance just registered
- [ ] Monitoring and alerting configured (Spring Actuator + your metrics platform; declare `core-observability`, which the starter does not include by default)
- [ ] Log aggregation with MDC fields: `bot.update.id`, `bot.transport`, `bot.chat.id`, `bot.user.id`
- [ ] Rate limiting / DDoS protection at the reverse proxy level

---

Next: Learn about [Kafka Consumer Transport](kafka-consumer-guide) for event-driven architectures.

