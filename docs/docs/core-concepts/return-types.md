---
id: return-types
title: Return Types
description: Supported return types in Easygram — String, PlainReply, LocalizedReply — with fluent builder API, wither methods, sendMessage delivery options, and AnswerCallbackQuery support.
keywords: [PlainReply, LocalizedReply, telegram bot return type java, AnswerCallbackQuery spring boot, easygram reply types, disableNotification, replyParameters]
---

# Return Types

Handler methods can return different types. Easygram handles each using a strategy chain of
`BotReturnTypeHandler` implementations — the first handler whose `supportsReturnType()` matches
the method's declared return type wins. When the returned value is a `MarkupAware` reply
(`PlainReply`, `LocalizedReply`), the handler is chosen by the value's runtime type instead.

Replies are not sent while the handler runs: the resulting Bot API methods are queued on the
`BotResponse` and sent by `BotApiMethodsSenderFilter` once the handler chain has finished.

## Supported Return Types

| Return Type | Module | Behavior |
|---|---|---|
| `void` | `core` | No response sent |
| `String` | `core` | `SendMessage` to the current chat |
| `PlainReply` | `core` | `SendMessage` (or `EditMessageText` when `editMessage=true`) with optional keyboard and delivery options |
| `BotApiMethod<?>` | `core` | Queued and executed via `TelegramClient` |
| `Collection<BotApiMethod<?>>` | `core` | All executed in insertion order (any `Collection` subtype; `List<? extends BotApiMethod<?>>` is accepted since 0.1.0) |
| `Collection<Object>` | `core` | Per-element dispatch via `supportsElement()` |
| `LocalizedReply` | `core-i18n` | `MessageSource` key lookup with `Locale` (or `EditMessageText` when `editMessage=true`) |

---

## `@BotParseMode` {#bot-parse-mode}

Annotate a handler method with `@BotParseMode` to set Telegram's `parse_mode` field on the
outgoing `SendMessage` or `EditMessageText`. Valid values are `"HTML"`, `"MarkdownV2"`, and
`"Markdown"` (legacy).

Works with **all** return types that produce a `SendMessage` — `String`, `PlainReply`, and `LocalizedReply`.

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

`@BotParseMode` and `@BotReplyMarkup` can appear together in any order:

```java
@BotParseMode("HTML")
@BotReplyMarkup("main_menu")
@BotCommand("/menu")
public String menu() {
    return "<b>Choose an option:</b>";
}
```

All `MarkupAware` reply types also expose `.withParseMode(String)` for runtime control
(see [MarkupAware — `.withParseMode()`](#with-parse-mode)):

```java
String mode = richText ? "HTML" : null;
return PlainReply.of(text).withParseMode(mode);
```

*Since 0.0.6*

---

## `void`

No response is sent. Use when you only need a side effect:

```java
@BotCommand("/subscribe")
public void subscribe(User user) {
    subscriptionService.add(user.getId());
    // nothing sent to the user
}
```

---

## `String`

The simplest way to send a text message. Supports `@BotReplyMarkup`, `@BotClearMarkup`, and
`@BotParseMode` annotations on the method for attaching or removing a keyboard or setting
parse mode:

```java
@BotCommand("/hello")
public String hello(User user) {
    return "Hello, " + user.getFirstName() + "!";
}

@BotReplyMarkup("main_menu")
@BotCommand("/start")
public String start() {
    return "Choose an option:";  // reply keyboard attached from registry
}

@BotClearMarkup
@BotCommand("/cancel")
public String cancel() {
    return "Cancelled.";  // ReplyKeyboardRemove sent automatically
}

@BotParseMode("HTML")
@BotCommand("/bold")
public String bold() {
    return "<b>Hello!</b>";
}
```

Returning `null` from a `String` handler produces no action (same as `void`).

---

## `PlainReply`

Sends a `SendMessage` with optional keyboard control via fluent wither methods. All methods
return a new immutable instance. You can also use the builder:

```java
@BotCommand("/menu")
public PlainReply menu() {
    return PlainReply.of("Choose an option:")
        .withMarkup("main_menu");           // keyboard from registry by ID
}

@BotCommand("/done")
public PlainReply done() {
    return PlainReply.of("Done!")
        .removeMarkup();                    // sends ReplyKeyboardRemove
}

// Builder pattern
@BotCommand("/start")
public PlainReply start() {
    return PlainReply.builder()
        .text("Welcome! Choose an option:")
        .markupId("main_menu")
        .build();
}
```

Builder setters can be called in any order: since 0.1.0 `markupId()` keeps `markupParams` and
`keyboard` set earlier on the same builder (before, it discarded them).

See the [MarkupAware section](#markupaware) for all keyboard attachment options.

### MessageFormat Args {#plain-reply-args}

Pass positional arguments and use standard Java `{n}` placeholders. The handler applies
`MessageFormat.format(text, args)` before sending:

```java
@BotCommand("/hello")
public PlainReply hello(User user) {
    return PlainReply.of("Hello, {0}! You have {1} new messages.", user.getFirstName(), count);
}

// Builder
return PlainReply.builder()
    .text("Your balance: {0} USD")
    .args(balance)
    .build();

// Wither
return PlainReply.of("Hi, {0}!").withArgs(user.getFirstName());
```

*Since 0.0.6*

### Edit-Message {#edit-message}

When a handler is triggered by a callback query button, you often want to **edit** the
message the button is on instead of sending a new one. Set `editMessage(true)` on the builder,
or call `withEditMessage()` on an existing instance:

```java
@BotCallbackQuery("confirm")
public PlainReply onConfirm() {
    return PlainReply.builder()
            .text("Confirmed! ✓")
            .editMessage(true)       // edits the message that held the inline button
            .build();
}

// Wither style
@BotCallbackQuery("cancel")
public PlainReply onCancel() {
    return PlainReply.of("Cancelled.").withEditMessage();
}
```

When `editMessage=true` and the request has a callback query, the framework emits:
1. `EditMessageText` — updates the message text (with the reply's parse mode and link preview
   options).
2. `EditMessageReplyMarkup` — updates the inline keyboard (omitted if no keyboard is set and `removeMarkup` is false; `removeMarkup` sends an empty inline keyboard).

The edit targets the chat and message the button belongs to. A button on an inline-mode message
carries no message, so since 0.1.0 the edit uses the callback's `inline_message_id` instead
(before, it failed with a `NullPointerException`). When the update is not a callback query,
there is nothing to edit and a new message is sent.

:::caution Inline keyboards only
Telegram's `EditMessageReplyMarkup` API only accepts `InlineKeyboardMarkup`. If you attach a
`ReplyKeyboardMarkup` in edit context it is skipped and a warning is logged.
:::

### sendMessage Delivery Options {#delivery-options}

`PlainReply` supports all Telegram `sendMessage` delivery control fields via wither methods
and Builder setters:

| Field | Type | Wither | Builder | Purpose |
|-------|------|--------|---------|---------|
| `disableNotification` | `Boolean` | `.withDisableNotification(bool)` | `.disableNotification(bool)` | Send silently (no sound/vibration) |
| `protectContent` | `Boolean` | `.withProtectContent(bool)` | `.protectContent(bool)` | Disable forwarding and saving |
| `messageThreadId` | `Integer` | `.withMessageThreadId(id)` | `.messageThreadId(id)` | Target a forum topic thread |
| `replyParameters` | `ReplyParameters` | `.withReplyParameters(rp)` | `.replyParameters(rp)` | Reply to a specific message |
| `linkPreviewOptions` | `LinkPreviewOptions` | `.withLinkPreviewOptions(lp)` | `.linkPreviewOptions(lp)` | Control link preview |

```java
// Send silently
return PlainReply.of("Quiet notification.")
        .withDisableNotification(true);

// Reply to a specific message
return PlainReply.of("Got it!")
        .withReplyParameters(ReplyParameters.builder()
                .messageId(originalMessageId)
                .build());

// Disable link preview
return PlainReply.of("Check https://example.com")
        .withLinkPreviewOptions(LinkPreviewOptions.builder()
                .isDisabled(true)
                .build());

// Builder — combine multiple options
return PlainReply.builder()
        .text("Silent reply to your message")
        .disableNotification(true)
        .protectContent(true)
        .replyParameters(ReplyParameters.builder().messageId(msgId).build())
        .build();
```

*Since 0.0.6*

---

## `BotApiMethod<?>`

Return any Telegram Bot API method directly. It is executed synchronously by the framework and
its result (if any) is discarded. Covers sending, editing, callbacks and the rest of the API
built on `BotApiMethod`.

### Send a location

```java
@BotCommand("/office")
public BotApiMethod<?> office(Chat chat) {
    return SendLocation.builder()
        .chatId(chat.getId())
        .latitude(41.311)
        .longitude(69.279)
        .build();
}
```

### Send a photo or document

Media uploads (`SendPhoto`, `SendDocument`, `SendVideo`, `SendAudio`, …) extend
`PartialBotApiMethod`, not `BotApiMethod`, so they cannot be returned from a handler — not even
inside a collection. Inject `TelegramClient` and execute them directly:

```java
@BotCommand("/photo")
public void photo(Chat chat, TelegramClient client) throws TelegramApiException {
    client.execute(SendPhoto.builder()
        .chatId(chat.getId())
        .photo(new InputFile(new File("photo.jpg")))
        .caption("Here's a photo!")
        .build());
}
```

### Edit an existing message

```java
@BotCallbackQuery("refresh")
public BotApiMethod<?> refresh(Update update) {
    var query = update.getCallbackQuery();
    return EditMessageText.builder()
        .chatId(query.getMessage().getChatId())
        .messageId(query.getMessage().getMessageId())
        .text("Updated content")
        .build();
}
```

### Delete a message

```java
@BotCallbackQuery("close")
public BotApiMethod<?> close(Update update) {
    var query = update.getCallbackQuery();
    return DeleteMessage.builder()
        .chatId(query.getMessage().getChatId())
        .messageId(query.getMessage().getMessageId())
        .build();
}
```

### Answer a callback query (toast / modal alert)

```java
@BotCallbackQuery("confirm")
public BotApiMethod<?> confirm(Update update) {
    return AnswerCallbackQuery.builder()
        .callbackQueryId(update.getCallbackQuery().getId())
        .text("Done!")
        .showAlert(false)   // true = modal alert, false = brief toast
        .build();
}
```

---

## `Collection<BotApiMethod<?>>`

Execute multiple API methods in one handler, in insertion order:

```java
@BotCommand("/broadcast")
public Collection<BotApiMethod<?>> broadcast(Chat chat) {
    return List.of(
        SendMessage.builder().chatId(chat.getId()).text("Part 1").build(),
        SendMessage.builder().chatId(chat.getId()).text("Part 2").build(),
        SendLocation.builder()
            .chatId(chat.getId())
            .latitude(41.311)
            .longitude(69.279)
            .build()
    );
}
```

---

## `Collection<Object>`

A mixed-type collection where **each element is dispatched independently** to the first
`BotReturnTypeHandler` whose `supportsElement(element)` returns `true`. Elements are processed
in insertion order; `null` elements are skipped, and elements with no matching handler (such as
a `SendPhoto`, which is not a `BotApiMethod`) are dropped with a warning in the log.

This lets you combine strings, API methods, and rich reply objects in a single return:

```java
@BotCommand("/profile")
public Collection<Object> profile(User user, Chat chat) {
    return List.of(
        SendLocation.builder()                           // → BotApiMethod handler
            .chatId(chat.getId())
            .latitude(41.311)
            .longitude(69.279)
            .build(),
        "Name: " + user.getFirstName(),                  // → String handler → SendMessage
        PlainReply.of("What would you like to do?")      // → PlainReply handler
            .withMarkup("profile_menu")
    );
}
```

```java
@BotCallbackQuery("show_summary")
public Collection<Object> showSummary(Update update, Chat chat) {
    var query = update.getCallbackQuery();
    return List.of(
        AnswerCallbackQuery.builder()                    // dismiss the spinner
            .callbackQueryId(query.getId())
            .build(),
        PlainReply.of("Summary for {0}:\n{1}",           // MessageFormat arg substitution
            chat.getFirstName(),
            summaryService.get(chat.getId()))
    );
}
```

---

## `LocalizedReply` *(core-i18n)*

Resolves a `MessageSource` key against the user's current `Locale`. Requires the `core-i18n`
module on the classpath.

```java
// messages/bot_en.properties:  welcome=Welcome to the bot!
// messages/bot_ru.properties:  welcome=Добро пожаловать!

@BotCommand("/start")
public LocalizedReply start() {
    return LocalizedReply.of("welcome");
}
```

Pass arguments to the `MessageSource` pattern (`{0}`, `{1}` — standard Spring `MessageSource`
placeholders):

```java
// messages/bot_en.properties:  greeting=Hello, {0}! You joined on {1}.

@BotCommand("/me")
public LocalizedReply me(User user) {
    return LocalizedReply.of("greeting", user.getFirstName(), joinDate(user.getId()));
}
```

With a keyboard:

```java
return LocalizedReply.of("choose.option").withMarkup("main_menu");
```

Builder pattern:

```java
return LocalizedReply.builder()
    .key("greeting")
    .args(user.getFirstName(), joinDate(user.getId()))
    .markupId("main_menu")
    .build();
```

`LocalizedReply` also supports the `editMessage` flag — see [Edit-Message](#edit-message)
for details. Use `withEditMessage()` or `Builder.editMessage(true)`.

### sendMessage Delivery Options for LocalizedReply {#localized-delivery-options}

`LocalizedReply` supports the same delivery option fields as `PlainReply`:

| Field | Type | Wither | Builder | Purpose |
|-------|------|--------|---------|---------|
| `disableNotification` | `Boolean` | `.withDisableNotification(bool)` | `.disableNotification(bool)` | Send silently |
| `protectContent` | `Boolean` | `.withProtectContent(bool)` | `.protectContent(bool)` | Disable forwarding/saving |
| `messageThreadId` | `Integer` | `.withMessageThreadId(id)` | `.messageThreadId(id)` | Forum topic thread |
| `replyParameters` | `ReplyParameters` | `.withReplyParameters(rp)` | `.replyParameters(rp)` | Reply to specific message |
| `linkPreviewOptions` | `LinkPreviewOptions` | `.withLinkPreviewOptions(lp)` | `.linkPreviewOptions(lp)` | Link preview control |

```java
return LocalizedReply.of("welcome.silently")
        .withDisableNotification(true);

return LocalizedReply.builder()
        .key("greeting")
        .args(user.getFirstName())
        .protectContent(true)
        .build();
```

*Since 0.0.6*

---

## MarkupAware

`PlainReply` and `LocalizedReply` both implement `MarkupAware`. They are **immutable** —
every method returns a new instance with the change applied.

The following methods are available on both types (`withEditMessage()` is declared on the two
classes, the others on `MarkupAware`). `withMarkup(...)`, `withKeyboard(...)` and
`removeMarkup()` replace one another — the last call wins:

### `.withMarkup(String id)`

Looks up a keyboard registered in `BotMarkupRegistry` by its ID (defined via `@BotMarkup` in a
`@BotConfiguration` class):

```java
return PlainReply.of("Choose:").withMarkup("main_menu");
```

### `.withMarkup(String id, Map<String, Object> params)`

Like `.withMarkup(id)` but passes a `Map` of runtime parameters to the `@BotMarkup` factory
method via `BotMarkupContext`. Use this when your keyboard factory needs dynamic data
(e.g., user-specific buttons):

```java
return PlainReply.of("Pick a city:")
    .withMarkup("city_picker", Map.of("country", "UZ", "limit", 10));
```

The factory method receives these params via `BotMarkupContext`. See the
[Markup System](../advanced/markup-system) documentation for details.

### `.withKeyboard(ReplyKeyboard keyboard)`

Attach a `ReplyKeyboard` (or `InlineKeyboardMarkup`) you built directly, bypassing the registry:

```java
InlineKeyboardMarkup kb = InlineKeyboardMarkup.builder()
    .keyboardRow(new InlineKeyboardRow(
        InlineKeyboardButton.builder().text("Yes").callbackData("yes").build(),
        InlineKeyboardButton.builder().text("No").callbackData("no").build()
    ))
    .build();

return PlainReply.of("Are you sure?").withKeyboard(kb);
```

### `.removeMarkup()`

Sends a `ReplyKeyboardRemove` to clear the user's reply keyboard:

```java
return PlainReply.of("Done. Keyboard removed.").removeMarkup();
```

### `.withEditMessage()`

Returns a copy with `editMessage=true`. When the request comes from a callback query, the
framework edits the original message instead of sending a new one:

```java
return PlainReply.of("Updated!").withEditMessage();
```

### `.withParseMode(String mode)` {#with-parse-mode}

Returns a copy with the Telegram `parse_mode` field set. Valid values: `"HTML"`,
`"MarkdownV2"`, `"Markdown"`. Pass `null` to clear an existing parse mode.

```java
return PlainReply.of("<b>bold</b>").withParseMode("HTML");
return PlainReply.of("<i>{0}</i>", name).withParseMode("HTML");
return LocalizedReply.of("greeting.html").withParseMode("HTML");
```

Prefer `@BotParseMode` on the method for the common case where all responses from a
handler use the same mode. Use `.withParseMode()` when the mode depends on runtime state.

*Since 0.0.6*

### Answering Callback Queries {#callback-answer}

Every Telegram callback query (inline keyboard button press) must be acknowledged, otherwise
the user sees a loading spinner indefinitely. Call `.asAnswerCallbackQuery()` to send an
`AnswerCallbackQuery` alongside your reply. The reply's own text is used as the popup
notification text. If the update is **not** a callback query, the call is silently ignored.

```java
// Toast popup using the reply text
@BotCallbackQuery("confirm")
public PlainReply onConfirm() {
    return PlainReply.of("Confirmed! ✅").asAnswerCallbackQuery();
}

// Alert dialog (showAlert = true)
@BotCallbackQuery("delete")
public PlainReply onDelete() {
    return PlainReply.of("Item deleted.").asAnswerCallbackQuery().withCallbackAlert();
}

// Full control: alert + URL + cache time
@BotCallbackQuery("premium")
public PlainReply onPremium() {
    return PlainReply.of("Opening premium page…")
            .asAnswerCallbackQuery()
            .withCallbackAlert()
            .withCallbackUrl("https://example.com/premium")
            .withCallbackCacheTime(10);
}

// Combine with edit-message: edit the original message AND answer the callback
@BotCallbackQuery("approve")
public PlainReply onApprove() {
    return PlainReply.of("✅ Approved").withEditMessage().asAnswerCallbackQuery();
}
```

Builder equivalent:

```java
PlainReply.builder()
        .text("Saved!")
        .answerCallbackQuery(true)
        .callbackAlert(true)
        .callbackCacheTime(5)
        .build();
```

`LocalizedReply` has identical methods — the resolved i18n message is used as the popup text:

```java
@BotCallbackQuery("confirm")
public LocalizedReply onConfirm() {
    return LocalizedReply.of("action.confirmed").asAnswerCallbackQuery();
}

@BotCallbackQuery("delete")
public LocalizedReply onDelete() {
    return LocalizedReply.of("item.deleted").asAnswerCallbackQuery().withCallbackAlert();
}
```

With positional arguments the **formatted** text (after `MessageFormat` substitution) is used as
the popup text. (`PlainTextTemplate` and `LocalizedTemplate`, which earlier docs showed here, were
removed in 0.0.6 — use `PlainReply` args and `LocalizedReply` keys instead; see the
[0.0.5 → 0.0.6 migration guide](../migration/0.0.5-to-0.0.6.md).)

```java
@BotCallbackQuery("next")
public PlainReply nextStep(User user) {
    return PlainReply.of("Step {0} done, {1}!", step, user.getFirstName())
            .asAnswerCallbackQuery();
}
```

| Method | Effect |
|---|---|
| `.asAnswerCallbackQuery()` | Activates `AnswerCallbackQuery` — toast popup with reply text |
| `.withCallbackAlert()` | Sets `showAlert=true` — alert dialog instead of toast (also activates the answer) |
| `.withCallbackUrl(String)` | Sets the URL to open (deep link or game URL) (also activates the answer) |
| `.withCallbackCacheTime(int)` | Sets the client-side cache duration in seconds (also activates the answer) |

What is sent depends on the update:

- **Callback query, no alert** — the message is sent (or edited with `editMessage`) **and** the
  callback is answered with the reply text as a toast.
- **Callback query with `withCallbackAlert()`** — only the alert is shown; no message is sent or
  edited.
- **Any other update** — the callback options are ignored and the message is sent. Since 0.1.0
  this also holds with `withCallbackAlert()` (before, the message was suppressed).
- **Callback query without a chat** (a button on an inline-mode message) — a new message cannot be
  sent, so it is skipped with a warning (use `editMessage` to edit the inline message instead);
  since 0.1.0 the callback is still answered (before, the failure also skipped the answer).

---

## Markup Precedence

When multiple markup sources are present, the following priority order applies (highest first):

1. **`@BotClearMarkup` on the method** — always sends `ReplyKeyboardRemove`, overrides everything.
2. **`.removeMarkup()` on the return value** — since 0.1.0 an explicit removal also overrides
   `@BotReplyMarkup` and the state-bound keyboard (before, those fallbacks replaced it).
3. **`.withKeyboard(keyboard)` / `getKeyboard() != null`** — the directly-provided `ReplyKeyboard` is used.
4. **`.withMarkup(id)` / `.withMarkup(id, params)` / `getMarkupId() != null`** — registry lookup with optional params.
5. **`@BotReplyMarkup("id")` on the method** — fallback; only applied if the return value carries no keyboard or markup ID.
6. **State-bound keyboard** — the keyboard registered with `@BotMarkup` + `@BotChatState` for the
   state the chat is in, or is forwarded to by `@BotForwardChatState`; applied only when nothing
   above applies. In edit-message context a non-inline state keyboard is skipped. See the
   [Markup System](../advanced/markup-system.md).

```java
// @BotClearMarkup wins — keyboard is removed even if PlainReply carries .withMarkup(...)
@BotClearMarkup
@BotCommand("/reset")
public PlainReply reset() {
    return PlainReply.of("Reset!").withMarkup("some_kb");  // withMarkup ignored
}

// @BotReplyMarkup is the fallback — applies because PlainReply carries no markup
@BotReplyMarkup("main_menu")
@BotCommand("/home")
public PlainReply home() {
    return PlainReply.of("Home.");  // main_menu keyboard applied
}

// Explicit .withMarkup beats @BotReplyMarkup
@BotReplyMarkup("main_menu")
@BotCommand("/special")
public PlainReply special() {
    return PlainReply.of("Special!").withMarkup("special_kb");  // special_kb wins
}
```

For `String` return types, markup annotations (`@BotReplyMarkup`, `@BotClearMarkup`) are the
**only** way to attach or remove a keyboard — the `String` type itself has no fluent API.

---

## Returning `null`

Returning `null` from a handler is treated as a no-op — the framework produces no response and
does not throw. If you need "no response" semantically, prefer `void` or return an empty
collection for clarity.

```java
// All equivalent — no message sent
public void handler() { }
public String handler() { return null; }
public Collection<Object> handler() { return Collections.emptyList(); }
```

---

Next: Learn about [exception handling](exception-handling).
