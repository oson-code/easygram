---
id: handlers
title: Handler Annotations
description: Reference for all Easygram handler annotations — @BotCommand, @BotText, @BotTextPattern, @BotCallbackQuery, @BotDefaultHandler, @BotController, and @BotExceptionHandler — with examples.
keywords: [BotCommand, BotText, BotController, telegram bot handler java, spring boot telegram annotations, '@BotCallbackQuery', '@BotDefaultHandler']
---

# Handler Annotations

Handlers are methods in `@BotController` classes that respond to Telegram updates. Easygram provides annotations for every update type.

## All Handler Annotations

| Annotation | Matches | Example |
|---|---|---|
| `@BotCommand` | Bot command messages | `@BotCommand("/start")` |
| `@BotDefaultCommand` | Any command not matched | `@BotDefaultCommand` |
| `@BotText` | Exact plain-text message | `@BotText("hello")` |
| `@BotTextPattern` | Regex-matched text message | `@BotTextPattern("^\\d{10}$")` |
| `@BotTextDefault` | Any text not matched | `@BotTextDefault` |
| `@BotCallbackQuery` | Callback query by data | `@BotCallbackQuery("btn_ok")` |
| `@BotDefaultCallbackQuery` | Any callback not matched | `@BotDefaultCallbackQuery` |
| `@BotDynamicCallbackQuery` | Dynamic callback by server-side type | `@BotDynamicCallbackQuery("product_select")` |
| `@BotContact` | Contact-sharing message | `@BotContact` |
| `@BotLocation` | Location-sharing message | `@BotLocation` |
| `@BotReplyButton` | Reply keyboard button press | `@BotReplyButton(" Confirm")` |
| `@BotEditedMessage` | Edited text/media messages | `@BotEditedMessage` |
| `@BotChannelPost` | Channel publication messages | `@BotChannelPost` |
| `@BotEditedChannelPost` | Edited channel posts | `@BotEditedChannelPost` |
| `@BotInlineQuery` | Inline queries | `@BotInlineQuery("search")` |
| `@BotChosenInlineResult` | Chosen inline results | `@BotChosenInlineResult` |
| `@BotShippingQuery` | Shipping address queries | `@BotShippingQuery` |
| `@BotPreCheckoutQuery` | Pre-checkout events | `@BotPreCheckoutQuery` |
| `@BotPoll` | Poll state changes | `@BotPoll` |
| `@BotPollAnswer` | User-voted-in-poll events | `@BotPollAnswer` |
| `@BotMyChatMember` | Bot's own member status changes | `@BotMyChatMember` |
| `@BotChatMemberUpdate` | User member status changes | `@BotChatMemberUpdate` |
| `@BotChatJoinRequest` | User join requests to a chat | `@BotChatJoinRequest` |
| `@BotBusinessConnection` | Business account connections | `@BotBusinessConnection` |
| `@BotBusinessMessage` | Messages via business account | `@BotBusinessMessage` |
| `@BotEditedBusinessMessage` | Edited messages via business account | `@BotEditedBusinessMessage` |
| `@BotDeletedBusinessMessages` | Business messages-deleted events | `@BotDeletedBusinessMessages` |
| `@BotPaidMediaPurchased` | Paid media purchase events | `@BotPaidMediaPurchased` |
| `@BotDefaultHandler` | Global fallback | `@BotDefaultHandler` |
| `@BotExceptionHandler` | Exception type handler | `@BotExceptionHandler(NullPointerException.class)` |

Routing annotations live in `uz.osoncode.easygram.core.bind.annotation`. `@BotController` and
`@BotControllerAdvice` are in `uz.osoncode.easygram.core.stereotype`, `@BotOrder` is in
`uz.osoncode.easygram.core.annotation`, and `@BotChatState` is in
`uz.osoncode.easygram.core.chatstate`.

## @BotCommand

Route bot commands (messages starting with `/`).

```java
@BotCommand("/start")
public String onStart() {
    return "Welcome!";
}

@BotCommand("/help")
public String onHelp() {
    return "Commands: /start, /help, /cancel";
}
```

How a command is matched:

- A value may be written with or without the leading slash — `@BotCommand("/start")` and
  `@BotCommand("start")` are equivalent. List several values to map several commands to one
  method: `@BotCommand({"/help", "/about"})`.
- Only the command itself is compared. It ends at the first whitespace of any kind, so
  `/start 42` and `/start` followed by a line break both match `/start` (read the argument with
  `@BotCommandQueryParam`). Before 0.1.0 only a space ended the command.
- In group chats, `/start@YourBot` matches when the suffix names this bot (case-insensitive).
  Since 0.1.0 a command addressed to another bot, such as `/start@OtherBot`, does not match.
- `@BotCommand` with no value is a catch-all for every command addressed to this bot (since
  0.1.0). At equal `@BotOrder` it is checked after the specific command mappings, so
  `@BotCommand("/start")` still wins for `/start`.

A command can be mapped only once per chat state: two methods with the same `@BotCommand` value
fail at startup even when their `@BotOrder` values differ (see
[Duplicate Mapping Detection](#duplicate-mapping-detection)). To answer differently per user,
branch inside one handler.

## @BotText

Route exact plain-text messages (case-sensitive, full-string match).

```java
@BotText("hello") // Case-sensitive
public String onHello() {
    return "Hi there!";
}

@BotText({"goodbye", "bye"}) // Several values — any of them matches
public String onGoodbye() {
    return "See you later!";
}
```

`@BotText` with no value matches any text message that is not a command (since 0.1.0). At equal
`@BotOrder` it is checked after the exact mappings.

## @BotTextPattern

Route text messages matching a regular expression. Use for dynamic or structural inputs such
as phone numbers, order IDs, or messages following a known prefix.

Matching uses `Matcher.find()` — the pattern does **not** need to match the full string unless
you use `^` / `$` anchors. Each pattern is compiled on first use and cached.

```java
// Match 10-digit phone numbers only
@BotTextPattern("^\\d{10}$")
public String onPhone(@BotTextValue String phone) {
    return "Got your number: " + phone;
}

// Match messages starting with a keyword
@BotTextPattern({"^buy .+", "^order .+"})
public String onPurchaseIntent(@BotTextValue String text) {
    return "Processing your request: " + text;
}
```

Can be combined with `@BotChatState` to match regex input only in a specific conversation state.

## @BotCallbackQuery

Route inline button clicks (callback queries). The callback data must equal one of the values
exactly. `@BotCallbackQuery` with no value matches every callback query that carries data
(since 0.1.0).

```java
@BotCallbackQuery("btn_yes")
public String onYesClicked() {
    return "You clicked Yes!";
}

@BotCallbackQuery("btn_no")
public String onNoClicked() {
    return "You clicked No!";
}
```

Typically used with inline keyboards:

```java
@BotCommand("/poll")
public PlainReply onPoll() {
    InlineKeyboardMarkup keyboard = InlineKeyboardMarkup.builder()
        .keyboardRow(new InlineKeyboardRow(
            InlineKeyboardButton.builder()
                .text("Yes")
                .callbackData("btn_yes")
                .build(),
            InlineKeyboardButton.builder()
                .text("No")
                .callbackData("btn_no")
                .build()
        ))
        .build();
    return PlainReply.of("Do you like this?").withKeyboard(keyboard);
}
```

## @BotDynamicCallbackQuery

Routes callback queries using a **server-side type** resolved via `BotDynamicCallbackQueryService`. Unlike `@BotCallbackQuery` (which matches the raw Telegram callback data string), this annotation stores structured data server-side and uses the raw callback data only as a lookup key. Ideal when callback payloads exceed Telegram's 64-byte limit or need rich structured fields.

```java
@BotDynamicCallbackQuery("product_select")
public String onProductSelect(BotDynamicCallbackData data) {
    Long id = (Long) data.getData().get("id");
    return "You selected product #" + id;
}
```

Store the payload under a key before sending the button:

```java
String callbackKey = UUID.randomUUID().toString();
dynamicCallbackQueryService.store(callbackKey, BotDynamicCallbackData.builder()
        .type("product_select")
        .put("id", 42L)
        .build());
// use callbackKey as the inline button's callbackData
```

A callback query without data (a game button) is skipped by dynamic routing (since 0.1.0) and
falls through to `@BotDefaultCallbackQuery`.

## @BotContact

Route contact-sharing messages (when user shares their phone via keyboard).

```java
@BotContact
public String onContactShared(Contact contact) {
    return "Got your contact: " + contact.getPhoneNumber();
}
```

## @BotLocation

Route location-sharing messages.

```java
@BotLocation
public String onLocationShared(Location location) {
    return "Your location: Lat=" + location.getLatitude() + ", Lon=" + location.getLongitude();
}
```

## @BotDefaultCommand, @BotTextDefault, @BotDefaultCallbackQuery

Fallback handlers for unmatched updates of specific type.

```java
@BotDefaultCommand
public String onUnknownCommand() {
    return "Unknown command. Try /help";
}

@BotTextDefault
public String onUnknownText() {
    return "I don't understand that text.";
}

@BotDefaultCallbackQuery
public String onUnknownCallback() {
    return "Unknown button action.";
}
```

These run in the default tier, after every specific handler — including the value-less
catch-alls `@BotCommand()`, `@BotText()` and `@BotCallbackQuery()`. `@BotDefaultCommand` matches
any text starting with `/`, `@BotTextDefault` any text that does not, and
`@BotDefaultCallbackQuery` any callback query, with or without data. At equal `@BotOrder` they are
checked before the global `@BotDefaultHandler` (since 0.1.0).

## @BotReplyButton

Routes a plain-text message that exactly matches a reply keyboard button label. This is how
Telegram delivers button presses — as plain text messages with the button's label as content.

**Without `core-i18n`** — values are matched as literal strings:

```java
@BotReplyButton(" Confirm")
public String onConfirm() {
    return "Confirmed!";
}

@BotReplyButton({" Cancel", "Back"})
@BotClearChatState
public String onCancel() {
    return "Cancelled. State cleared.";
}
```

**With `core-i18n`** — values are treated as message-bundle keys. The framework resolves each
key in the user's current locale and compares the result against the incoming text. A single
annotation covers all supported languages automatically:

```java
// messages/bot_en.properties: btn.confirm= Confirm
// messages/bot_ru.properties: btn.confirm= Подтвердить
@BotReplyButton("btn.confirm")
public String onConfirm() {
    return "Confirmed!";
}
```

## New Update Type Handlers (0.0.2)

Easygram 0.0.2 adds handler annotations for every remaining Telegram `Update` field that was previously unaddressed. Each annotation follows the same rules as the existing ones: declare it on a method inside a `@BotController` class, inject the relevant update-specific types as method parameters, and combine freely with `@BotChatState`, `@BotOrder`, and other meta-annotations. All annotations live in `uz.osoncode.easygram.core.bind.annotation`.

In the edited-message, channel-post and business-message handlers below, a `Message` parameter
receives that update's message, and `@BotTextValue` its text (since 0.1.0 — before, both were
`null` there).

### @BotEditedMessage

Routes updates where the user edits a previously sent text or media message (`update.getEditedMessage()`).

**No configurable attributes.**

```java
@BotEditedMessage
public String onEdited(Message editedMessage) {
    return "You edited your message to: " + editedMessage.getText();
}
```

---

### @BotChannelPost

Routes new messages published to a channel that the bot administers (`update.getChannelPost()`).

**No configurable attributes.**

```java
@BotChannelPost
public void onChannelPost(Message post) {
    log.info("New channel post: {}", post.getText());
}
```

---

### @BotEditedChannelPost

Routes edits to channel posts (`update.getEditedChannelPost()`).

**No configurable attributes.**

```java
@BotEditedChannelPost
public void onEditedChannelPost(Message edited) {
    log.info("Channel post edited: {}", edited.getText());
}
```

---

### @BotInlineQuery

Routes inline queries — triggered when users type `@BotUsername …` in any chat (`update.getInlineQuery()`).

| Attribute | Type | Default | Description |
|---|---|---|---|
| `value` | `String[]` | `{}` | Match inline query text; empty = all inline queries |

**Without `core-i18n`** — values are matched as literal strings:

```java
// Match all inline queries
@BotInlineQuery
public void onAnyInlineQuery(InlineQuery query, @BotInlineQueryValue String queryText) {
    log.info("Inline query: {}", queryText);
}

// Match only when query text is exactly "search"
@BotInlineQuery("search")
public void onSearchQuery(InlineQuery query, @BotInlineQueryValue String queryText) {
    // Handle search inline query
}
```

**With `core-i18n`** — values are treated as message-bundle keys. The framework resolves each
key in the user's current locale and compares the result against the incoming query text. A single
annotation covers all supported languages automatically:

```java
// messages/bot_en.properties: inline.search=search
// messages/bot_ru.properties: inline.search=поиск
@BotInlineQuery("inline.search")
public void onSearchQuery(InlineQuery query, @BotInlineQueryValue String queryText) {
    // matches "@YourBot search" for English users
    // and "@YourBot поиск" for Russian users
}
```

---

### @BotChosenInlineResult

Routes the event fired when a user selects a result from an inline query (`update.getChosenInlineQuery()`). Requires "inline feedback" to be enabled in BotFather.

**No configurable attributes.**

```java
@BotChosenInlineResult
public void onChosenResult(
        ChosenInlineQuery result,
        @BotChosenInlineResultId String resultId) {
    log.info("User chose inline result: {}", resultId);
}
```

---

### @BotShippingQuery

Routes shipping address queries for payments with flexible shipping (`update.getShippingQuery()`).

**No configurable attributes.**

```java
@BotShippingQuery
public void onShipping(
        ShippingQuery query,
        @BotShippingPayload String invoicePayload) {
    log.info("Shipping query for invoice: {}", invoicePayload);
}
```

---

### @BotPreCheckoutQuery

Routes pre-checkout events sent just before a payment is confirmed (`update.getPreCheckoutQuery()`). You must answer with `AnswerPreCheckoutQuery` within 10 seconds.

**No configurable attributes.**

```java
@BotPreCheckoutQuery
public void onPreCheckout(
        PreCheckoutQuery query,
        @BotPreCheckoutPayload String invoicePayload,
        TelegramClient client) throws TelegramApiException {
    client.execute(AnswerPreCheckoutQuery.builder()
        .preCheckoutQueryId(query.getId())
        .ok(true)
        .build());
}
```

---

### @BotPoll

Routes poll state-change updates — sent when a poll is stopped or its vote counts change (`update.getPoll()`).

**No configurable attributes.**

```java
@BotPoll
public void onPollUpdate(Poll poll) {
    log.info("Poll '{}' updated, total voters: {}", poll.getQuestion(), poll.getTotalVoterCount());
}
```

---

### @BotPollAnswer

Routes events fired when a user votes in a non-anonymous poll (`update.getPollAnswer()`).

**No configurable attributes.**

```java
@BotPollAnswer
public void onPollAnswer(PollAnswer answer) {
    log.info("User {} voted option(s) {}", answer.getUser().getId(), answer.getOptionIds());
}
```

---

### @BotMyChatMember

Routes updates about the bot's own membership status changes in a chat (`update.getMyChatMember()`). Useful for detecting when the bot is added to or removed from groups/channels.

**No configurable attributes.**

```java
@BotMyChatMember
public void onBotMembershipChange(ChatMemberUpdated updated) {
    log.info("Bot status in chat {} changed from {} to {}",
        updated.getChat().getId(),
        updated.getOldChatMember().getStatus(),
        updated.getNewChatMember().getStatus());
}
```

---

### @BotChatMemberUpdate

Routes updates about a user's membership status changes in a chat (`update.getChatMember()`). Requires the bot to be an administrator.

**No configurable attributes.**

```java
@BotChatMemberUpdate
public void onUserMembershipChange(ChatMemberUpdated updated) {
    log.info("User {} status changed in chat {}",
        updated.getFrom().getId(), updated.getChat().getId());
}
```

---

### @BotChatJoinRequest

Routes join requests submitted to a chat that requires admin approval (`update.getChatJoinRequest()`).

**No configurable attributes.**

```java
@BotChatJoinRequest
public void onJoinRequest(ChatJoinRequest request, TelegramClient client) throws TelegramApiException {
    // Approve the request automatically
    client.execute(ApproveChatJoinRequest.builder()
        .chatId(request.getChat().getId())
        .userId(request.getUser().getId())
        .build());
}
```

---

### @BotBusinessConnection

Routes updates about business account connections (`update.getBusinessConnection()`). Fired when a user connects or disconnects their business account from the bot.

**No configurable attributes.**

```java
@BotBusinessConnection
public void onBusinessConnection(BusinessConnection connection) {
    log.info("Business connection {} is enabled: {}", connection.getId(), connection.getIsEnabled());
}
```

---

### @BotBusinessMessage

Routes messages sent on behalf of a connected business account (`update.getBusinessMessage()`).

**No configurable attributes.**

```java
@BotBusinessMessage
public void onBusinessMessage(Message message) {
    log.info("Business message from {}: {}", message.getChat().getId(), message.getText());
}
```

---

### @BotEditedBusinessMessage

Routes edits to messages sent via a connected business account (`update.getEditedBuinessMessage()`).

**No configurable attributes.**

```java
@BotEditedBusinessMessage
public void onEditedBusinessMessage(Message edited) {
    log.info("Business message edited in chat {}", edited.getChat().getId());
}
```

---

### @BotDeletedBusinessMessages

Routes events fired when messages sent via a business account are deleted (`update.getDeletedBusinessMessages()`).

**No configurable attributes.**

```java
@BotDeletedBusinessMessages
public void onDeletedBusinessMessages(BusinessMessagesDeleted deleted) {
    log.info("Deleted {} messages in chat {}",
        deleted.getMessageIds().size(), deleted.getChat().getId());
}
```

---

### @BotPaidMediaPurchased

Routes paid media purchase events. Inject the raw `Update` and call `update.getPaidMediaPurchased()` to access the payload.

**No configurable attributes.**

```java
@BotPaidMediaPurchased
public void onPaidMedia(Update update) {
    var purchase = update.getPaidMediaPurchased();
    log.info("Paid media purchased by user {}, payload: {}",
        purchase.getUser().getId(), purchase.getPaidMediaPayload());
}
```

---

## @BotDefaultHandler

Global fallback for any unmatched update.

```java
@BotDefaultHandler
public String onDefault() {
    return "I didn't understand. Try /start or /help";
}
```

It matches every update and is checked last: in the default tier, after all specific
handlers, and at equal `@BotOrder` after the per-kind defaults. If no handler matches at all, the
dispatcher throws an `IllegalStateException` ("No handler found for update"), which only
`@BotControllerAdvice` exception handlers can catch.

## @BotExceptionHandler

Handle specific exception types.

```java
@BotExceptionHandler(IllegalArgumentException.class)
public String handleValidationError(IllegalArgumentException e) {
    return "Validation error: " + e.getMessage();
}

@BotExceptionHandler(Exception.class)
public String handleGenericError(Exception e) {
    return "Sorry, an error occurred!";
}
```

Scoped to the containing `@BotController` class. For global exception handling across all controllers, use `@BotControllerAdvice`.

## @BotOrder

Control execution priority when **different** mappings match the same update — for example two
`@BotTextPattern` regexes, or a `@BotText` and a `@BotReplyButton` with the same label.

Lower value = higher priority. Default: `Integer.MAX_VALUE`.

When two matching handlers share the **same** `@BotOrder` value and no tie-breaker separates them
(see [Dispatch Order](#dispatch-order)), the one registered first is used and an
"Ambiguous handler dispatch" warning is logged; registration order is not defined. Always use
distinct values when handler priority matters.

```java
@BotTextPattern("^\\d{10}$")   // 10-digit phone numbers
@BotOrder(1)                   // checked first
public String onPhone(@BotTextValue String phone) {
    return "Phone number: " + phone;
}

@BotTextPattern("^\\d+$")      // any other number
@BotOrder(100)
public String onNumber(@BotTextValue String number) {
    return "Number: " + number;
}
```

Only the first matching handler runs. An exception thrown by a handler does **not** fall through
to the next one — it goes to the [exception handlers](exception-handling.md). `@BotOrder` cannot
split one mapping between two methods: two methods with the same routing condition are rejected
at startup (see below).

## Duplicate Mapping Detection

Easygram detects ambiguous handler registrations **at startup**, analogous to Spring MVC
failing when two `@GetMapping` methods share the same path.

If two handler methods share the same routing condition — same annotation type, same value,
and same effective `@BotChatState` — the application fails to start with a
`BeanCreationException` that identifies both conflicting methods:

```
Duplicate handler mapping detected for condition [specific:BotCommand:/start:state:]:
  First  : com.example.BotA#onStart
  Second : com.example.BotB#onStart
Remove or rename one of the conflicting handler methods.
```

This check spans **all** `@BotController` beans — placing conflicting methods in different
controllers does not avoid the error.

Annotations without a value count as one wildcard mapping: two `@BotContact`, two
`@BotDefaultHandler` or two value-less `@BotCommand()` methods with the same effective
`@BotChatState` also conflict. Values are compared as written, so `@BotCommand("/start")` and
`@BotCommand("start")` are not reported, although both match `/start`.

### Non-conflicting cases

```java
// ✅ Different @BotChatState — different tiers
@BotCommand("/start")
@BotChatState("ONBOARDING")
public String onStartOnboarding() { ... }

@BotCommand("/start")
@BotChatState("MAIN_MENU")
public String onStartMainMenu() { ... }

// ✅ Different values
@BotCommand("/start")
public String onStart() { ... }

@BotCommand("/help")
public String onHelp() { ... }
```

`@BotOrder` is **not** part of the conflict key. Two methods with the same routing condition are
a duplicate even when their `@BotOrder` values differ:

```java
// ❌ Startup fails — same condition [specific:BotCommand:/admin:state:]
@BotCommand("/admin")
@BotOrder(1)
public String onAdminForAdmins(User user) { ... }

@BotCommand("/admin")
@BotOrder(100)
public String onAdminFallback() { ... }
```

---

## Startup Annotation Validation

In addition to duplicate mapping detection, Easygram validates annotation values at startup
and rejects **blank** names that would create untriggerable or ambiguous handlers.

The following throw `BeanCreationException` on application startup if the value is empty or
blank:

| Annotation | Field validated | Checked by |
|---|---|---|
| `@BotMarkup("name")` | `value` — the markup registry key | `BotMarkupLoader` (scans `@BotConfiguration` beans) |
| `@BotReplyMarkup("name")` | `value` — references a registered markup by name | `BotHandlerLoader` (scans `@BotController` beans) |

**Example error:**

```
Error creating bean with name 'BotMarkupLoader': @BotMarkup on method
'com.example.config.KeyboardConfig#mainMenu' has a blank value. Provide a non-blank markup name.
```

This prevents subtle runtime bugs where a handler silently fails to attach a keyboard because
an accidental empty string was passed.

Since 0.1.0 a blank `@BotForwardChatState` is no longer rejected: `@BotForwardChatState(BotForwardChatState.ANY)`
clears the chat state (see [Chat State](chat-state.md)).

:::tip Pair with duplicate detection
The `@BotReplyMarkup` check and duplicate detection run in the same `BotHandlerLoader` scan. The
application fails at the first detected problem; fix all violations and restart to confirm
all issues are resolved.
:::

## Dispatch Order

When an update arrives, Easygram searches in this order:

1. **Tier 1**: State handlers — any handler whose effective `@BotChatState` names at least one
   state, including state-restricted default handlers; it matches only when the chat is in one
   of those states
2. **Tier 2**: Spec handlers (`@BotCommand`, `@BotText`, etc.) without a state restriction
3. **Tier 3**: Default handlers (`@BotDefaultCommand`, `@BotTextDefault`,
   `@BotDefaultCallbackQuery`, `@BotDefaultHandler`) without a state restriction

Within each tier, handlers with lower `@BotOrder` value are tried first. At equal `@BotOrder`,
a specific mapping comes before a catch-all (since 0.1.0) — a routing annotation with an empty
value such as `@BotCommand()`, `@BotText()`, `@BotCallbackQuery()` or `@BotInlineQuery()`, or
`@BotDefaultHandler`.

First matching handler is executed; others are skipped.

## Example: Complete Handler Class

```java
@BotController
public class MyBotHandler {
    
    @BotCommand("/start")
    public String onStart(User user) {
        return "Hello, " + user.getFirstName() + "!";
    }
    
    @BotCommand("/help")
    @BotOrder(1)
    public String onHelp() {
        return "Commands: /start, /help, /cancel";
    }
    
    @BotText("hello")
    public String onHello() {
        return "Hi there!";
    }
    
    @BotCallbackQuery("btn_yes")
    public String onYesButton() {
        return "Thanks for clicking!";
    }
    
    @BotContact
    public String onContactShared(Contact contact) {
        return "Got your number!";
    }
    
    @BotDefaultHandler
    public String onDefault() {
        return "I don't understand. Try /help";
    }
    
    @BotExceptionHandler(UnauthorizedException.class)
    public String handleUnauthorized(UnauthorizedException e) {
        return "You don't have permission!";
    }
}
```

---

Next: Learn about [parameter injection](parameter-injection) to access user data and message content.
