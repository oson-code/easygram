---
id: api-reference
title: API Reference
description: Complete API reference for all Easygram annotations, SPI interfaces, reply types, configuration properties, and extension points for the Spring Boot Telegram bot framework.
keywords: [easygram api reference, telegram bot annotations java, BotController, BotCommand, PlainReply, BotFilter, spring boot telegram properties]
---

# API Reference

Complete reference for all easygram annotations, interfaces, model classes, and extension points.

---

## Table of Contents

- [Structural Annotations](#structural-annotations) — `@BotController`, `@BotControllerAdvice`, `@BotConfiguration`, `@BotMarkup`, `@BotOrder`
- [Handler Routing Annotations](#handler-routing-annotations) — `@BotCommand`, `@BotText`, `@BotTextPattern`, `@BotCallbackQuery`, `@BotDynamicCallbackQuery`, `@BotContact`, `@BotLocation`, `@BotReplyButton`, `@BotEditedMessage`, `@BotInlineQuery`, `@BotMyChatMember`, `@BotChatMemberUpdate`, `@BotDefaultHandler`, `@BotExceptionHandler`, … (+14 more update types)
- [Parameter Annotations](#parameter-annotations) — `@BotCommandValue`, `@BotTextValue`, `@BotCallbackQueryData`, `@BotCommandQueryParam`, `@BotInlineQueryValue`, `@BotChosenInlineResultId`, `@BotShippingPayload`, `@BotPreCheckoutPayload`
- [Response Annotations](#response-annotations) — `@BotReplyMarkup`, `@BotClearMarkup`, `@BotParseMode`
- [Chat State Annotations](#chat-state-annotations) — `@BotChatState`, `@BotForwardChatState`, `@BotClearChatState`
- [Return Types](#return-types)
- [Model Classes](#model-classes) — `BotRequest`, `BotResponse`, `BotMetadata`, `BotMarkupContext`, `ReplyOptions`, `SendReplyOptions`, `BotRequestAttributes`
- [Dynamic Callbacks](#dynamic-callbacks) — `@BotDynamicCallbackQuery`, `BotDynamicCallbackData`, `BotDynamicCallbackQueryService`
- [Extension Interfaces](#extension-interfaces) — `BotFilter`, `BotArgumentResolver`, `BotReturnTypeHandler`, `BotReturnTypeHandlerAdapter`, `BotReplyAction`, `BotHandlerInvocationFilter`, `BotChatStateService`, `BotUpdatePublisher`, `BotHandlerConditionContributor`, `BotStartTrigger`, `BotHandler`, `BotHandlerCondition`, `BotInlineQueryMatcher`, `BotReplyButtonMatcher`, `BotMarkupRegistry`, `MarkupAware`
- [Provider Interfaces](#provider-interfaces) — `EasygramTelegramClientProvider`, `EasygramOkHttpClientProvider`, `EasygramObjectMapperProvider`, `EasygramExecutorServiceProvider`, `EasygramTelegramUrlProvider`, long-polling providers (`EasygramBackOffProvider`, `EasygramGetUpdatesGeneratorProvider`, `EasygramScheduledExecutorServiceProvider`), `EasygramKafkaProducerFactoryProvider`, `EasygramKafkaTemplateProvider`, `EasygramKafkaConsumerFactoryProvider`, `EasygramRabbitConnectionFactoryProvider`, `EasygramRabbitTemplateProvider`
- [Advanced SPI](#advanced-spi) — `BotMetaDataResolver`, `BotMetaDataDefaultResolver`, `BotMetaDataSpecResolver`, `BotMethodHandlerFactory`, `BotMarkupFactory`, `BotHandlerInvocationContext`, `BotHandlerException`, `BotConfigurer`, `BotTransportType`
- [i18n Services](#i18n-services-core-i18n) — `BotLocaleResolver`, `BotMessageSource`, `BotKeyboardFactory`
- [Observability](#observability-core-observability) — `BotHealthIndicator`, `BotInfoContributor`, `BotObservabilityFilter`
- [Filter Order Constants](#filter-order-constants)
- [Invocation Filter Order Constants](#invocation-filter-order-constants)
- [Configuration Properties](#configuration-properties)

---

## Structural Annotations

### @BotController

**Package:** `uz.osoncode.easygram.core.stereotype`
**Target:** `TYPE`

Marks a class as a bot controller. All handler method annotations (`@BotCommand`, `@BotText`, etc.) inside are scanned and registered at startup. Equivalent to Spring's `@Component` — auto-detected by component scanning.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String` | `""` | Optional bean name |

```java
@BotController
public class StartController {

    @BotCommand("/start")
    public String onStart(User user) {
        return "Hello, " + user.getFirstName() + "!";
    }
}
```

---

### @BotControllerAdvice

**Package:** `uz.osoncode.easygram.core.stereotype`
**Target:** `TYPE`

Marks a class as a global exception handler. `@BotExceptionHandler` methods inside apply to all `@BotController` classes, and they are the only handlers that see exceptions thrown outside a controller (for example by a `BotFilter`). Controller-local handlers are always consulted before advice handlers, whatever their exception types; within each group the most specific exception type wins *(enforced since 0.1.0)*.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String` | `""` | Optional bean name |
| `basePackages` | `String[]` | `{}` | Restrict to controllers whose package name starts with one of these |
| `assignableTypes` | `Class<?>[]` | `{}` | Restrict to controllers assignable to these types |
| `annotations` | `Class<? extends Annotation>[]` | `{}` | Restrict to controllers annotated with these annotations |

When several scope attributes are set, a controller matching **any** of them is in scope. All empty (the default) means the advice applies to every controller.

```java
@BotControllerAdvice
public class GlobalExceptionHandler {

    @BotExceptionHandler(IllegalArgumentException.class)
    public String handleIllegalArg(IllegalArgumentException ex) {
        return "Invalid input: " + ex.getMessage();
    }
}

// Scope to a specific package
@BotControllerAdvice(basePackages = "com.example.bot.payment")
public class PaymentExceptionHandler {

    @BotExceptionHandler(PaymentException.class)
    public String handlePayment(PaymentException ex) {
        return "Payment failed: " + ex.getMessage();
    }
}
```

---

### @BotConfiguration

**Package:** `uz.osoncode.easygram.core.annotation`
**Target:** `TYPE`

Marks a class as a markup factory holder. Methods annotated with `@BotMarkup` inside are scanned and registered in `BotMarkupRegistry` at startup. Equivalent to Spring's `@Component`.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String` | `""` | Optional bean name |

```java
@BotConfiguration
public class MyMarkups {

    @BotMarkup("main_menu")
    public ReplyKeyboard mainMenu() {
        return ReplyKeyboardMarkup.builder()
                .keyboardRow(new KeyboardRow("Option 1", "Option 2"))
                .resizeKeyboard(true)
                .build();
    }
}
```

---

### @BotMarkup

**Package:** `uz.osoncode.easygram.core.annotation`
**Target:** `METHOD`

Registers a method as a keyboard factory under a string ID in `BotMarkupRegistry`. The method must return `ReplyKeyboard` (or a subtype).

| Attribute | Type | Required | Description |
|---|---|---|---|
| `value` | `String` | yes | Registry key used with `@BotReplyMarkup("id")` and `.withMarkup("id")` |

**Supported method signatures:**
- `() → ReplyKeyboard` — static, no context
- `(BotRequest) → ReplyKeyboard` — locale/user-aware
- Any combination of parameters resolvable by the argument resolver system (`User`, `Chat`, `Locale`, `BotRequest`, `BotMarkupContext`, etc.)

**State-bound keyboards:** adding `@BotChatState("STATE")` to a `@BotMarkup` method also registers the factory as the default keyboard for that chat state. A handler that returns no keyboard or markup ID, and is in that state or forwards to it with `@BotForwardChatState`, gets the keyboard attached automatically. An empty `@BotChatState` on a `@BotMarkup` method is ignored. In edit-message replies only an `InlineKeyboardMarkup` state keyboard is applied.

```java
@BotConfiguration
public class Markups {

    // Static keyboard
    @BotMarkup("confirm_kb")
    public ReplyKeyboard confirmKeyboard() {
        return InlineKeyboardMarkup.builder()
                .keyboardRow(List.of(
                    InlineKeyboardButton.builder().text(" Yes").callbackData("yes").build(),
                    InlineKeyboardButton.builder().text(" No").callbackData("no").build()
                ))
                .build();
    }

    // Context-aware keyboard — receives params passed via PlainReply.withMarkup("id", Map)
    @BotMarkup("product_kb")
    public ReplyKeyboard productKeyboard(BotMarkupContext ctx) {
        String productId = ctx.get("productId");
        return InlineKeyboardMarkup.builder()
                .keyboardRow(List.of(
                    InlineKeyboardButton.builder()
                        .text("Buy").callbackData("buy:" + productId).build()
                ))
                .build();
    }
}
```

---

### @BotOrder

**Package:** `uz.osoncode.easygram.core.annotation`
**Target:** `METHOD`

Controls handler execution priority within the same routing tier. Lower value = higher priority.

The dispatcher searches three tiers in turn: handlers restricted by `@BotChatState`, then specific state-agnostic handlers, then defaults (`@BotDefaultCommand`, `@BotTextDefault`, `@BotDefaultCallbackQuery`, `@BotDefaultHandler`). `@BotOrder` sorts handlers inside a tier. At equal order a state-specific handler sorts first, and *(since 0.1.0)* a specific mapping sorts before a catch-all one (a routing annotation with an empty value such as `@BotCommand()` or `@BotText()`, or `@BotDefaultHandler`).

| Attribute | Type | Default |
|---|---|---|
| `value` | `int` | `Integer.MAX_VALUE` |

```java
@BotCommand("/start")
@BotOrder(10)
public String highPriorityStart() { ... }

@BotCommand("/start")
@BotOrder(20)
public String lowPriorityStart() { ... }
```

---

## Handler Routing Annotations

All routing annotations live in `uz.osoncode.easygram.core.bind.annotation`.

**Injectable parameters for all handler methods:** `Update`, `User`, `Chat`, `TelegramClient`, `BotRequest`, `BotResponse`, and any type provided by a registered `BotArgumentResolver`. Any of them can also be declared as `Optional<T>`; a parameter that no resolver supports fails the invocation with `IllegalStateException`.

Two handlers with the same mapping (annotation, value and effective chat state in the same tier) fail application startup with a `BeanCreationException`.

---

### @BotCommand

**Target:** `METHOD`

Routes a command message (text starting with `/`). The leading `/` is optional in `value()` (`"start"` and `"/start"` are equivalent). Empty `value()` matches any command not matched by a specific handler (same role as `@BotDefaultCommand`; it fires since 0.1.0 — before, an empty value matched nothing).

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String[]` | `{}` | Command strings (e.g. `"/start"`). Empty = any unmatched command |

*Since 0.1.0:* the command ends at the first whitespace of any kind (`"/start\npayload"` is `/start`), and a `/start@SomeBot` suffix is accepted only when it names this bot (case-insensitive). Commands addressed to another bot in a group are ignored.

```java
@BotCommand("/start")
public String onStart(@BotCommandValue String cmd, User user) {
    return "Welcome, " + user.getFirstName() + "!";
}

@BotCommand({"/help", "/?"})
public String onHelp() {
    return "Available commands: /start, /help";
}
```

**Extra injectable parameters:** `@BotCommandValue String`, `@BotCommandQueryParam` values.

---

### @BotDefaultCommand

**Target:** `METHOD`

Fallback for any command not matched by a specific `@BotCommand` handler.

```java
@BotDefaultCommand
public String onUnknownCommand(@BotCommandValue String cmd) {
    return "Unknown command: " + cmd + ". Try /help.";
}
```

---

### @BotText

**Target:** `METHOD`

Routes exact text messages (case-sensitive, full-string equality). Empty `value()` matches any non-command text (not starting with `/`) not matched by a more specific handler *(fires since 0.1.0)*.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String[]` | `{}` | Exact text strings. Empty = any unmatched text |

```java
@BotText("hello")
public String onHello() { return "Hey!"; }

@BotText({"yes", "Yes", "YES"})
public String onYes() { return "Confirmed!"; }
```

**Extra injectable parameters:** `@BotTextValue String`.

---

### @BotTextPattern

**Target:** `METHOD`

Routes text messages matching a regular expression. Matching uses `Matcher.find()` (substring). Use `^` and `$` anchors for full-string matching. Each pattern is compiled on first use and cached.

| Attribute | Type | Required | Description |
|---|---|---|---|
| `value` | `String[]` | yes | Regex patterns — fires if **any** pattern matches |

```java
// Full-string phone number match
@BotTextPattern("^\\d{10}$")
public String onPhone(@BotTextValue String phone) {
    return "Got number: " + phone;
}

// Substring match — any message containing "order"
@BotTextPattern("order \\S+")
public String onOrder(@BotTextValue String text) {
    return "Processing: " + text;
}

// Multiple patterns — fires if any matches
@BotTextPattern({"^buy .+", "^purchase .+"})
public String onPurchase(@BotTextValue String text) {
    return "Adding to cart: " + text;
}
```

---

### @BotTextDefault

**Target:** `METHOD`

Fallback for any text message not matched by `@BotText`, `@BotTextPattern`, or `@BotReplyButton`.

```java
@BotTextDefault
public String onAnyText(@BotTextValue String text) {
    return "You said: " + text;
}
```

---

### @BotCallbackQuery

**Target:** `METHOD`

Routes inline keyboard callback queries by exact data string. Empty `value()` matches any callback that carries `data` and is not matched by a specific handler *(fires since 0.1.0)*.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String[]` | `{}` | Exact callback data strings. Empty = any unmatched callback |

```java
@BotCallbackQuery("btn_confirm")
public String onConfirm() { return "Confirmed!"; }

@BotCallbackQuery({"page_prev", "page_next"})
public String onPage(@BotCallbackQueryData String data) {
    return "Navigating: " + data;
}
```

**Extra injectable parameters:** `@BotCallbackQueryData String`, `CallbackQuery`.

---

### @BotDefaultCallbackQuery

**Target:** `METHOD`

Fallback for any callback query not matched by `@BotCallbackQuery`.

```java
@BotDefaultCallbackQuery
public String onUnknownCallback(@BotCallbackQueryData String data) {
    return "Unknown action: " + data;
}
```

---

### @BotDynamicCallbackQuery

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`
**Since:** `0.0.4`

Routes inline keyboard callback queries by a **type** stored server-side via `BotDynamicCallbackQueryService`. Unlike `@BotCallbackQuery`, which matches the raw Telegram callback data string, this annotation routes by a type discriminator resolved from the stored `BotDynamicCallbackData` payload. This pattern is ideal when callback payloads exceed Telegram's 64-byte limit or when rich structured data is needed.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String[]` | `{}` | Type strings to match against `BotDynamicCallbackData.getType()`. Declare at least one — an empty value matches no callback |

**Extra injectable parameters:** `BotDynamicCallbackData` (the resolved payload).

A callback whose data has no stored payload, or that carries no `data` at all (game buttons send `game_short_name`), does not match; it falls through to `@BotCallbackQuery` / `@BotDefaultCallbackQuery` *(callbacks without data are skipped safely since 0.1.0)*.

```java
// When building the keyboard:
String key = UUID.randomUUID().toString();
dynamicCallbackQueryService.store(key, BotDynamicCallbackData.builder()
    .type("product_buy")
    .put("id", productId)
    .put("currency", "USD")
    .build());
InlineKeyboardButton button = InlineKeyboardButton.builder()
    .text("Buy")
    .callbackData(key)
    .build();

// Or use BotKeyboardFactory which generates the key automatically:
InlineKeyboardButton btn = keyboardFactory.dynamicInlineButton(
    "btn.buy",
    BotDynamicCallbackData.builder().type("product_buy").put("id", productId).build(),
    request);

// When the callback fires:
@BotDynamicCallbackQuery("product_buy")
public String onBuy(BotDynamicCallbackData data) {
    Long id = (Long) data.getData().get("id");
    return "You selected product #" + id;
}

// Match multiple types:
@BotDynamicCallbackQuery({"product_buy", "product_view"})
public String onProduct(BotDynamicCallbackData data) {
    return "Action: " + data.getType() + " on product #" + data.getData().get("id");
}
```

---

### @BotContact

**Target:** `METHOD`

Routes messages containing a shared contact (phone number, name, etc.).

**Extra injectable parameters:** `Contact`.

```java
@BotContact
public String onContact(Contact c) {
    return "Received: " + c.getFirstName() + " — " + c.getPhoneNumber();
}
```

---

### @BotLocation

**Target:** `METHOD`

Routes messages containing a shared location.

**Extra injectable parameters:** `Location`.

```java
@BotLocation
public String onLocation(Location loc) {
    return "Location: " + loc.getLatitude() + ", " + loc.getLongitude();
}
```

---

### @BotReplyButton

**Target:** `METHOD`

Routes text messages matching a reply keyboard button label. When i18n is enabled (`core-i18n` on the classpath **and** `easygram.i18n.enabled=true`), `value()` strings are treated as `MessageSource` keys and resolved per request locale before matching.

| Attribute | Type | Required | Description |
|---|---|---|---|
| `value` | `String[]` | yes | Button labels or i18n message keys |

```java
@BotReplyButton(" Cancel")
@BotClearChatState
@BotClearMarkup
public String onCancel() { return "Cancelled."; }

// With core-i18n: value is a message bundle key
@BotReplyButton("button.cancel")
@BotClearChatState
public String onCancel() { return "Cancelled."; }
```

---

### @BotEditedMessage

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes updates where a user edits a previously-sent text or media message. The original message is replaced in Telegram but the bot receives the edited copy.

**Injectable parameters:** `Message` (the edited message), `User`, `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`. `Message` and `@BotTextValue` resolve from this update type since 0.1.0 (earlier versions injected `null`).

```java
@BotEditedMessage
public void onEdited(Message edited, User user) {
    log.info("User {} edited message {}: '{}'",
        user.getId(), edited.getMessageId(), edited.getText());
}
```

---

### @BotChannelPost

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes messages posted to a Telegram channel where the bot is an admin. `User` is not available (channel posts have no sender user); use `Chat` for the channel details.

**Injectable parameters:** `Message` (the channel post), `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`. `Message` and `@BotTextValue` resolve from this update type since 0.1.0 (earlier versions injected `null`).

```java
@BotChannelPost
public void onChannelPost(Message post, Chat channel) {
    log.info("New post in channel @{}: '{}'",
        channel.getUserName(), post.getText());
}
```

---

### @BotEditedChannelPost

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes updates when a previously-published channel post is edited.

**Injectable parameters:** `Message` (the edited channel post), `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`. `Message` and `@BotTextValue` resolve from this update type since 0.1.0 (earlier versions injected `null`).

```java
@BotEditedChannelPost
public void onEditedChannelPost(Message edited, Chat channel) {
    log.info("Channel @{} edited post {}", channel.getUserName(), edited.getMessageId());
}
```

---

### @BotInlineQuery

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes inline queries — triggered when a user types `@YourBot …` in any chat. The optional `value` attribute filters by query text; omit it to match all inline queries.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String[]` | `{}` (match all) | Match inline query text against these strings; empty = any query |

**Injectable parameters:** `InlineQuery`, `@BotInlineQueryValue String` (query text), `User`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

**Without `core-i18n`** — values are compared as literal strings (exact match):

```java
// Match any inline query
@BotInlineQuery
public void onAnyInline(InlineQuery query, @BotInlineQueryValue String text) {
    List<InlineQueryResult> results = searchProducts(text);
    bot.execute(AnswerInlineQuery.builder()
        .inlineQueryId(query.getId())
        .results(results)
        .build());
}

// Match only when query text is exactly "search"
@BotInlineQuery("search")
public void onSearchInline(@BotInlineQueryValue String text, InlineQuery query) {
    // triggered only when user types "@YourBot search"
}
```

**With i18n enabled** (`core-i18n` plus `easygram.i18n.enabled=true`) — values are treated as message-bundle keys resolved per user locale.
A single annotation covers all languages automatically:

```java
// messages/bot_en.properties: inline.search=search
// messages/bot_ru.properties: inline.search=поиск
@BotInlineQuery("inline.search")
public void onSearchInline(InlineQuery query, @BotInlineQueryValue String text) {
    // matches "@YourBot search" for English users
    // and "@YourBot поиск" for Russian users
}
```

The matching strategy is provided by `BotInlineQueryMatcher` (default: exact-text; with i18n enabled: locale-aware). Override the bean to implement custom matching logic.

---

### @BotChosenInlineResult

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes the feedback event sent by Telegram when a user selects one of the inline results your bot returned. Requires **inline feedback** to be enabled in BotFather.

**Injectable parameters:** `ChosenInlineQuery` (telegrambots' type for the `chosen_inline_result` payload), `@BotChosenInlineResultId String` (the chosen result's ID), `User`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotChosenInlineResult
public void onChosen(
        ChosenInlineQuery result,
        @BotChosenInlineResultId String resultId,
        User user) {
    analytics.track(user.getId(), "inline_chosen", resultId);
}
```

---

### @BotShippingQuery

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes shipping address queries sent by Telegram during the payment flow when the invoice has `is_flexible = true`. The bot must reply with `AnswerShippingQuery` to confirm or reject shipping options.

**Injectable parameters:** `ShippingQuery`, `@BotShippingPayload String` (invoice payload), `User`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotShippingQuery
public void onShipping(
        ShippingQuery query,
        @BotShippingPayload String payload,
        TelegramClient client) throws TelegramApiException {
    List<ShippingOption> options = shippingService.getOptions(query.getShippingAddress());
    client.execute(AnswerShippingQuery.builder()
        .shippingQueryId(query.getId())
        .ok(true)
        .shippingOptions(options)
        .build());
}
```

---

### @BotPreCheckoutQuery

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes the pre-checkout event fired by Telegram just before a payment is completed. The bot **must** respond with `AnswerPreCheckoutQuery` within 10 seconds to confirm or cancel the transaction.

**Injectable parameters:** `PreCheckoutQuery`, `@BotPreCheckoutPayload String` (invoice payload), `User`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotPreCheckoutQuery
public void onPreCheckout(
        PreCheckoutQuery query,
        @BotPreCheckoutPayload String payload,
        TelegramClient client) throws TelegramApiException {
    boolean valid = orderService.validate(payload, query.getTotalAmount());
    client.execute(AnswerPreCheckoutQuery.builder()
        .preCheckoutQueryId(query.getId())
        .ok(valid)
        .errorMessage(valid ? null : "Order is no longer available.")
        .build());
}
```

---

### @BotPoll

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes poll state-change updates. Telegram sends these when a non-anonymous poll is stopped or its vote counts change.

**Injectable parameters:** `Poll`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotPoll
public void onPollUpdate(Poll poll) {
    if (poll.getIsClosed()) {
        int winner = findWinner(poll.getOptions());
        log.info("Poll '{}' closed. Winner option index: {}", poll.getQuestion(), winner);
    }
}
```

---

### @BotPollAnswer

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes individual vote events — triggered when a user votes (or retracts their vote) in a non-anonymous poll created by the bot.

**Injectable parameters:** `PollAnswer`, `User`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotPollAnswer
public void onVote(PollAnswer answer, User user) {
    List<Integer> chosen = answer.getOptionIds();
    log.info("User {} voted: options {}", user.getId(), chosen);
}
```

---

### @BotMyChatMember

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes updates about the **bot's own** membership status in a chat — e.g. the bot was added to a group, promoted to admin, or removed.

**Injectable parameters:** `ChatMemberUpdated`, `User` (the user who made the change), `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotMyChatMember
public void onBotMemberChange(ChatMemberUpdated update, Chat chat) {
    ChatMember newStatus = update.getNewChatMember();
    if (newStatus instanceof ChatMemberMember) {
        log.info("Bot was added to chat {}", chat.getId());
    } else if (newStatus instanceof ChatMemberLeft) {
        log.info("Bot was removed from chat {}", chat.getId());
    }
}
```

---

### @BotChatMemberUpdate

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes updates about **another user's** membership status in a chat managed by the bot. Requires the bot to have admin rights and the `chat_member` update type to be subscribed. Named `BotChatMemberUpdate` to avoid a naming clash with the Telegram API's `ChatMember` class.

**Injectable parameters:** `ChatMemberUpdated`, `User` (the user who made the change), `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotChatMemberUpdate
public void onUserMemberChange(ChatMemberUpdated event, Chat chat) {
    User affected = event.getNewChatMember().getUser();
    ChatMember newRole = event.getNewChatMember();
    log.info("User {} status changed in chat {}: {}",
        affected.getId(), chat.getId(), newRole.getStatus());
}
```

---

### @BotChatJoinRequest

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes join requests when a user asks to join a channel or group that requires admin approval. The bot can approve or decline via `ApproveChatJoinRequest` / `DeclineChatJoinRequest`.

**Injectable parameters:** `ChatJoinRequest`, `User` (the requester), `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotChatJoinRequest
public void onJoinRequest(
        ChatJoinRequest request,
        User requester,
        TelegramClient client) throws TelegramApiException {
    if (membershipService.isAllowed(requester.getId())) {
        client.execute(ApproveChatJoinRequest.builder()
            .chatId(request.getChat().getId())
            .userId(requester.getId())
            .build());
    } else {
        client.execute(DeclineChatJoinRequest.builder()
            .chatId(request.getChat().getId())
            .userId(requester.getId())
            .build());
    }
}
```

---

### @BotBusinessConnection

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes business connection updates — fired when a Telegram Business account connects or disconnects from your bot.

**Injectable parameters:** `BusinessConnection`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotBusinessConnection
public void onBusinessConnection(BusinessConnection connection) {
    if (connection.getIsEnabled()) {
        log.info("Business account {} connected", connection.getId());
        businessService.activate(connection.getUser().getId());
    } else {
        log.info("Business account {} disconnected", connection.getId());
        businessService.deactivate(connection.getUser().getId());
    }
}
```

---

### @BotBusinessMessage

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes messages sent by customers to a connected Telegram Business account. The bot receives these to provide automated responses on behalf of the business.

**Injectable parameters:** `Message`, `User`, `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`. `Message` and `@BotTextValue` resolve from this update type since 0.1.0 (earlier versions injected `null`).

```java
@BotBusinessMessage
public void onBusinessMessage(Message message, User customer) {
    String reply = autoReplyService.generateReply(message.getText());
    log.info("Business message from {}: '{}' → auto-reply: '{}'",
        customer.getId(), message.getText(), reply);
}
```

---

### @BotEditedBusinessMessage

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes edit events for messages that were previously received via a connected business account.

**Injectable parameters:** `Message` (the edited message), `User`, `Chat`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`. `Message` and `@BotTextValue` resolve from this update type since 0.1.0 (earlier versions injected `null`).

```java
@BotEditedBusinessMessage
public void onEditedBusinessMessage(Message edited) {
    log.info("Business message {} was edited: '{}'",
        edited.getMessageId(), edited.getText());
}
```

---

### @BotDeletedBusinessMessages

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes bulk-deletion events for messages in a connected business account chat.

**Injectable parameters:** `BusinessMessagesDeleted`, `Update`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotDeletedBusinessMessages
public void onDeletedBusinessMessages(BusinessMessagesDeleted deleted) {
    log.info("Business chat {}: {} messages deleted",
        deleted.getChat().getId(),
        deleted.getMessageIds().size());
    auditService.recordDeletion(deleted.getBusinessConnectionId(), deleted.getMessageIds());
}
```

---

### @BotPaidMediaPurchased

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Routes the event fired when a user completes a paid media purchase. Inject `Update` and call `update.getPaidMediaPurchased()` to access the purchase details.

**Injectable parameters:** `Update`, `User`, `BotRequest`, `BotResponse`, `TelegramClient`.

```java
@BotPaidMediaPurchased
public void onPaidMediaPurchased(Update update, User buyer) {
    var purchase = update.getPaidMediaPurchased();
    log.info("User {} purchased paid media. Payload: '{}'",
        buyer.getId(), purchase.getPaidMediaPayload());
    orderService.fulfil(buyer.getId(), purchase.getPaidMediaPayload());
}
```

---

### @BotDefaultHandler

**Target:** `METHOD`

Global catch-all — matches any update not handled by a more specific handler. At equal `@BotOrder` it yields to the per-kind defaults (`@BotDefaultCommand`, `@BotTextDefault`, `@BotDefaultCallbackQuery`) regardless of bean order *(since 0.1.0)*.

```java
@BotDefaultHandler
public String onDefault() {
    return "I don't understand that. Send /help for a list of commands.";
}
```

---

### @BotExceptionHandler

**Target:** `METHOD`

Handles exceptions thrown while an update is processed. Declare inside `@BotController` (controller-scoped) or `@BotControllerAdvice` (global).

| Attribute | Type | Required | Description |
|---|---|---|---|
| `value` | `Class<? extends Throwable>[]` | yes | Exception types this handler handles (subclasses match too) |

**Resolution rules** *(enforced since 0.1.0)*:

- A handler in a `@BotController` handles only exceptions raised while **that** controller handled the update. Exceptions thrown outside any controller (e.g. in a `BotFilter`) reach only `@BotControllerAdvice` handlers.
- Controller-local handlers are consulted before advice handlers; within each group the most specific exception type wins.
- If no handler matches the exception itself, its cause chain is searched (outermost cause first), as Spring MVC does. `@BotExceptionHandler(TelegramApiException.class)` therefore receives send failures that the framework wraps in a `RuntimeException`.
- An exception is routed to the handlers once per update, not once per filter.
- `@BotChatState` on the handler method (or its class) restricts it to those chat states. `@BotReplyMarkup`, `@BotClearMarkup` and `@BotParseMode` apply to its return value as for regular handlers.
- Two handlers for the same exception type and chat state in the same controller (or across advice classes) fail startup.

```java
// In a controller — handles RuntimeException thrown by this controller's handlers only
@BotExceptionHandler(RuntimeException.class)
public String onRuntimeError(RuntimeException ex, User user) {
    log.error("Error for user {}: {}", user.getId(), ex.getMessage());
    return "Something went wrong. Please try again.";
}

// In @BotControllerAdvice — global handler
@BotExceptionHandler({IllegalArgumentException.class, NullPointerException.class})
public String onBadInput(Throwable ex) {
    return "Bad input: " + ex.getMessage();
}
```

**Injectable parameters:** `Throwable` or any subtype (the matched exception — the cause, when matched through the cause chain), `User`, `Chat`, `BotRequest`, `BotResponse`, `Update`, `TelegramClient`.

---

## Parameter Annotations

All parameter annotations live in `uz.osoncode.easygram.core.bind.annotation`.

---

### @BotCommandValue

**Target:** `PARAMETER`

Injects the command token — the message text up to the first space (e.g. `"/start"`; `"/start@MyBot"` when the user addressed the bot by username).

```java
@BotCommand("/start")
public String onStart(@BotCommandValue String cmd) {
    // cmd == "/start"
    return "Command was: " + cmd;
}
```

---

### @BotTextValue

**Target:** `PARAMETER`

Injects the full raw message text. Since 0.1.0 the text is read from whichever message the update carries — message, edited message, channel post, edited channel post, business message or edited business message — instead of only `update.message`.

```java
@BotTextDefault
public String echo(@BotTextValue String text) {
    return "You said: " + text;
}
```

---

### @BotCallbackQueryData

**Target:** `PARAMETER`

Injects the callback query data string. To get the whole callback, declare a `CallbackQuery` parameter instead.

```java
@BotCallbackQuery("action_buy")
public String onBuy(@BotCallbackQueryData String data) {
    return "Action: " + data;
}
```

---

### @BotCommandQueryParam

**Target:** `PARAMETER`

Injects the argument following a command. For `/start 42`, injects `42` as the declared type. The second whitespace-separated token of the message text is converted with the framework `ObjectMapper` (`convertValue(token, type)`); further tokens are ignored.

Supported types: `String`, `Integer`, `Long`, `Boolean`, `Double`, their primitives, enums, and other types Jackson can build from a single string value. A JSON object such as `{"id":7}` is **not** parsed into a POJO — the token is a string value, so conversion fails.

When the command has no argument the parameter is `null`; for a primitive parameter (`int`, `boolean`, …) its default value (`0` / `false`) is injected instead *(since 0.1.0 — earlier versions failed with "argument type mismatch")*.

```java
// User sends: /start 42
@BotCommand("/start")
public String onDeepLink(@BotCommandQueryParam Integer referralCode) {
    return "Referred by: " + referralCode;
}

// User sends: /age 30  (or just /age → age == 0)
@BotCommand("/age")
public String onAge(@BotCommandQueryParam int age) {
    return "Age: " + age;
}
```

---

### Update-Type Parameter Annotations (0.0.2)

All annotations below are in package `uz.osoncode.easygram.core.bind.annotation`, target `PARAMETER`.

| Annotation | Injects | Available in |
|---|---|---|
| `@BotInlineQueryValue` | `String` — inline query text | `@BotInlineQuery` handlers |
| `@BotChosenInlineResultId` | `String` — chosen result ID | `@BotChosenInlineResult` handlers |
| `@BotShippingPayload` | `String` — invoice payload | `@BotShippingQuery` handlers |
| `@BotPreCheckoutPayload` | `String` — invoice payload | `@BotPreCheckoutQuery` handlers |

```java
@BotInlineQuery
public void onInline(@BotInlineQueryValue String queryText, InlineQuery query) { ... }

@BotChosenInlineResult
public void onChosen(@BotChosenInlineResultId String resultId) { ... }

@BotShippingQuery
public void onShipping(@BotShippingPayload String payload, ShippingQuery query) { ... }

@BotPreCheckoutQuery
public void onPreCheckout(@BotPreCheckoutPayload String payload, PreCheckoutQuery query) { ... }
```

---

## Response Annotations

### @BotReplyMarkup

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Attaches a pre-registered keyboard to the response by looking it up in `BotMarkupRegistry` at invocation time. Acts as a **fallback** — only applied if the return value itself carries no keyboard or markup ID (i.e. `PlainReply.withMarkup(...)` / `.withKeyboard(...)` take precedence). An explicit `.removeMarkup()` on the return value also wins over it *(since 0.1.0)*.

| Attribute | Type | Required | Description |
|---|---|---|---|
| `value` | `String` | yes | ID of a `@BotMarkup` factory. A blank value fails startup |

```java
@BotCommand("/menu")
@BotReplyMarkup("main_menu")
public String onMenu() {
    return "Here is the menu:";
}
```

Compatible with `String`, `PlainReply`, and `LocalizedReply` return types.

---

### @BotClearMarkup

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Sends a `ReplyKeyboardRemove` along with the response. Always overrides `@BotReplyMarkup`, a state-bound keyboard and any keyboard or markup ID set on the return value. In an edit-message reply it clears the inline keyboard instead.

```java
@BotCommand("/cancel")
@BotClearChatState
@BotClearMarkup
public String onCancel() {
    return "Cancelled. Keyboard removed.";
}
```

---

### @BotParseMode

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Sets the Telegram `parse_mode` field on the outgoing `SendMessage` or `EditMessageText` call.
Valid values: `"HTML"`, `"MarkdownV2"`, `"Markdown"` (legacy).

Works with all return types that produce a `SendMessage`: `String`, `PlainReply`, and `LocalizedReply`.

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String` | — **(required)** | Parse mode — `"HTML"`, `"MarkdownV2"`, or `"Markdown"` |

```java
@BotParseMode("HTML")
@BotCommand("/start")
public String start(User user) {
    return "<b>Hello, " + user.getFirstName() + "!</b>";
}

@BotParseMode("MarkdownV2")
@BotCommand("/help")
public PlainReply help() {
    return PlainReply.of("*Bold* and _italic_");
}
```

Can be combined with `@BotReplyMarkup` in any order.

All `MarkupAware` reply types also expose `.withParseMode(String)` for runtime control:

```java
return PlainReply.of("<b>text</b>").withParseMode("HTML");
return LocalizedReply.of("msg.key").withParseMode("HTML");
```

When a method has `@BotParseMode` and its return value also sets a parse mode, the annotation wins.

*Since 0.0.6*

---

## Chat State Annotations

`@BotChatState` lives in `uz.osoncode.easygram.core.chatstate`; `@BotForwardChatState` and `@BotClearChatState` live in `uz.osoncode.easygram.core.bind.annotation`. All three are in `core-api`; the default `BotChatStateService` implementation comes from `core-chatstate`.

---

### @BotChatState

**Package:** `uz.osoncode.easygram.core.chatstate`
**Target:** `METHOD`, `TYPE`

Restricts a handler to run only when the chat's current state matches one of the declared values. On a class, applies as the default for all methods in that class; a method-level annotation replaces the class-level one. Also honoured on `@BotExceptionHandler` methods, and on `@BotMarkup` methods to bind a [state keyboard](#botmarkup).

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String[]` | `{}` | States in which the handler fires. Empty = any state |

| Constant | Value | Description |
|---|---|---|
| `ANY` | `""` | "Any state" — same as an empty annotation; makes a method-level override explicit |

*Since 0.1.0* the values are normalised once per handler: blank values (including `ANY`) are dropped and duplicates removed. An annotation left with no values places no state restriction — before 0.1.0, `@BotChatState(BotChatState.ANY)` was compared as the literal state `""` and never matched.

```java
// Method-level: run only in AWAITING_PHONE state
@BotContact
@BotChatState("AWAITING_PHONE")
public String onPhone(Update update) { ... }

// Class-level: all methods default to AWAITING_NAME | AWAITING_AGE
@BotController
@BotChatState({"AWAITING_NAME", "AWAITING_AGE"})
public class RegistrationController {

    @BotTextDefault
    // inherits @BotChatState({"AWAITING_NAME", "AWAITING_AGE"}) from class
    public String onText(@BotTextValue String text) { ... }

    @BotCommand("/cancel")
    @BotChatState // empty — overrides class restriction, accepts any state
    public String onCancel() { return "Cancelled."; }
}
```

---

### @BotForwardChatState

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Transitions the chat to a new state **after** the handler method returns successfully. Ignored when the update has no chat or no `BotChatStateService` bean exists. If `@BotClearChatState` is also present, it wins.

| Attribute | Type | Required | Description |
|---|---|---|---|
| `value` | `String` | yes | State name to set. `BotForwardChatState.ANY` (`""`) clears the state |

| Constant | Value | Since | Description |
|---|---|---|---|
| `ANY` | `""` | 0.0.7 | Forward to "no state" — clears the chat state and selects no state keyboard (works since 0.1.0; 0.0.7 rejected it at startup) |

```java
@BotTextDefault
@BotChatState("STEP_1")
@BotForwardChatState("STEP_2")
public String step1(@BotTextValue String name, BotRequest request) {
    // After return: chatStateService.setState(request.getChat().getId(), "STEP_2")
    return "Got it! Now send your age.";
}
```

---

### @BotClearChatState

**Package:** `uz.osoncode.easygram.core.bind.annotation`
**Target:** `METHOD`

Clears the chat state (sets to `null`) **after** the handler method returns successfully. Ignored when the update has no chat or no `BotChatStateService` bean exists. Takes precedence over `@BotForwardChatState` on the same method.

```java
@BotCommand("/done")
@BotClearChatState
public String onDone() {
    return "Flow complete. State cleared.";
}
```

---

## Return Types

Handler methods may return any of the following types. `null` is treated as no-op (same as `void`).

| Return type | Module | Behavior |
|---|---|---|
| `void` | `core` | No message sent |
| `null` | `core` | No-op — same as `void` |
| `String` | `core` | `SendMessage` to current chat (skipped with a warning when the update has no chat). When `@BotReplyMarkup`, `@BotClearMarkup`, `@BotParseMode` or a state-bound keyboard applies, `MarkupApplicationFilter` wraps the text in a `PlainReply` first |
| `PlainReply` | `core` | `SendMessage` with optional markup, parse mode, and delivery options (since 0.0.6). Implements `MarkupAware`. Actions routed through `BotReplyActionChain` |
| `BotApiMethod<?>` | `core` | Enqueued and executed by `BotApiMethodsSenderFilter` after the chain returns |
| `Collection<BotApiMethod<?>>` | `core` | All methods enqueued and executed in order. Wildcard element types such as `List<? extends BotApiMethod<?>>` are accepted since 0.1.0 |
| `Collection<Object>` | `core` | Each element individually dispatched to matching `BotReturnTypeHandler` via `supportsElement()` |
| `LocalizedReply` | `core-i18n` | Key resolved through `BotMessageSource` (a missing key is sent as the key itself, with a warning). Implements `MarkupAware`. Actions routed through `BotReplyActionChain` (since 0.0.6) |

:::info Removed in 0.0.6
The former `PlainTextTemplate` and `LocalizedTemplate` types no longer exist. Use `PlainReply.of("Hello, {0}!", name)` or `LocalizedReply.of("msg.key", name)` with standard Java `MessageFormat` `{n}` tokens — see the [0.0.5 → 0.0.6 migration guide](./migration/0.0.5-to-0.0.6.md).
:::

### PlainReply — Fluent API

`PlainReply` is an immutable value object. All wither methods return new instances. A builder is also available.

`PlainReply` supports standard Java `MessageFormat` `{n}` positional tokens when args are provided; the framework calls `MessageFormat.format(text, args)` before sending. *(Since 0.0.6)*

```java
PlainReply.of("Hello!")                          // text only
PlainReply.of("Hi, {0}!", user.getFirstName())   // MessageFormat arg substitution (since 0.0.6)
PlainReply.of("Choose:").withMarkup("main_menu") // attach registered keyboard
PlainReply.of("Buy?").withMarkup("product_kb",   // attach keyboard with params
    Map.of("productId", "42"))
PlainReply.of("Pick:").withKeyboard(myKeyboard)  // attach ReplyKeyboard directly
PlainReply.of("Done.").removeMarkup()            // send ReplyKeyboardRemove
PlainReply.of("Updated!").withEditMessage()      // edit originating callback-query message (since 0.0.2)

// Answer callback query — reply text used as popup notification (since 0.0.5)
PlainReply.of("Confirmed!").asAnswerCallbackQuery()              // toast popup
PlainReply.of("Deleted.").asAnswerCallbackQuery().withCallbackAlert()  // alert dialog
PlainReply.of("Open page").asAnswerCallbackQuery().withCallbackUrl("https://example.com")
PlainReply.of("OK").asAnswerCallbackQuery().withCallbackCacheTime(10)

// Parse mode — inline or via @BotParseMode (since 0.0.6)
PlainReply.of("<b>Bold</b>").withParseMode("HTML")
PlainReply.of("*Bold*").withParseMode("MarkdownV2")

// Delivery options (since 0.0.6)
PlainReply.of("Silent!").withDisableNotification(true)   // send without sound
PlainReply.of("Private.").withProtectContent(true)       // disable forwarding/saving
PlainReply.of("Thread.").withMessageThreadId(123)        // post into forum topic
PlainReply.of("Reply").withReplyParameters(replyParams)  // reply to a specific message
PlainReply.of("Preview").withLinkPreviewOptions(previewOpts) // control link preview

// Builder
PlainReply.builder()
    .text("Choose:")
    .args(user.getFirstName())
    .markupId("main_menu")
    .markupParams(Map.of("page", 2))  // params for the @BotMarkup factory
    // .keyboard(myKeyboard)          // direct keyboard (wins over markupId)
    // .removeMarkup()                // send ReplyKeyboardRemove
    .parseMode("HTML")                // since 0.0.6
    .disableNotification(true)        // since 0.0.6
    .protectContent(true)             // since 0.0.6
    .messageThreadId(123)             // since 0.0.6
    .replyParameters(replyParams)     // since 0.0.6
    .linkPreviewOptions(previewOpts)  // since 0.0.6
    .editMessage(true)                // edit instead of send (since 0.0.2)
    .answerCallbackQuery(true)        // send AnswerCallbackQuery (since 0.0.5)
    .callbackAlert(true)              // showAlert=true (since 0.0.5)
    .callbackUrl("https://...")       // optional URL (since 0.0.5)
    .callbackCacheTime(10)            // cache seconds (since 0.0.5)
    .build()
```

**Wither methods summary:**

| Method | Returns | Since |
|---|---|---|
| `withMarkup(String)` | `PlainReply` | 0.0.1 |
| `withMarkup(String, Map)` | `PlainReply` | 0.0.1 |
| `withKeyboard(ReplyKeyboard)` | `PlainReply` | 0.0.1 |
| `removeMarkup()` | `PlainReply` | 0.0.1 |
| `withEditMessage()` | `PlainReply` | 0.0.2 |
| `asAnswerCallbackQuery()` | `PlainReply` | 0.0.5 |
| `withCallbackAlert()` | `PlainReply` | 0.0.5 |
| `withCallbackUrl(String)` | `PlainReply` | 0.0.5 |
| `withCallbackCacheTime(int)` | `PlainReply` | 0.0.5 |
| `withArgs(Object...)` | `PlainReply` | 0.0.6 |
| `withParseMode(String)` | `PlainReply` | 0.0.6 |
| `withDisableNotification(Boolean)` | `PlainReply` | 0.0.6 |
| `withProtectContent(Boolean)` | `PlainReply` | 0.0.6 |
| `withMessageThreadId(Integer)` | `PlainReply` | 0.0.6 |
| `withReplyParameters(ReplyParameters)` | `PlainReply` | 0.0.6 |
| `withLinkPreviewOptions(LinkPreviewOptions)` | `PlainReply` | 0.0.6 |

`withMarkup(...)`, `withKeyboard(...)` and `removeMarkup()` replace each other (setting one clears the others). `withCallbackAlert()`, `withCallbackUrl(...)` and `withCallbackCacheTime(...)` also switch on `asAnswerCallbackQuery()`. `getOptions()` returns the underlying [`ReplyOptions`](#replyoptions).

In the builder, `callbackUrl(null)` and `callbackCacheTime(null)` clear the value. *Since 0.1.0* `markupId(...)` no longer resets `markupParams` / `keyboard` set earlier on the builder, so the call order no longer matters.

### LocalizedReply — Fluent API *(core-i18n)*

Key is resolved via `BotMessageSource` using the request locale. Positional args use standard Java `MessageFormat` `{n}` tokens.

```java
LocalizedReply.of("welcome.message", user.getFirstName())
LocalizedReply.of("choose.option").withMarkup("main_menu")
LocalizedReply.of("confirm.prompt").withMarkup("confirm_kb", Map.of("id", itemId))
LocalizedReply.of("updated.text").withEditMessage()  // edit callback-query message (since 0.0.2)

// Answer callback query — resolved i18n message used as popup text (since 0.0.5)
LocalizedReply.of("action.confirmed").asAnswerCallbackQuery()
LocalizedReply.of("item.deleted").asAnswerCallbackQuery().withCallbackAlert()
LocalizedReply.of("opening.page").asAnswerCallbackQuery().withCallbackUrl("https://example.com")

// Parse mode — inline or via @BotParseMode (since 0.0.6)
LocalizedReply.of("msg.bold").withParseMode("HTML")

// Delivery options (since 0.0.6)
LocalizedReply.of("msg.silent").withDisableNotification(true)
LocalizedReply.of("msg.private").withProtectContent(true)
LocalizedReply.of("msg.thread").withMessageThreadId(123)
LocalizedReply.of("msg.reply").withReplyParameters(replyParams)
LocalizedReply.of("msg.link").withLinkPreviewOptions(previewOpts)

// Builder
LocalizedReply.builder()
    .key("welcome.message")
    .args(user.getFirstName())
    .markupId("main_menu")
    .parseMode("HTML")                // since 0.0.6
    .disableNotification(true)        // since 0.0.6
    .protectContent(true)             // since 0.0.6
    .messageThreadId(123)             // since 0.0.6
    .replyParameters(replyParams)     // since 0.0.6
    .linkPreviewOptions(previewOpts)  // since 0.0.6
    .editMessage(true)                // since 0.0.2
    .answerCallbackQuery(true)        // since 0.0.5
    .callbackAlert(true)              // showAlert=true (since 0.0.5)
    .callbackUrl("https://...")       // optional URL (since 0.0.5)
    .callbackCacheTime(10)            // cache seconds (since 0.0.5)
    .build()
```

**Wither methods summary:**

| Method | Returns | Since |
|---|---|---|
| `withMarkup(String)` | `LocalizedReply` | 0.0.1 |
| `withMarkup(String, Map)` | `LocalizedReply` | 0.0.1 |
| `withKeyboard(ReplyKeyboard)` | `LocalizedReply` | 0.0.1 |
| `removeMarkup()` | `LocalizedReply` | 0.0.1 |
| `withEditMessage()` | `LocalizedReply` | 0.0.2 |
| `asAnswerCallbackQuery()` | `LocalizedReply` | 0.0.5 |
| `withCallbackAlert()` | `LocalizedReply` | 0.0.5 |
| `withCallbackUrl(String)` | `LocalizedReply` | 0.0.5 |
| `withCallbackCacheTime(int)` | `LocalizedReply` | 0.0.5 |
| `withParseMode(String)` | `LocalizedReply` | 0.0.6 |
| `withDisableNotification(Boolean)` | `LocalizedReply` | 0.0.6 |
| `withProtectContent(Boolean)` | `LocalizedReply` | 0.0.6 |
| `withMessageThreadId(Integer)` | `LocalizedReply` | 0.0.6 |
| `withReplyParameters(ReplyParameters)` | `LocalizedReply` | 0.0.6 |
| `withLinkPreviewOptions(LinkPreviewOptions)` | `LocalizedReply` | 0.0.6 |

The builder also offers `markupParams(Map)`, `keyboard(ReplyKeyboard)` and `removeMarkup()`, and the withers combine exactly as on `PlainReply`. `LocalizedReply` has no `withArgs` — pass args to `of(key, args...)` or `builder().args(...)`.

*Since 0.1.0* `LocalizedReply.Builder` behaves like `PlainReply.Builder`: `markupId(...)` keeps earlier `markupParams` / `keyboard`, `callbackUrl(null)` no longer switches callback answering on, and `callbackCacheTime(null)` clears the value instead of throwing `NullPointerException`.

---

## Dynamic Callbacks

*(Since 0.0.4)* The dynamic callback system lets you store rich structured data server-side and route inline keyboard callbacks by a **type** discriminator, bypassing Telegram's 64-byte `callbackData` limit.

---

### BotDynamicCallbackData

**Package:** `uz.osoncode.easygram.core.dynamiccallback`

Immutable record that stores a type discriminator and an arbitrary key-value data map. Instances are stored via `BotDynamicCallbackQueryService` and retrieved by the framework when a matching callback query arrives.

```java
// Build a payload
BotDynamicCallbackData payload = BotDynamicCallbackData.builder()
    .type("product_buy")
    .put("id", 42L)
    .put("currency", "USD")
    .build();

// Access in a handler
@BotDynamicCallbackQuery("product_buy")
public String onBuy(BotDynamicCallbackData data) {
    String type = data.getType();            // "product_buy"
    Long id = (Long) data.getData().get("id"); // 42
    return "Buying product #" + id;
}
```

**API:**

```java
String getType()               // type discriminator; never null
Map<String,Object> getData()   // unmodifiable data map; never null

// Record accessors
String type()
Map<String,Object> data()

static final String ATTRIBUTE_KEY = "DYNAMIC_CALLBACK_DATA"  // BotRequest attribute key

static Builder builder()
```

**Builder methods:**

```java
Builder type(String type)                    // required — type discriminator
Builder data(Map<String,Object> data)        // replace entire data map
Builder put(String key, Object value)        // add a single entry
BotDynamicCallbackData build()
```

---

### BotDynamicCallbackQueryService

**Package:** `uz.osoncode.easygram.core.dynamiccallback`

SPI for storing and retrieving `BotDynamicCallbackData` payloads. The default in-memory implementation is auto-configured. Replace with a `@Bean` backed by Redis, JDBC, etc. for persistence across restarts.

```java
public interface BotDynamicCallbackQueryService {

    /** Looks up the payload stored under callbackData (the UUID key). Returns null if not found. */
    BotDynamicCallbackData resolve(String callbackData);

    /** Stores payload under callbackData, replacing any previous mapping. */
    void store(String callbackData, BotDynamicCallbackData payload);

    /** Removes the payload for callbackData. No-op if not found. */
    void remove(String callbackData);
}
```

```java
// Custom Redis-backed implementation
@Bean
public BotDynamicCallbackQueryService redisDynamicCallbackService(StringRedisTemplate redis) {
    return new RedisBotDynamicCallbackQueryService(redis);
}
```

---

## Model Classes

### BotRequest

**Package:** `uz.osoncode.easygram.core.model`

The per-request context object. Created once per incoming Telegram update and carried through the entire filter chain into handler methods.

```java
// Core data
Update getUpdate() // raw Telegram Update
User getUser() // resolved sender (set by BotContextSetterFilter)
Chat getChat() // resolved chat (set by BotContextSetterFilter)
TelegramClient getTelegramClient()
BotMetadata getBotMetadata() // bot id, username, token
Throwable getThrowable() // populated inside @BotExceptionHandler

// Request-scoped attribute store
void setAttribute(String key, Object value) // null value removes the key
<T> T getAttribute(String key)
<T> T getAttribute(String key, Class<T> type) // checked cast; null if absent (since 0.0.7)
Map<String,Object> getAttributes() // unmodifiable view
```

Framework-managed attribute keys are named in [`BotRequestAttributes`](#botrequestattributes).

**Sharing data between filters and handlers via attributes:**

```java
// In a BotFilter:
request.setAttribute("userId", resolvedUserId);

// In a handler or BotArgumentResolver:
Long userId = request.getAttribute("userId");
```

---

### BotResponse

**Package:** `uz.osoncode.easygram.core.model`

The per-request response accumulator. Queued `BotApiMethod` calls are executed in insertion order by `BotApiMethodsSenderFilter` after the rest of the filter chain completes.

`BotApiMethodsSenderFilter` attempts every queued method. A 4xx Bot API error (other than 429) is logged and skipped. *Since 0.1.0* a 429 (rate limit), a 5xx error or a network failure is rethrown after the remaining methods have been attempted, so it reaches the `@BotControllerAdvice` exception handlers and, if none handles it, the transport. Before 0.1.0 a 429 was swallowed like other 4xx errors.

```java
void addBotApiMethod(BotApiMethod<?> method)
void addBotApiMethods(Collection<BotApiMethod<?>> methods)
Collection<BotApiMethod<?>> getBotApiMethods() // current queue, read-only

// Response-scoped attribute store
void setAttribute(String key, Object value)
<T> T getAttribute(String key)
Map<String,Object> getAttributes()
```

**Building and queuing API calls from a filter:**

```java
@Override
public void doFilter(BotRequest request, BotResponse response, BotFilterChain chain) {
    if (!isAllowed(request.getUser())) {
        response.addBotApiMethod(
            SendMessage.builder()
                .chatId(request.getChat().getId())
                .text(" Access denied.")
                .build()
        );
        return; // do NOT call chain.doFilter — pipeline stops here
    }
    chain.doFilter(request, response);
}
```

---

### BotMetadata

**Package:** `uz.osoncode.easygram.core.model`

Bot's own registration data, filled from the `getMe` call at startup. Available via `BotRequest.getBotMetadata()`.

```java
Long getId()
String getUsername()
String getToken()
```

---

### BotMarkupContext

**Package:** `uz.osoncode.easygram.core.markup`

Carries parameters into a `@BotMarkup` factory method when the keyboard was requested with `.withMarkup(id, Map)`. Available as a method parameter in any `@BotMarkup` method.

```java
static BotMarkupContext of(Map<String,Object> params)
static BotMarkupContext empty()

<T> T get(String key)
<T> T get(String key, Class<T> type)
<T> T getOrDefault(String key, T defaultValue)
boolean has(String key)
Map<String,Object> asMap()

String REQUEST_ATTRIBUTE_KEY = "__botMarkupContext__"
```

```java
// Return value passes params:
return PlainReply.of("View product:").withMarkup("product_kb", Map.of("productId", "99"));

// Factory receives them:
@BotMarkup("product_kb")
public ReplyKeyboard productKeyboard(BotMarkupContext ctx) {
    String id = ctx.get("productId");
    return InlineKeyboardMarkup.builder()
            .keyboardRow(List.of(
                InlineKeyboardButton.builder()
                    .text(" Buy").callbackData("buy:" + id).build()
            ))
            .build();
}
```

---

### ReplyOptions

**Package:** `uz.osoncode.easygram.core.reply`
**Module:** `core-api`

Immutable record that groups all shared options for `PlainReply` and `LocalizedReply`. Both types hold a `ReplyOptions` instance and delegate all wither methods to it. *(Since 0.0.6)*

| Group | Fields |
|---|---|
| **Markup** | `markupId`, `markupParams`, `keyboard`, `removeMarkup` |
| **Behavior** | `editMessage` |
| **Callback** | `answerCallbackQuery`, `callbackAlert`, `callbackUrl`, `callbackCacheTime` |
| **Delivery** | `parseMode`, `disableNotification`, `protectContent`, `messageThreadId`, `replyParameters`, `linkPreviewOptions` |

`ReplyOptions.DEFAULTS` — singleton with all fields null / false; use as the starting point.

Each field has a `with…` method returning a new instance (`withMarkupId(String)`, `withMarkupId(String, Map)`, `withKeyboard`, `withRemoveMarkup`, `withEditMessage`, `withAnswerCallbackQuery`, `withCallbackAlert`, `withCallbackUrl`, `withCallbackCacheTime`, `withParseMode`, `withDisableNotification`, `withProtectContent`, `withMessageThreadId`, `withReplyParameters`, `withLinkPreviewOptions`). `toSendReplyOptions()` extracts the delivery subset.

Typically not used directly by application code — use the `PlainReply` / `LocalizedReply` wither methods which delegate to `ReplyOptions` internally.

---

### SendReplyOptions

**Package:** `uz.osoncode.easygram.core.returntypehandler`
**Module:** `core-api`

Immutable record carrying the delivery options subset passed from the return-type handler into `BotReplyMessageHelper` when constructing `SendMessage` or `EditMessageText` calls. *(Since 0.0.6)*

| Field | Type |
|---|---|
| `parseMode` | `String` |
| `disableNotification` | `Boolean` |
| `protectContent` | `Boolean` |
| `messageThreadId` | `Integer` |
| `replyParameters` | `ReplyParameters` |
| `linkPreviewOptions` | `LinkPreviewOptions` |

Obtained from `ReplyOptions.toSendReplyOptions()` inside the action implementations.

| Member | Description |
|---|---|
| `SendReplyOptions.NONE` | All fields `null` — no delivery options |
| `SendReplyOptions.of(String parseMode)` | Only the parse mode set |

---

### BotRequestAttributes

**Package:** `uz.osoncode.easygram.core.model`
**Module:** `core-api`

*(Since 0.0.7)* Constants for the `BotRequest` attribute keys the framework sets. Read them with `request.getAttribute(key, type)`.

| Constant | Key | Value type | Set when |
|---|---|---|---|
| `CONTROLLER_CLASS` | `"easygram.controllerClass"` | `Class<?>` | Before a controller handler method runs (the unproxied controller class) |
| `MARKUP_CONTEXT` | `BotMarkupContext.REQUEST_ATTRIBUTE_KEY` | `BotMarkupContext` | While a `@BotMarkup` factory is invoked for a reply that passed markup params |
| `DYNAMIC_CALLBACK_DATA` | `BotDynamicCallbackData.ATTRIBUTE_KEY` | `BotDynamicCallbackData` | When a `@BotDynamicCallbackQuery` handler matches |

```java
Class<?> controller = request.getAttribute(BotRequestAttributes.CONTROLLER_CLASS, Class.class);
```

---

## Extension Interfaces

All extension interfaces are registered as Spring `@Bean`s (or `@Component`s). The framework auto-collects them via `List<T>` injection.

---

### BotFilter

**Package:** `uz.osoncode.easygram.core.filter`

Intercepts every update before it reaches a handler. Analogous to a Servlet `Filter`.

```java
public interface BotFilter {

    /** Lower value = runs earlier. Default: Integer.MAX_VALUE. */
    default int getOrder() { return Integer.MAX_VALUE; }

    /** Return false to skip this filter for the current request. Default: always runs. */
    default boolean shouldFilter(BotRequest request, BotResponse response) { return true; }

    /** Call chain.doFilter(request, response) to continue; omit to short-circuit. */
    void doFilter(BotRequest request, BotResponse response, BotFilterChain chain);
}
```

`BotFilter` extends `Comparable<BotFilter>` (ordering by `getOrder()`), so filters are sorted without extra configuration. An exception thrown by a filter is routed to `@BotControllerAdvice` exception handlers only — no controller is involved yet.

```java
@Component
public class RateLimitFilter implements BotFilter {

    @Override
    public int getOrder() { return BotFilterOrder.PUBLISHING + 1; }

    @Override
    public void doFilter(BotRequest req, BotResponse res, BotFilterChain chain) {
        if (rateLimiter.tryAcquire(req.getUser().getId())) {
            chain.doFilter(req, res);
        } else {
            res.addBotApiMethod(SendMessage.builder()
                .chatId(req.getChat().getId())
                .text("Slow down!").build());
        }
    }
}
```

See [Custom Filters](./advanced/custom-filters.md) for more examples.

---

### BotArgumentResolver

**Package:** `uz.osoncode.easygram.core.argumentresolver`

Resolves custom types or annotations into handler method parameters.

```java
public interface BotArgumentResolver {

    /** Return true to claim this parameter. Called on first use; the match is cached per parameter. */
    boolean supportsParameter(java.lang.reflect.Parameter parameter);

    /** Return the resolved value. May return null for optional parameters. */
    Object resolveArgument(java.lang.reflect.Parameter parameter,
                           BotRequest request,
                           BotResponse response);
}
```

The framework invokes `supportsParameter` for each parameter and delegates to the **first matching resolver**; the match is cached per `Parameter`. Built-in resolvers handle: `Update`, `User`, `Chat`, `Message`, `CallbackQuery`, `Contact`, `Location`, `InlineQuery`, `ChosenInlineQuery`, `ShippingQuery`, `PreCheckoutQuery`, `Poll`, `PollAnswer`, `ChatMemberUpdated`, `ChatJoinRequest`, `BusinessConnection`, `BusinessMessagesDeleted`, `BotDynamicCallbackData`, `BotMarkupContext`, `TelegramClient`, `BotRequest`, `BotResponse`, `Throwable`, `Locale` (core-i18n), and all parameter annotations. Custom resolvers are ordered by `@Order`.

A parameter declared as `Optional<T>` is resolved against `T` and wrapped (`Optional.empty()` when no resolver matches or the value is `null`). A non-`Optional` parameter that no resolver supports fails the invocation with `IllegalStateException`. Custom resolvers can use `ParameterUtils.effectiveType(parameter)` (the `T` of `Optional<T>`) and `ParameterUtils.isOptional(parameter)` *(since 0.0.3)*.

```java
@Component
public class CurrentUserResolver implements BotArgumentResolver {

    @Override
    public boolean supportsParameter(Parameter p) {
        return p.getType() == AppUser.class;
    }

    @Override
    public Object resolveArgument(Parameter p, BotRequest req, BotResponse res) {
        return userService.findByTelegramId(req.getUser().getId());
    }
}
```

See [Custom Argument Resolvers](./advanced/custom-argument-resolvers.md) for more examples.

---

### BotReturnTypeHandler

**Package:** `uz.osoncode.easygram.core.returntypehandler`

Converts handler method return values into queued `BotApiMethod` calls.

```java
public interface BotReturnTypeHandler {

    /** Return true if this handler owns the return type of the given method. */
    boolean supportsReturnType(Method method);

    /**
     * Return true if this handler can dispatch a single element inside a Collection<Object>.
     * Enables mixed-collection routing — each element is dispatched independently.
     */
    default boolean supportsElement(Object element) { return false; }

    /** Process returnValue and add resulting API calls to response. */
    void handleReturnType(BotRequest request, BotResponse response, Object returnValue);

    /**
     * Annotation-aware variant — override when you need access to @BotReplyMarkup etc.
     * Default implementation delegates to the 3-arg overload.
     */
    default void handleReturnType(BotRequest request, BotResponse response,
                                  Object returnValue, Method method) {
        handleReturnType(request, response, returnValue);
    }
}
```

`BotReturnTypeHandlerFactory` collects all `BotReturnTypeHandler` beans and returns the **first** whose `supportsReturnType` returns `true`. Registration order matters — use `@Order` to control priority.

**`BotReturnTypeHandlerAdapter`** *(since 0.0.7, same package)* — abstract convenience base class implementing `BotReturnTypeHandler`. It keeps `supportsElement` returning `false` and the method-aware `handleReturnType(request, response, value, method)` delegating to the three-argument one. Subclasses implement `supportsReturnType` and `handleReturnType(request, response, value)`.

See [Custom Return-Type Handlers](./advanced/custom-return-handlers.md) for examples.

---

### BotReplyAction

**Package:** `uz.osoncode.easygram.core.returntypehandler`
**Module:** `core-api`

SPI interface for extensible Bot API method dispatch. The framework collects all `BotReplyAction` beans into a `BotReplyActionChain`, sorts them by `getOrder()`, and fires every action whose `supports()` returns `true`. *(Since 0.0.6)*

Three default actions ship in `core`:

| Class | Condition | Order |
|---|---|---|
| `SendMessageReplyAction` | Not (`callbackAlert` on a callback update) and not (`editMessage` on a callback update). Skipped with a warning when the update has no chat *(since 0.1.0)* | 10 |
| `EditMessageReplyAction` | `editMessage=true`, a callback query is present and `callbackAlert=false` | 10 |
| `AnswerCallbackQueryReplyAction` | `answerCallbackQuery=true` | 20 |

*Since 0.1.0:* `callbackAlert` suppresses the message only on callback updates — on any other update the message is still sent — and a reply on an update without a chat (inline-mode callback, inline query) no longer fails, so the callback is still answered.

The actions build their API calls with **`BotReplyMessageHelper`** (`core-api`, same package), a public static helper you can reuse in custom actions:

```java
static void addReply(BotResponse response, BotRequest request, String text, boolean editMessage,
                     ReplyKeyboard keyboard, boolean removeMarkup,
                     Optional<BotMarkupRegistry> markupRegistry, String markupId,
                     Map<String, Object> markupParams, SendReplyOptions sendOptions)

static void addCallbackAnswer(BotResponse response, BotRequest request, String text,
                              boolean showAlert, String url, Integer cacheTime)
```

With `editMessage=true`, `addReply` queues an `EditMessageText` for the callback's message. *Since 0.1.0* it targets `inline_message_id` when the callback came from an inline-mode message, and copies `linkPreviewOptions` onto the edit.

```java
public interface BotReplyAction {
    boolean supports(ReplyOptions options, BotRequest request);
    void execute(BotRequest request, BotResponse response,
                 String resolvedText, ReplyOptions options);
    default int getOrder() { return 0; }
}
```

Register a custom action as a `@Bean` to add new dispatch behaviour (e.g. pin a message, send a sticker) without modifying any existing code.

```java
@Bean
public BotReplyAction pinMessageAction() {
    return new PinMessageReplyAction();
}
```

---

### BotHandlerInvocationFilter

**Package:** `uz.osoncode.easygram.core.handler.invocation`

Intercepts handler method invocation after the dispatcher has selected a handler but before the method is called. Runs inside the inner invocation chain, distinct from the outer `BotFilter` pipeline.

```java
public interface BotHandlerInvocationFilter extends Comparable<BotHandlerInvocationFilter> {

    /** Lower value = runs earlier. Default: Integer.MAX_VALUE. */
    default int getOrder() { return Integer.MAX_VALUE; }

    /** Call chain.proceed(ctx) to continue; omit to short-circuit. */
    void invoke(BotHandlerInvocationContext ctx, BotHandlerInvocationChain chain)
            throws InvocationTargetException, IllegalAccessException;
}
```

**Built-in invocation filters (executed in this order):**

| Filter | Order constant | Purpose |
|---|---|---|
| `MethodInvocationFilter` | `METHOD_INVOCATION` (`0`) | Resolves arguments and invokes the controller method |
| `MarkupApplicationFilter` | `MARKUP_APPLICATION` (`100`) | Applies `@BotClearMarkup`/`@BotReplyMarkup`/`@BotParseMode` and the state-bound keyboard to the return value |
| `ReturnTypeDispatchFilter` | `RETURN_TYPE_DISPATCH` (`200`) | Routes the return value to the matching `BotReturnTypeHandler` |
| `ChatStateUpdateFilter` | `CHAT_STATE_UPDATE` (`300`) | Applies `@BotForwardChatState`/`@BotClearChatState` |

Invocation filters are sorted by `getOrder()` (lower runs first), so a bean that replaces a
built-in filter keeps its position. Custom filters with a negative order run before the method is
invoked (e.g. permission guards); values between the constants run at that stage; the default
(`Integer.MAX_VALUE`) runs after all built-ins.

:::caution Changed in 0.1.0
Before 0.1.0 invocation filters ran in bean registration order — `getOrder()` was ignored — and the constants were `Integer.MIN_VALUE + n`. A filter that uses the `BotHandlerInvocationFilterOrder` constants keeps its relative position; a filter returning a hard-coded number must be re-checked against the new values.
:::

---

### BotChatStateService

**Package:** `uz.osoncode.easygram.core.chatstate`

Persistence layer for per-chat state. The default `InMemoryBotChatStateService` (from `core-chatstate`) stores state in a `ConcurrentHashMap`. Replace with a custom `@Bean` backed by Redis, JDBC, or any other store.

```java
public interface BotChatStateService {

    String getState(Long chatId);
    void setState(Long chatId, String state); // throws IllegalArgumentException if state is null (since 0.0.2)
    void clearState(Long chatId);             // Added in 0.0.2 — removes state without null check

    // Enum convenience helpers
    default void setState(Long chatId, Enum<?> state) { setState(chatId, state.name()); }
    default <T extends Enum<T>> T getStateAs(Long chatId, Class<T> enumClass) { ... }
}
```

```java
// Custom Redis-backed implementation
@Bean
public BotChatStateService redisChatStateService(StringRedisTemplate redis) {
    return new RedisBotChatStateService(redis);
}
```

With `micrometer-core` and a `MeterRegistry` bean present, the in-memory service records the counters `easygram.chatstate.get` (tag `result=hit|miss`), `easygram.chatstate.set` and `easygram.chatstate.clear`.

See [Chat State Backends](./advanced/chat-state-backends.md) for examples.

---

### BotUpdatePublisher

**Package:** `uz.osoncode.easygram.messaging`

SPI for publishing raw Telegram updates to a message broker. Implement and register as a `@Bean` to integrate with any broker. The `messaging-api` module ships two ready-made implementations, `KafkaBotUpdatePublisher` and `RabbitBotUpdatePublisher`, activated by `easygram.messaging.producer.type=KAFKA` or `RABBIT` (each needs its broker client on the classpath). Both send the update serialized as a JSON string.

The `BotUpdatePublishingFilter` (order `BotFilterOrder.PUBLISHING`) calls the publisher. It is registered only when a `BotUpdatePublisher` bean exists and `easygram.update.transport` is not a consumer transport (`KAFKA_CONSUMER`, `RABBIT_CONSUMER`).

```java
public interface BotUpdatePublisher {
    void publish(Update update);
}
```

```java
@Component
public class MyCustomPublisher implements BotUpdatePublisher {
    @Override
    public void publish(Update update) {
        // send to your broker
    }
}
```

---

### BotHandlerConditionContributor

**Package:** `uz.osoncode.easygram.core.handler`

Contributes additional match conditions to every handler at startup. Register as a `@Bean`. Useful for permission annotations, feature flags, or other cross-cutting routing concerns.

```java
@FunctionalInterface
public interface BotHandlerConditionContributor {
    List<BotHandlerCondition> contribute(Method method, Object bean);
}
```

```java
@Component
public class RequiresAdminContributor implements BotHandlerConditionContributor {

    @Override
    public List<BotHandlerCondition> contribute(Method method, Object bean) {
        if (!method.isAnnotationPresent(RequiresAdmin.class)) return List.of();
        return List.of(request -> adminService.isAdmin(request.getUser().getId()));
    }
}
```

---

### BotStartTrigger

**Package:** `uz.osoncode.easygram.core.trigger`

Executed once at application startup after the bot's own `User` object and `TelegramClient` become available. Use for initial setup — registering webhook, sending notifications, etc.

Since **0.0.7**, `BotStartTrigger` is a `@FunctionalInterface` — you can define it as a lambda in any `@Bean` method.

```java
@FunctionalInterface
public interface BotStartTrigger {
    void execute(User bot, TelegramClient telegramClient);
}
```

**Class-based (all versions):**

```java
@Component
public class RegisterCommandsTrigger implements BotStartTrigger {

    @Override
    public void execute(User bot, TelegramClient client) {
        client.execute(SetMyCommands.builder()
            .command(BotCommand.builder().command("/start").description("Start the bot").build())
            .command(BotCommand.builder().command("/help").description("Help").build())
            .build());
    }
}
```

**Lambda-style (since 0.0.7):**

```java
@Configuration
public class BotStartupConfig {

    @Bean
    public BotStartTrigger registerCommandsTrigger() {
        return (bot, client) -> client.execute(
            SetMyCommands.builder()
                .command(BotCommand.builder().command("/start").description("Start").build())
                .build());
    }

    @Bean
    public BotStartTrigger logBotInfoTrigger() {
        return (bot, client) -> log.info("Bot started: @{} (id={})", bot.getUserName(), bot.getId());
    }
}
```

Multiple `BotStartTrigger` beans are all executed at startup — there is no ordering constraint between them.

---

### BotHandler

**Package:** `uz.osoncode.easygram.core.handler`

Low-level update processing strategy. The framework auto-discovers and uses `@BotController` methods via built-in `BotHandler` implementations. Only implement this interface directly for advanced custom routing that cannot be expressed with handler annotations.

```java
public interface BotHandler extends Comparable<BotHandler> {

    /** Lower value = evaluated first. Default: Integer.MAX_VALUE. */
    default int getOrder() { return Integer.MAX_VALUE; }

    /** Return true if this handler can process the given request. */
    boolean supports(BotRequest botRequest);

    /** Process the update and populate the response. */
    void handle(BotRequest botRequest, BotResponse botResponse)
            throws InvocationTargetException, IllegalAccessException;

    /** Human-readable description for logging. */
    String info();
}
```

---

### BotHandlerCondition

**Package:** `uz.osoncode.easygram.core.handler`

Functional predicate that decides whether a handler should process a given request. The framework provides two built-in conditions: `BotMetaDataCondition` (annotation matching) and `BotChatStateCondition` (state guard). Custom conditions are contributed via `BotHandlerConditionContributor`.

```java
@FunctionalInterface
public interface BotHandlerCondition {
    boolean matches(BotRequest botRequest);
}
```

```java
// Ad-hoc usage — requires admin
BotHandlerCondition adminOnly =
    request -> adminService.isAdmin(request.getUser().getId());
```

---

### BotInlineQueryMatcher

**Package:** `uz.osoncode.easygram.core.handler.inlinequery`

Strategy for matching `@BotInlineQuery` annotation values against an incoming inline-query update. The default implementation does exact-text comparison. When i18n is enabled (`core-i18n` plus `easygram.i18n.enabled=true`), a locale-aware implementation is registered that treats values as message-bundle keys.

```java
@FunctionalInterface
public interface BotInlineQueryMatcher {

    /**
     * Returns true if the inline query matches at least one annotation value.
     * An empty values array means "match all" — this method is not called in that case.
     */
    boolean matches(String[] values, BotRequest request);
}
```

```java
// Custom case-insensitive matcher
@Bean
public BotInlineQueryMatcher caseInsensitiveMatcher() {
    return (values, request) -> {
        String query = request.getUpdate().getInlineQuery().getQuery();
        return Arrays.stream(values).anyMatch(v -> query.equalsIgnoreCase(v));
    };
}
```

---

### BotReplyButtonMatcher

**Package:** `uz.osoncode.easygram.core.handler.message.replybutton`

Strategy for matching `@BotReplyButton` annotation values against an incoming message text. The default implementation does exact-text comparison. When i18n is enabled, values are resolved as message-bundle keys per user locale.

```java
@FunctionalInterface
public interface BotReplyButtonMatcher {

    /**
     * Returns true if the incoming message text matches one of the annotation values.
     */
    boolean matches(String[] values, BotRequest request);
}
```

```java
@Bean
public BotReplyButtonMatcher trimmedMatcher() {
    return (values, request) -> {
        String text = request.getUpdate().getMessage().getText().trim();
        return Arrays.asList(values).contains(text);
    };
}
```

---

### BotMarkupRegistry

**Package:** `uz.osoncode.easygram.core.markup`

Registry that maps markup IDs (and chat-state names) to keyboard factory functions. Populated at startup by scanning `@BotMarkup` methods. The default implementation is `InMemoryBotMarkupRegistry`. Override with a custom `@Bean` for distributed or database-backed registries.

```java
public interface BotMarkupRegistry {

    /** Register a factory under an ID. */
    void register(String id, Function<BotRequest, ReplyKeyboard> factory);

    /** Resolve the keyboard for id using the given request context (may be null for static markups). */
    ReplyKeyboard resolve(String id, BotRequest request);

    /** Null-safe variant of resolve (since 0.0.7). */
    default Optional<ReplyKeyboard> resolveOptional(String id, BotRequest request) { ... }

    /** Returns true if an ID is registered. */
    boolean contains(String id);

    /** Register as the default keyboard for a chat state (called by BotMarkupLoader). */
    default void registerForState(String state, Function<BotRequest, ReplyKeyboard> factory) {}

    /** Resolve the keyboard registered as default for the given chat state. */
    default ReplyKeyboard resolveByState(String state, BotRequest request) { return null; }
}
```

---

### MarkupAware

**Package:** `uz.osoncode.easygram.core.markup`

Marker interface implemented by all reply types that support carrying markup: `PlainReply` and `LocalizedReply`. Enables the framework to apply markup to any return type uniformly.

**Markup resolution precedence:**
1. `@BotClearMarkup` on the method — sends `ReplyKeyboardRemove`; overrides everything
2. `isRemoveMarkup()` set by the handler (`.removeMarkup()`) — overrides every fallback below *(since 0.1.0; before, `@BotReplyMarkup` or a state keyboard could replace it)*
3. `getKeyboard()` non-null — attached directly, no registry lookup
4. `getMarkupId()` non-null — registry lookup, optionally with `getMarkupParams()` forwarded via `BotMarkupContext`
5. `@BotReplyMarkup` annotation — fallback; only applied when neither keyboard nor markup ID is set
6. State-bound keyboard (`@BotMarkup` + `@BotChatState`) for the forwarded or current chat state — last fallback; not applied with `@BotClearChatState`, and in edit-message replies only if it is an `InlineKeyboardMarkup`

`@BotParseMode` is applied after markup resolution and replaces any parse mode set on the return value.

```java
public interface MarkupAware {
    String getMarkupId();
    default Map<String, Object> getMarkupParams() { return null; }
    default ReplyKeyboard getKeyboard() { return null; }
    boolean isRemoveMarkup();
    default boolean isEditMessage() { return false; }   // true = edit callback-query message (since 0.0.2)
    default String getParseMode() { return null; }      // since 0.0.6

    MarkupAware withMarkup(String markupId);
    MarkupAware withMarkup(String markupId, Map<String, Object> params);
    MarkupAware withKeyboard(ReplyKeyboard keyboard);
    MarkupAware removeMarkup();
    default MarkupAware withParseMode(String parseMode) { return this; }  // since 0.0.6
}
```

---

## i18n Services *(core-i18n)*

All i18n services live in `uz.osoncode.easygram.core.i18n` and are auto-configured by `BotI18nAutoConfiguration` when `core-i18n` is on the classpath **and** `easygram.i18n.enabled=true` (default `false`). All are `@ConditionalOnMissingBean` — override any with your own `@Bean`.

The auto-configuration also registers `BotLocaleSetterFilter` (order `Integer.MIN_VALUE + 100`), which puts the resolved locale into Spring's `LocaleContextHolder` for the rest of the chain, and a `Locale` argument resolver for handler parameters.

---

### BotLocaleResolver

Resolves the `Locale` for a given `BotRequest`. The default implementation (`UserLanguageCodeLocaleResolver`) uses the `language_code` field from the Telegram `User` object and falls back to `easygram.i18n.default-locale`.

```java
public interface BotLocaleResolver {
    Locale resolve(BotRequest request);
}
```

```java
// Custom: resolve from a database user preference
@Bean
public BotLocaleResolver dbLocaleResolver(UserRepository users) {
    return request -> users.findLocale(request.getUser().getId());
}
```

---

### BotMessageSource

Locale-aware wrapper around Spring's `MessageSource` (a concrete class, not an interface). Inject wherever you need to look up i18n messages outside of a handler return type. When a key is missing, `getMessage` logs a warning and returns the key itself.

```java
public class BotMessageSource {

    String getMessage(String code, BotRequest request, Object... args);
    String getMessage(String code, Locale locale, Object... args);
    String getOrDefault(String code, String defaultMessage, BotRequest request, Object... args);
    Locale resolveLocale(BotRequest request);
}
```

```java
@BotController
@RequiredArgsConstructor
public class NotifyController {

    private final BotMessageSource messageSource;
    private final TelegramClient telegramClient;

    @BotCommand("/notify")
    public void onNotify(BotRequest request) {
        String text = messageSource.getMessage("notification.ready", request);
        telegramClient.execute(
            SendMessage.builder().chatId(request.getChat().getId()).text(text).build()
        );
    }
}
```

---

### BotKeyboardFactory

**Package:** `uz.osoncode.easygram.core.i18n.keyboard`

Fluent factory for building localized inline and reply keyboards. Inject into `@BotConfiguration` markup factory methods or any Spring bean.

#### Inline keyboard builder

```java
// Start a builder scoped to the request locale
BotKeyboardFactory.InlineKeyboardBuilder builder = factory.inline(request);
// Or: factory.inline(locale)

builder
    .row("btn.yes", "btn.no") // each code is the label key AND the callbackData
    .row(myCustomButton)
    .build(); // → InlineKeyboardMarkup
```

`.row(String... buttonCodes)` — one button per code: the label is resolved from the message bundle and the same code is sent as `callbackData` (since 0.0.6; earlier versions took alternating key/callback pairs). To use a different callback value, build the button with `inlineButton(code, callbackData, request)` and pass it to `.row(InlineKeyboardButton...)`.

#### Reply keyboard builder

```java
BotKeyboardFactory.ReplyKeyboardBuilder builder = factory.reply(request);

builder
    .row("btn.option1", "btn.option2") // message keys → resolved to localized button labels
    .row("btn.cancel")
    .resizeKeyboard(true) // default: true
    .oneTimeKeyboard(false) // default: false
    .build(); // → ReplyKeyboardMarkup
```

#### Single button factories

```java
InlineKeyboardButton btn = factory.inlineButton("btn.details", "cb_details", request);
KeyboardButton btn = factory.replyButton("btn.share_contact", request);

// Dynamic inline buttons — stores payload via BotDynamicCallbackQueryService (since 0.0.4)
InlineKeyboardButton dynBtn = factory.dynamicInlineButton(
    "btn.buy",
    BotDynamicCallbackData.builder().type("product_buy").put("id", productId).build(),
    request);

// Or with explicit Locale
InlineKeyboardButton dynBtn = factory.dynamicInlineButton(
    "btn.buy",
    BotDynamicCallbackData.builder().type("product_buy").put("id", productId).build(),
    locale);

// Assemble pre-built buttons without a builder
InlineKeyboardMarkup markup = factory.inlineMarkup(
    factory.inlineRow(btn, dynBtn));
```

`dynamicInlineButton(...)` and `dynamicRow(...)` throw `IllegalStateException` when no `BotDynamicCallbackQueryService` bean exists.

#### InlineKeyboardBuilder — dynamic rows

```java
// Dynamic row — stores payloads, generates UUID keys automatically (since 0.0.4)
keyboardFactory.inline(request)
    .dynamicRow("btn.buy", BotDynamicCallbackData.builder().type("buy").put("id", 1L).build())  // one button
    .dynamicRow(                                                                               // several buttons
        BotKeyboardFactory.entry("btn.buy",  BotDynamicCallbackData.builder().type("buy").put("id", 1L).build()),
        BotKeyboardFactory.entry("btn.view", BotDynamicCallbackData.builder().type("view").put("id", 1L).build())
    )
    .build();
```

**Example — localized markup factory:**

```java
@BotConfiguration
@RequiredArgsConstructor
public class LocalizedMarkups {

    private final BotKeyboardFactory keyboardFactory;

    @BotMarkup("main_menu")
    public ReplyKeyboard mainMenu(BotRequest request) {
        return keyboardFactory.reply(request)
                .row("menu.catalog", "menu.cart", "menu.profile")
                .row("menu.support")
                .build();
    }

    @BotMarkup("confirm_kb")
    public ReplyKeyboard confirmKeyboard(BotRequest request) {
        return keyboardFactory.inline(request)
                .row("confirm.yes", "confirm.no")   // callbackData = "confirm.yes" / "confirm.no"
                .build();
    }
}
```

---

## Provider Interfaces

All provider interfaces are `@FunctionalInterface`s. The core providers live in `uz.osoncode.easygram.core.provider` (`core-api`); the long-polling and broker providers live in their own modules, noted per section. Register a Spring `@Bean` of any provider type to replace the default implementation.

---

### EasygramTelegramClientProvider

Supplies the `TelegramClient` used to send API replies. Override to use a custom HTTP client, proxy, or test stub.

```java
@FunctionalInterface
public interface EasygramTelegramClientProvider {
    /** Create or return a TelegramClient for the given bot token. */
    TelegramClient provide(String botToken);
}
```

```java
@Bean
public EasygramTelegramClientProvider easygramTelegramClientProvider() {
    return botToken -> new OkHttpTelegramClient(
            customObjectMapper(),
            customHttpClient(),
            botToken,
            TelegramUrl.DEFAULT_URL);
}
```

---

### EasygramOkHttpClientProvider

Supplies the `OkHttpClient` for all outbound Telegram API calls. Override to configure timeouts, interceptors, TLS, or a proxy. The default is a plain `new OkHttpClient()`.

*Since 0.1.0* the long-polling transport checks the client's read and call timeouts: if either is shorter than the `getUpdates` poll timeout (`easygram.update.long-polling.timeout-seconds` by default) + 15 s, it polls with a derived client (same connection pool and interceptors) whose timeout is long enough. A timeout of `0` (no timeout) is left alone.

```java
@FunctionalInterface
public interface EasygramOkHttpClientProvider {
    OkHttpClient provide();
}
```

```java
@Bean
public EasygramOkHttpClientProvider easygramOkHttpClientProvider() {
    OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(new LoggingInterceptor())
            .build();
    return () -> client;
}
```

---

### EasygramObjectMapperProvider

Supplies the Jackson `ObjectMapper` for Telegram API payload serialisation. Override to register custom modules or configure naming strategy.

```java
@FunctionalInterface
public interface EasygramObjectMapperProvider {
    ObjectMapper provide();
}
```

```java
@Bean
public EasygramObjectMapperProvider easygramObjectMapperProvider() {
    ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    return () -> mapper;
}
```

---

### EasygramExecutorServiceProvider

Supplies the `ExecutorService` for processing incoming updates. Override to control thread-pool size, naming, or rejection policy.

```java
@FunctionalInterface
public interface EasygramExecutorServiceProvider {
    ExecutorService provide();
}
```

```java
@Bean
public EasygramExecutorServiceProvider easygramExecutorServiceProvider() {
    ExecutorService executor = Executors.newFixedThreadPool(4,
            new ThreadFactoryBuilder().setNameFormat("bot-worker-%d").build());
    return () -> executor;
}
```

> **Important:** always return the same `ExecutorService` instance on every call — the framework calls `provide()` once at startup and shuts it down when the context closes.

---

### EasygramTelegramUrlProvider

Supplies the Telegram API base URL. Override to point the bot at a local Bot API server.

```java
@FunctionalInterface
public interface EasygramTelegramUrlProvider {
    TelegramUrl provide();
}
```

```java
@Bean
public EasygramTelegramUrlProvider easygramTelegramUrlProvider() {
    TelegramUrl url = TelegramUrl.builder()
            .schema("http").host("localhost").port(8081).testServer(false)
            .build();
    return () -> url;
}
```

When no custom bean is present, the default provider builds the URL from the [`easygram.telegram-url.*`](#telegram-api-url) properties if `easygram.telegram-url.host` is set, and otherwise returns `TelegramUrl.DEFAULT_URL`.

---

### EasygramKafkaProducerFactoryProvider

**Package:** `uz.osoncode.easygram.messaging.kafka.provider`
**Module:** `messaging-api`

Supplies the `ProducerFactory<String, String>` used to create Kafka producers when publishing updates. Override to customise SSL, interceptors, or other producer properties. The publisher sends the update ID as key and the update JSON as a `String` value, so keep `StringSerializer` for both. *(Since 0.0.6)*

```java
@FunctionalInterface
public interface EasygramKafkaProducerFactoryProvider {
    ProducerFactory<String, String> provide();
}
```

```java
@Bean
public EasygramKafkaProducerFactoryProvider easygramKafkaProducerFactoryProvider() {
    return () -> {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        return new DefaultKafkaProducerFactory<>(props);
    };
}
```

Registered with `@ConditionalOnMissingBean` — the default wraps Spring Boot's auto-configured `ProducerFactory` (configured with `spring.kafka.*`). The topic comes from `easygram.messaging.kafka.topic`.

---

### EasygramKafkaTemplateProvider

**Package:** `uz.osoncode.easygram.messaging.kafka.provider`
**Module:** `messaging-api`

Supplies the `KafkaTemplate` that `KafkaBotUpdatePublisher` sends with. The default builds one `KafkaTemplate` from `EasygramKafkaProducerFactoryProvider`.

```java
@FunctionalInterface
public interface EasygramKafkaTemplateProvider {
    KafkaTemplate<String, String> provide();
}
```

---

### EasygramKafkaConsumerFactoryProvider

**Package:** `uz.osoncode.easygram.messaging.kafka.provider`
**Module:** `messaging-api`

Supplies the `ConsumerFactory<Object, Object>` used when creating the programmatic Kafka listener container. Override to customise SSL or other consumer properties. The listener reads each record value with `toString()` and parses it as JSON, so the value deserializer must yield the JSON text (use `StringDeserializer`). The group ID is set on the container from `easygram.messaging.kafka.group-id`. *(Since 0.0.6)*

```java
@FunctionalInterface
public interface EasygramKafkaConsumerFactoryProvider {
    ConsumerFactory<Object, Object> provide();
}
```

```java
@Bean
public EasygramKafkaConsumerFactoryProvider easygramKafkaConsumerFactoryProvider() {
    return () -> {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "my-bot-group");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        return new DefaultKafkaConsumerFactory<>(props);
    };
}
```

Registered with `@ConditionalOnMissingBean` — the default wraps Spring Boot's auto-configured `ConsumerFactory` (configured with `spring.kafka.*`). The topic and group ID come from `easygram.messaging.kafka.*`.

---

### EasygramRabbitConnectionFactoryProvider

**Package:** `uz.osoncode.easygram.messaging.rabbit.provider`
**Module:** `messaging-api`

Supplies the RabbitMQ `ConnectionFactory` used when creating the programmatic listener container and the `RabbitTemplate` for publishing. Override to customise host, port, virtual host, TLS, or AMQP connection tuning. *(Since 0.0.6)*

```java
@FunctionalInterface
public interface EasygramRabbitConnectionFactoryProvider {
    ConnectionFactory provide();
}
```

```java
@Bean
public EasygramRabbitConnectionFactoryProvider easygramRabbitConnectionFactoryProvider() {
    return () -> {
        CachingConnectionFactory factory = new CachingConnectionFactory("rabbitmq.example.com");
        factory.setPort(5672);
        factory.setUsername("bot");
        factory.setPassword("secret");
        factory.setVirtualHost("/bots");
        return factory;
    };
}
```

Registered with `@ConditionalOnMissingBean` — the default wraps Spring Boot's auto-configured `ConnectionFactory` (configured with `spring.rabbitmq.*`). Exchange, queue and routing key come from `easygram.messaging.rabbit.*`.

---

### EasygramRabbitTemplateProvider

**Package:** `uz.osoncode.easygram.messaging.rabbit.provider`
**Module:** `messaging-api`

Supplies the `RabbitTemplate` that `RabbitBotUpdatePublisher` sends with. The default builds one `RabbitTemplate` from `EasygramRabbitConnectionFactoryProvider`.

```java
@FunctionalInterface
public interface EasygramRabbitTemplateProvider {
    RabbitTemplate provide();
}
```

---

### Long-polling providers

**Package:** `uz.osoncode.easygram.longpolling.provider`
**Module:** `longpolling`

Used only when `easygram.update.transport=LONG_POLLING`. Each is registered with `@ConditionalOnMissingBean`.

| Provider | Signature | Default |
|---|---|---|
| `EasygramGetUpdatesGeneratorProvider` | `Function<Integer, GetUpdates> provide()` — maps the last update ID to the next `GetUpdates` request | `offset + 1`, `limit` and `timeout` from `easygram.update.long-polling.*`. A custom provider bypasses those properties |
| `EasygramBackOffProvider` | `BackOff provide()` (telegrambots long-polling `BackOff`) | `ExponentialBackOff` |
| `EasygramScheduledExecutorServiceProvider` | `ScheduledExecutorService provide()` — runs the polling loop | Single-threaded scheduled executor |

---

## Advanced SPI

These types are used internally or by advanced framework extensions.

---

### BotMetaDataResolver

**Package:** `uz.osoncode.easygram.core.handler.metadataresolver`

Generic strategy for matching a specific handler annotation against an incoming `BotRequest`. Each implementation binds to one annotation type `T` and encodes the matching logic.

```java
public interface BotMetaDataResolver<T extends Annotation> {
    /** Returns the annotation type this resolver handles. */
    Class<T> getAnnotationType();

    /** Returns true if this annotation's handler should handle the given request. */
    boolean support(BotRequest botRequest, T annotation);
}
```

Two sub-interfaces partition resolvers into two registries:

| Interface | Purpose |
|---|---|
| `BotMetaDataSpecResolver<T>` | Specific/non-default resolvers — used with explicit match criteria (e.g. `@BotCommand("/start")`) |
| `BotMetaDataDefaultResolver<T>` | Default/fallback resolvers — consulted only when no specific resolver matches (e.g. `@BotDefaultCommand`) |

Implement and register as a `@Bean` to support custom routing annotations.

---

### BotMethodHandlerFactory

**Package:** `uz.osoncode.easygram.core.handler`
**Module:** `core`

Factory that turns each annotated controller method into a `BotMethodHandler` at startup. The default, `DefaultBotMethodHandlerFactory`, builds the match conditions (annotation, chat state, `BotHandlerConditionContributor`s) and wires the invocation filters sorted by `getOrder()`. Declare your own bean to change handler construction.

```java
public interface BotMethodHandlerFactory {
    <T extends Annotation> BotMethodHandler create(
            Method method,
            Object bean,
            BotMetaDataResolver<T> resolver,
            BotChatState effectiveChatState,   // method-level, else class-level, else null
            int order,
            boolean hasChatStateRestriction);
}
```

*Since 0.1.0* `BotMethodHandler` has a 7-argument constructor with a trailing `boolean catchAll`. The default factory sets it for `@BotDefaultHandler` and for any routing annotation whose `String[] value()` is empty (e.g. `@BotCommand()`, `@BotText()`, `@BotCallbackQuery()`, `@BotInlineQuery()`), so specific mappings sort before catch-all ones at equal order. The 6-argument constructor remains and passes `false`.

---

### BotMarkupFactory

**Package:** `uz.osoncode.easygram.core.markup`
**Module:** `core`

Turns each `@BotMarkup` method into the `Function<BotRequest, ReplyKeyboard>` stored in `BotMarkupRegistry`. The default, `DefaultBotMarkupFactory`, resolves the method's parameters with the regular argument resolvers. Declare your own bean to change how markup methods are invoked.

```java
public interface BotMarkupFactory {
    Function<BotRequest, ReplyKeyboard> create(Object bean, Method method);
}
```

---

### BotHandlerInvocationContext

**Package:** `uz.osoncode.easygram.core.handler.invocation`

Mutable context passed through the `BotHandlerInvocationFilter` chain for a single handler method execution.

```java
BotRequest getRequest()    // the current bot request
BotResponse getResponse()  // the mutable response
Method getMethod()         // the handler method being invoked
Object getBean()           // the controller bean owning the method
Object getReturnValue()    // value produced by the method (null before MethodInvocationFilter sets it)
void setReturnValue(Object value)  // allows filters to transform the return value
```

---

### BotHandlerException

**Package:** `uz.osoncode.easygram.core.exception`

Unchecked exception thrown when a bot handler method cannot be invoked via reflection. Wraps the underlying cause so it propagates through the dispatch chain without checked exception declarations.

```java
public class BotHandlerException extends RuntimeException {
    public BotHandlerException(String message, Throwable cause) { ... }
}
```

---

### BotConfigurer

**Package:** `uz.osoncode.easygram.core.bot`

Immutable record that carries shared infrastructure objects available to framework components at startup. Inject this record to inspect the active transport type or access the shared `ObjectMapper`.

```java
public record BotConfigurer(
    ObjectMapper objectMapper,   // shared Jackson ObjectMapper
    BotTransportType transportType  // active transport (LONG_POLLING, WEBHOOK, etc.)
) {}
```

```java
@Component
@RequiredArgsConstructor
public class MyComponent {
    private final BotConfigurer botConfigurer;

    public void init() {
        if (botConfigurer.transportType() == BotTransportType.LONG_POLLING) {
            // long-polling specific setup
        }
    }
}
```

---

### BotTransportType

**Package:** `uz.osoncode.easygram.core.bot`

Enumerates the supported update-delivery transports. Set via `easygram.update.transport`.

| Constant | Since | Description |
|---|---|---|
| `LONG_POLLING` | 0.0.1 | Bot repeatedly calls `getUpdates` (default — omit `update` block entirely) |
| `WEBHOOK` | 0.0.1 | Telegram pushes updates to an HTTPS endpoint |
| `KAFKA_CONSUMER` | 0.0.7 | Updates are consumed from a Kafka topic that a producer bot publishes to (`easygram.messaging.kafka.*`) |
| `RABBIT_CONSUMER` | 0.0.7 | Updates are consumed from a RabbitMQ queue that a producer bot publishes to (`easygram.messaging.rabbit.*`) |
| `NONE` | 0.0.7 | No transport is started; the application feeds updates itself (custom source, test harness) |

Publishing to a broker (`easygram.messaging.producer.type`) is independent of this setting.

---



## Observability *(core-observability)*

Auto-configured when `core-observability` is on the classpath via `BotActuatorAutoConfiguration` (needs Spring Boot Actuator and a `Bot` bean) and `ObservabilityAutoConfiguration` (needs an `ObservationRegistry` bean).

| Component | Description |
|---|---|
| `BotHealthIndicator` | Actuator health contributor — `UNKNOWN` (with a `reason`) until the bot's `getMe` metadata is loaded, then `UP` with `id`, `username`, `firstName` and `transport` details. It reports startup state, not live connectivity |
| `BotInfoContributor` | Actuator `/info` endpoint — adds an `easygram` section with the bot's `id`, `username`, `firstName` and active `transport` |
| `BotObservabilityFilter` | `BotFilter` at `BotFilterOrder.OBSERVATION` — wraps every update in a Micrometer observation named `easygram.update` (low-cardinality tags `update.type`, `transport.type`; high-cardinality `user.id`, `chat.id`) and, since 0.0.7, increments the `easygram.handler.errors` counter (tag `exception` = exception class simple name) when a `MeterRegistry` bean exists. *Since 0.1.0* the observation is the current one while the rest of the chain runs, so handler code, the Telegram client and broker publishers create child spans and logs carry its trace ID. |

*Since 0.1.0* the health indicator and info contributor are actually registered: `BotActuatorAutoConfiguration` now runs after the transport auto-configurations that define the `Bot` bean. In earlier versions its `Bot` condition was evaluated too early and neither bean appeared.

All three beans are `@ConditionalOnMissingBean` — replace any with a custom `@Bean`.

---

## Filter Order Constants

**Class:** `BotFilterOrder` (`uz.osoncode.easygram.core.filter`)

| Constant | Value | Built-in filter |
|---|---|---|
| `MDC_CONTEXT` | `Integer.MIN_VALUE` | Sets `bot.update.id` and `bot.transport` MDC keys |
| `CONTEXT_SETTER` | `MIN_VALUE + 1` | Sets `User` and `Chat` on `BotRequest`; enriches MDC |
| `OBSERVATION` | `MIN_VALUE + 2` | Micrometer observation span (core-observability) |
| `API_SENDER` | `MIN_VALUE + 3` | Executes queued `BotApiMethod` calls via `TelegramClient` |
| `PUBLISHING` | `MIN_VALUE + 1000` | Forwards update to message broker (messaging-api) |
| *(custom default)* | `MAX_VALUE` | Default for user-defined filters — runs last |

`core-i18n` adds `BotLocaleSetterFilter` at `Integer.MIN_VALUE + 100` (no constant), between `API_SENDER` and `PUBLISHING`.

Custom filters that need to run **after** the context is set and the sender is wrapped but **before** the handler can use any value above `API_SENDER` — for example `0`, `100`, or the default `Integer.MAX_VALUE`. Choose a value below `PUBLISHING` only if the filter must also run before broker publishing (a `forward-only` publisher stops the chain there).

---

## Invocation Filter Order Constants

**Class:** `BotHandlerInvocationFilterOrder` (`uz.osoncode.easygram.core.handler.invocation`)

| Constant | Value | Built-in filter |
|---|---|---|
| `METHOD_INVOCATION` | `0` | Resolves args and invokes the controller method |
| `MARKUP_APPLICATION` | `100` | Applies `@BotReplyMarkup` / `@BotClearMarkup` to return value |
| `RETURN_TYPE_DISPATCH` | `200` | Routes return value to `BotReturnTypeHandler` |
| `CHAT_STATE_UPDATE` | `300` | Applies `@BotForwardChatState` / `@BotClearChatState` |

Use a negative order to run before the handler method, a value between two constants to run
at that stage, or keep the default `Integer.MAX_VALUE` to run after all built-ins.

These values apply since 0.1.0; earlier versions used `Integer.MIN_VALUE` + 0…3 and ignored `getOrder()` (see [BotHandlerInvocationFilter](#bothandlerinvocationfilter)).

---

## Configuration Properties

### Required

```yaml
easygram:
  token: YOUR_BOT_TOKEN # From @BotFather — required for all transports
```

### Transport

```yaml
easygram:
  update:
    transport: LONG_POLLING   # Default — omit block entirely for long-polling
                              # Options: LONG_POLLING | WEBHOOK | KAFKA_CONSUMER | RABBIT_CONSUMER | NONE
```

`KAFKA_CONSUMER`, `RABBIT_CONSUMER` and `NONE` exist since 0.0.7 — see [BotTransportType](#bottransporttype).

### Telegram API URL

*(Since 0.0.6)* Optional. Used by the default `EasygramTelegramUrlProvider` only when `host` is set; otherwise the public Bot API URL (`TelegramUrl.DEFAULT_URL`) is used. A custom `EasygramTelegramUrlProvider` bean ignores these properties.

```yaml
easygram:
  telegram-url:
    schema: http        # e.g. a local Bot API server
    host: localhost
    port: 8081
    test-server: false  # true = Telegram test environment
```

### Long-Polling

*(Since 0.0.7)* Used by the default `EasygramGetUpdatesGeneratorProvider`; a custom provider bean bypasses them. Back-off between failed polls is handled by `EasygramBackOffProvider`.

```yaml
easygram:
  update:
    long-polling:
      limit: 100           # updates per getUpdates call, 1–100 (default 100)
      timeout-seconds: 50  # long-poll timeout in seconds, >= 0 (default 50)
```

### Webhook

```yaml
easygram:
  update:
    transport: WEBHOOK
    webhook:
      url: https://my-bot.example.com/webhook # Required — publicly reachable URL; must start with https://
      path: /webhook                           # Local handler path (default: /webhook)
      secret-token: ${WEBHOOK_SECRET}          # Recommended — validates Telegram requests
      require-secret-token: false              # true → fail fast at startup if secret-token is blank (since 0.0.7)
      max-body-bytes: 1048576                  # default 1 MB; larger bodies → HTTP 413 (since 0.0.7). 0 does NOT disable the limit
      max-connections: 40                      # 1–100 (default 40)
      drop-pending-updates: false
      unregister-on-shutdown: false
```

Request handling (since 0.1.0): the secret token is checked (constant-time) before the body is read — a missing or wrong `X-Telegram-Bot-Api-Secret-Token` header gets 401. The size limit is enforced from `Content-Length` and while streaming, so an oversized body is rejected with 413 without being buffered. A blank `secret-token` (e.g. an unset environment variable) is treated as not configured and is no longer sent to `setWebhook`. Malformed JSON is answered with 200 (Telegram does not retry); an exception during processing is answered with 500 (Telegram retries).

### Broker Publishing

```yaml
easygram:
  messaging:
    forward-only: false          # true = publish to broker only, skip local handler dispatch
    fail-on-publish-error: false # true = rethrow publish failures to the transport (since 0.0.7)
    producer:
      type: KAFKA                # KAFKA | RABBIT — activates the ready-made publisher
    kafka:
      topic: easygram-updates    # default
      create-if-absent: true     # create the topic at startup (default true)
      partitions: 1              # >= 1 (default 1)
      replication-factor: 1      # >= 1 (default 1)
    rabbit:
      exchange: easygram-exchange   # default
      routing-key: easygram.updates # default
      queue: easygram-updates       # default
      create-if-absent: true        # declare exchange, queue and binding (default true)
```

Broker connection settings come from Spring Boot (`spring.kafka.*`, `spring.rabbitmq.*`). There is no `easygram.messaging.type` property: publishing is switched on by `producer.type` (or by your own `BotUpdatePublisher` bean), and consuming by `easygram.update.transport`.

### Broker Consumer

```yaml
easygram:
  update:
    transport: KAFKA_CONSUMER   # or RABBIT_CONSUMER (since 0.0.7)
  messaging:
    kafka:
      topic: easygram-updates
      group-id: my-bot-consumer   # consumer group ID (default: easygram-bot)
    rabbit:
      exchange: easygram-exchange
      queue: easygram-updates
      routing-key: easygram.updates
```

A consumer never republishes: `BotUpdatePublishingFilter` is not registered for consumer transports. *Since 0.1.0* a RabbitMQ message that fails processing is rejected without requeue (dead-lettered if the queue has a dead-letter exchange) instead of being redelivered in a loop.

### i18n *(core-i18n)*

```yaml
easygram:
  i18n:
    enabled: true      # Required to activate core-i18n (default false; since 0.0.6)
    default-locale: en # Fallback locale when user language_code is absent

spring:
  messages:
    basename: messages/bot # Classpath location of .properties files (e.g. messages/bot_en.properties)
    encoding: UTF-8
    cache-duration: 3600
```

---

Need more detail? Check the [module READMEs](https://github.com/oson-code/easygram/tree/main)
or open an [issue on GitHub](https://github.com/oson-code/easygram/issues).
