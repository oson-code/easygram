# Easygram — Extension Guide

## Overview

Every Easygram component is an SPI interface backed by a `@ConditionalOnMissingBean`
default. Declare your own Spring `@Bean` to replace any default or add new behaviour.

---

## Custom BotFilter

`BotFilter` intercepts every `Update` before and after handler dispatch.
Use it for authentication, rate limiting, metrics, or cross-cutting concerns.

```java
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import uz.osoncode.easygram.core.filter.BotFilter;
import uz.osoncode.easygram.core.filter.BotFilterChain;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;

@Slf4j
@Component
public class RateLimitFilter implements BotFilter {

    @Override
    public int getOrder() {
        return 100; // lower = runs earlier; after the built-in MDC / context / sender filters
    }

    @Override
    public void doFilter(BotRequest request, BotResponse response, BotFilterChain chain) {
        Long userId = request.getUser() == null ? null : request.getUser().getId();
        if (isRateLimited(userId)) {
            log.warn("Rate limit exceeded for userId={}", userId);
            return; // drop the request without calling chain
        }
        chain.doFilter(request, response);
    }

    private boolean isRateLimited(Long userId) { /* your logic */ return false; }
}
```

**Key rules:**
- Always call `chain.doFilter(request, response)` unless you intentionally short-circuit.
- `getOrder()` follows Spring's `Ordered` convention: lower integer = higher priority. The
  default is `Integer.MAX_VALUE`; built-in orders are in `BotFilterOrder`
  (`MDC_CONTEXT`, `CONTEXT_SETTER`, `OBSERVATION`, `API_SENDER`, `PUBLISHING`).
- Override `shouldFilter(request, response)` to skip the filter for some updates (the chain
  continues without it).
- Filter beans are auto-discovered; no manual registration needed.
- An exception thrown by a filter is routed to `@BotExceptionHandler` methods like one thrown
  by a handler.

---

## Custom BotArgumentResolver

Add support for injecting a custom type into handler method parameters.

```java
import org.springframework.stereotype.Component;
import uz.osoncode.easygram.core.argumentresolver.BotArgumentResolver;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;

import java.lang.reflect.Parameter;

@Component
public class CurrentUserResolver implements BotArgumentResolver {

    @Override
    public boolean supportsParameter(Parameter parameter) {
        return parameter.getType() == MyAppUser.class;
    }

    @Override
    public Object resolveArgument(Parameter parameter, BotRequest request, BotResponse response) {
        Long telegramUserId = request.getUser().getId();
        return userRepository.findByTelegramId(telegramUserId)
                .orElseThrow(() -> new UserNotFoundException(telegramUserId));
    }
}
```

The resolver is auto-discovered and evaluated in registration order. The first resolver
whose `supportsParameter()` returns `true` wins. A parameter no resolver supports fails the
invocation with an `IllegalStateException`, unless it is declared as `Optional<…>` (then it
receives `Optional.empty()`).

---

## Custom BotHandlerInvocationFilter

`BotHandlerInvocationFilter` wraps the call of one matched handler method (`BotFilter` wraps the
whole update). Filters run in ascending `getOrder()`; the built-ins use the constants in
`BotHandlerInvocationFilterOrder`: `METHOD_INVOCATION` (0), `MARKUP_APPLICATION` (100),
`RETURN_TYPE_DISPATCH` (200), `CHAT_STATE_UPDATE` (300). The default order is
`Integer.MAX_VALUE` (after the built-ins); use a negative order to run before the method is
invoked.

```java
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import uz.osoncode.easygram.core.handler.invocation.BotHandlerInvocationChain;
import uz.osoncode.easygram.core.handler.invocation.BotHandlerInvocationContext;
import uz.osoncode.easygram.core.handler.invocation.BotHandlerInvocationFilter;

import java.lang.reflect.InvocationTargetException;

@Slf4j
@Component
public class AuditInvocationFilter implements BotHandlerInvocationFilter {

    @Override
    public int getOrder() {
        return -100; // before MethodInvocationFilter
    }

    @Override
    public void invoke(BotHandlerInvocationContext ctx, BotHandlerInvocationChain chain)
            throws InvocationTargetException, IllegalAccessException {
        log.info("Invoking {}", ctx.getMethod().getName());
        chain.proceed(ctx);
        log.info("Completed {}, returnValue={}", ctx.getMethod().getName(), ctx.getReturnValue());
    }
}
```

---

## Custom BotReplyAction

Add a new Telegram Bot API call to the `PlainReply`/`LocalizedReply` dispatch pipeline —
for example, forwarding every reply to an audit channel, or pinning a message automatically.

```java
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.ForwardMessage;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;
import uz.osoncode.easygram.core.reply.ReplyOptions;
import uz.osoncode.easygram.core.returntypehandler.BotReplyAction;

@Component
public class AuditForwardReplyAction implements BotReplyAction {

    private static final String AUDIT_CHAT_ID = "-100123456789";

    @Override
    public boolean supports(ReplyOptions options, BotRequest request) {
        // fire on every regular reply to an incoming message
        return !options.callbackAlert() && request.getUpdate().hasMessage();
    }

    @Override
    public void execute(BotRequest request, BotResponse response,
                        String resolvedText, ReplyOptions options) {
        response.addBotApiMethod(ForwardMessage.builder()
                .chatId(AUDIT_CHAT_ID)
                .fromChatId(String.valueOf(request.getChat().getId()))
                .messageId(request.getUpdate().getMessage().getMessageId())
                .build());
    }

    @Override
    public int getOrder() {
        return 30; // after built-in actions at 10 and 20
    }
}
```

**Key rules:**
- Returning `true` from `supports()` does not stop other actions — the chain always runs all matching actions.
- Use `getOrder()` to position the action relative to the built-ins (10 = send/edit, 20 = callback answer).
- Actions are auto-discovered as Spring beans; no manual registration is needed.

---

## Custom BotReturnTypeHandler

Add support for a new handler method return type.

```java
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import uz.osoncode.easygram.core.returntypehandler.BotReturnTypeHandler;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;

import java.lang.reflect.Method;

@Component
public class MyDtoReturnTypeHandler implements BotReturnTypeHandler {

    @Override
    public boolean supportsReturnType(Method method) {
        return MyDto.class.isAssignableFrom(method.getReturnType());
    }

    @Override
    public void handleReturnType(BotRequest request, BotResponse response, Object returnValue) {
        MyDto dto = (MyDto) returnValue;
        // queue a Telegram API call on the response; BotApiMethodsSenderFilter sends it
        response.addBotApiMethod(SendMessage.builder()
                .chatId(request.getChat().getId())
                .text(dto.toText())
                .build());
    }

    @Override
    public boolean supportsElement(Object element) {
        return element instanceof MyDto; // also handle MyDto inside a returned collection
    }
}
```

The three-argument `handleReturnType` is the one to implement; also override the four-argument
`handleReturnType(request, response, returnValue, method)` (it delegates to the three-argument
one by default) when you need the handler method, e.g. to read its annotations.

---

## Custom BotChatStateService

Replace the default in-memory implementation with a Redis- or database-backed one:

```java
import org.springframework.stereotype.Component;
import uz.osoncode.easygram.core.chatstate.BotChatStateService;

@Component
public class RedisBotChatStateService implements BotChatStateService {

    private final RedisTemplate<String, String> redis;

    public RedisBotChatStateService(RedisTemplate<String, String> redis) {
        this.redis = redis;
    }

    @Override
    public String getState(Long chatId) {
        return redis.opsForValue().get("bot:state:" + chatId);
    }

    @Override
    public void setState(Long chatId, String state) {
        redis.opsForValue().set("bot:state:" + chatId, state);
    }

    @Override
    public void clearState(Long chatId) {
        redis.delete("bot:state:" + chatId);
    }
}
```

Because the autoconfigured `InMemoryBotChatStateService` is `@ConditionalOnMissingBean`,
your `@Component` takes precedence automatically.

---

## Custom BotHandler (Low-level)

For update types not covered by `@BotController` annotations, implement `BotHandler`.
`BotHandler` beans are **not** picked up automatically — the dispatcher only sees handlers in
the `BotHandlerRegistry`, so register yours there (`register` for the specific tier,
`registerState` / `registerDefault` for the others):

```java
import org.springframework.stereotype.Component;
import uz.osoncode.easygram.core.handler.BotHandler;
import uz.osoncode.easygram.core.handler.BotHandlerRegistry;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;

@Component
public class PollUpdateHandler implements BotHandler {

    public PollUpdateHandler(BotHandlerRegistry registry) {
        registry.register(this);
    }

    @Override
    public boolean supports(BotRequest request) {
        return request.getUpdate().getPoll() != null;
    }

    @Override
    public void handle(BotRequest request, BotResponse response) {
        var poll = request.getUpdate().getPoll();
        // handle poll update
    }

    @Override
    public String info() {
        return "PollUpdateHandler"; // shown in dispatch logs
    }
}
```

Handlers in a tier are sorted by `getOrder()` (default `Integer.MAX_VALUE`). Most update kinds
already have an annotation — e.g. `@BotPoll`, `@BotPollAnswer`, `@BotChatMemberUpdate` — so
check `core-api`'s `bind.annotation` package first.

---

## BotConfigurer

`BotConfigurer` (`uz.osoncode.easygram.core.bot`) is not an extension interface: it is a record
holding the shared `ObjectMapper` and the active `BotTransportType`, created by
`CoreAutoConfiguration` from `easygram.update.transport`. Inject it to read the transport:

```java
import org.springframework.stereotype.Component;
import uz.osoncode.easygram.core.bot.BotConfigurer;
import uz.osoncode.easygram.core.bot.BotTransportType;

@Component
public class TransportAware {

    public TransportAware(BotConfigurer botConfigurer) {
        BotTransportType transport = botConfigurer.transportType(); // e.g. LONG_POLLING
    }
}
```

The transport itself is selected only by the `easygram.update.transport` property (each
transport auto-configuration is conditional on it); a custom `BotConfigurer` bean changes what
the MDC key `bot.transport` and the observability tags report, not which transport runs.

---

## Infrastructure Providers

HTTP client, thread pool, Telegram URL, `ObjectMapper` and `TelegramClient` are supplied by
`@ConditionalOnMissingBean` provider beans in `uz.osoncode.easygram.core.provider`
(`EasygramOkHttpClientProvider`, `EasygramExecutorServiceProvider`, `EasygramTelegramUrlProvider`,
`EasygramObjectMapperProvider`, `EasygramTelegramClientProvider`); long polling adds
`EasygramScheduledExecutorServiceProvider`, `EasygramBackOffProvider` and
`EasygramGetUpdatesGeneratorProvider`. Declare one as a `@Bean` to replace just that piece:

```java
@Bean
public EasygramOkHttpClientProvider botOkHttpClientProvider() {
    OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    return () -> client;
}
```

`BotStartTrigger` beans (`execute(User bot, TelegramClient telegramClient)`) run once after the
bot has authenticated with `getMe` — e.g. to call `setMyCommands`.
