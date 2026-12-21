# core-i18n

> Internationalisation (i18n) support for the Easygram framework.
> Provides locale resolution, `BotMessageSource`, `BotKeyboardFactory`, `@BotReplyButton`, and `Locale` parameter injection out of the box.

## Maven Dependency

Already included transitively through the starter. To add it explicitly:

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>core-i18n</artifactId>
    <version>0.1.0</version>
</dependency>
```

> Being on the classpath is not enough: every bean of this module is registered only when
> `easygram.i18n.enabled: true` is set. Without it, `BotMessageSource` and `BotKeyboardFactory`
> cannot be injected, `Locale` parameters are not resolved, and `@BotReplyButton` /
> `@BotInlineQuery` values are matched as plain text.

---

## Quick Setup

### 1. Configure Spring message bundles

```yaml
spring:
  messages:
    basename: messages/bot        # src/main/resources/messages/bot*.properties
    encoding: UTF-8
    use-code-as-default-message: true   # returns key if translation missing

easygram:
  i18n:
    enabled: true               # required — i18n support is off unless enabled
    default-locale: en          # fallback when user language is unknown
```

### 2. Create locale-specific property files

```
src/main/resources/
  messages/
    bot.properties          ← English fallback
    bot_uz.properties       ← Uzbek
    bot_ru.properties       ← Russian
```

```properties
# bot.properties
welcome         = Welcome, {0}!
choose.option   = Please choose an option:
btn.yes         = Yes
btn.no          = No
btn.cancel      = Cancel
btn.profile     = Profile
btn.settings    = Settings
```

```properties
# bot_uz.properties
welcome         = Xush kelibsiz, {0}!
choose.option   = Iltimos, variantni tanlang:
btn.yes         = Ha
btn.no          = Yo'q
btn.cancel      = Bekor qilish
btn.profile     = Profil
btn.settings    = Sozlamalar
```

```properties
# bot_ru.properties
welcome         = Добро пожаловать, {0}!
choose.option   = Пожалуйста, выберите вариант:
btn.yes         = Да
btn.no          = Нет
btn.cancel      = Отмена
btn.profile     = Профиль
btn.settings    = Настройки
```

---

## BotMessageSource

`BotMessageSource` is a locale-aware wrapper around Spring's `MessageSource`. It auto-resolves the locale from `BotRequest` so handlers never manage locales manually.

```java
@BotController
@RequiredArgsConstructor
public class GreetingHandler {

    private final BotMessageSource messages;

    @BotCommand("/start")
    public String onStart(BotRequest request, User user) {
        // resolved in the user's language automatically
        return messages.getMessage("welcome", request, user.getFirstName());
    }

    @BotCommand("/help")
    public String onHelp(BotRequest request) {
        return messages.getMessage("help.text", request);
    }
}
```

| Method | Description |
|--------|-------------|
| `getMessage(code, request, args...)` | Resolve using user's locale from request; a missing key logs a `WARN` and returns the key itself |
| `getMessage(code, locale, args...)` | Resolve with explicit locale (same missing-key fallback) |
| `getOrDefault(code, default, request, args...)` | Returns `default` when the key is missing, without a warning |
| `resolveLocale(request)` | Return the resolved `Locale` for the request |

Arguments are formatted with Java `MessageFormat` (`{0}`, `{1}`, …).

---

## Locale Injection

Inject `Locale` directly into any handler method parameter — the framework resolves it with the active `BotLocaleResolver` (by default from `user.getLanguageCode()`). `BotLocaleSetterFilter` also sets Spring's `LocaleContextHolder` for the duration of each update:

```java
@BotCommand("/start")
public String onStart(User user, Locale locale) {
    return switch (locale.getLanguage()) {
        case "uz" -> "Assalomu alaykum, " + user.getFirstName() + "!";
        case "ru" -> "Привет, " + user.getFirstName() + "!";
        default  -> "Hello, " + user.getFirstName() + "!";
    };
}
```

---

## Localised Reply Keyboards

`BotKeyboardFactory` builds `InlineKeyboardMarkup` and `ReplyKeyboardMarkup` from message keys. Button labels are resolved in the user's language at send time.

### InlineKeyboardMarkup (recommended)

Inline buttons carry locale-independent `callbackData` — use these when you need locale-independent handler matching.

`row(String...)` treats every string as a message key and uses **the same key as the callback
data**. To choose the callback data yourself, build the buttons with `inlineButton(key, callbackData, request)`:

```java
@BotController
@RequiredArgsConstructor
public class MenuHandler {

    private final BotKeyboardFactory keyboards;
    private final BotMessageSource messages;

    @BotCommand("/menu")
    public SendMessage sendMenu(Update update, BotRequest request) {
        InlineKeyboardMarkup kb = keyboards.inline(request)
            .row(keyboards.inlineButton("btn.yes", "cb_yes", request),   // (messageKey, callbackData)
                 keyboards.inlineButton("btn.no", "cb_no", request))
            .row(keyboards.inlineButton("btn.cancel", "cb_cancel", request))
            .build();
        // .row("btn.yes", "btn.no") would use "btn.yes" / "btn.no" as the callback data

        return SendMessage.builder()
            .chatId(update.getMessage().getChatId())
            .text(messages.getMessage("choose.option", request))
            .replyMarkup(kb)
            .build();
    }
}
```

### ReplyKeyboardMarkup

Reply keyboard buttons send a text message with the (localised) button label when pressed.

```java
ReplyKeyboardMarkup kb = keyboards.reply(request)
    .row("btn.profile", "btn.settings")   // message keys per button
    .row("btn.help")
    .resizeKeyboard(true)
    .build();
```

For `@BotDynamicCallbackQuery` handlers, `dynamicInlineButton(key, payload, request)` and the
builder's `dynamicRow(...)` store a `BotDynamicCallbackData` payload through
`BotDynamicCallbackQueryService` and use a generated key as the callback data.

---

## Handling Reply Button Presses

### Option 1 — `@BotReplyButton` (recommended with i18n)

`@BotReplyButton` (annotation in `core-api`, matched by `core`) works in two modes depending on whether i18n is enabled:

| Configuration | `value()` treated as | Matching |
|-----------|---------------------|---------|
| `core-i18n` absent, or `easygram.i18n.enabled` not `true` | Exact text strings | `"Yes"`, `"Да"`, `"Ha"` listed explicitly |
| `core-i18n` + `easygram.i18n.enabled: true` | Message-bundle keys | Resolved per user locale automatically |

`@BotInlineQuery` values follow the same rule: with i18n enabled they are message keys compared with
the inline query text in the user's locale.

**Without i18n** — exact text matching:
```java
@BotReplyButton({"Yes", "Да", "Ha"})
public String onYes(BotRequest request) {
    return "Confirmed!";
}
```

**With i18n enabled** — message-key matching (single annotation covers all languages):
```java
@BotReplyButton("btn.yes")
public String onYes(BotRequest request) {
    return messages.getMessage("response.confirmed", request);
}

@BotReplyButton("btn.no")
public String onNo(BotRequest request) {
    return messages.getMessage("response.cancelled", request);
}

// Multiple keys on one method
@BotReplyButton({"btn.cancel", "btn.back"})
public String onCancel(BotRequest request) {
    return messages.getMessage("response.cancelled", request);
}
```

When an Uzbek user sends "Ha", an English user sends "Yes", and a Russian user sends "Да", the **same** `@BotReplyButton("btn.yes")` method handles all three.

### Option 2 — `@BotCallbackQuery` with InlineKeyboardMarkup

For locale-independent button handling without `core-i18n`, use inline keyboards and `@BotCallbackQuery`. The `callbackData` never changes regardless of language.

```java
@BotCallbackQuery("cb_yes")
public AnswerCallbackQuery onYes(CallbackQuery query) {
    return AnswerCallbackQuery.builder()
        .callbackQueryId(query.getId())
        .text("Confirmed!")
        .build();
}

@BotCallbackQuery("cb_cancel")
public AnswerCallbackQuery onCancel(CallbackQuery query) {
    return AnswerCallbackQuery.builder()
        .callbackQueryId(query.getId())
        .text("Cancelled")
        .build();
}
```

---

## Custom Locale Resolver

Override `BotLocaleResolver` to use a different strategy (e.g. stored user preference from a database):

```java
@Bean
public BotLocaleResolver botLocaleResolver(UserRepository users) {
    return request -> {
        if (request.getUser() == null) return Locale.ENGLISH;
        return users.findById(request.getUser().getId())
            .map(u -> Locale.forLanguageTag(u.getLanguage()))
            .orElse(Locale.ENGLISH);
    };
}
```

The default resolver (`UserLanguageCodeLocaleResolver`) reads `user.getLanguageCode()` from the Telegram `User` object and falls back to `easygram.i18n.default-locale` when the code is absent or not a valid language tag.

---

## Configuration Properties

| Property | Default | Description |
|---|---|---|
| `easygram.i18n.enabled` | `false` | **Must be `true`** to register any bean of this module |
| `easygram.i18n.default-locale` | `en` | Fallback locale (BCP 47 tag) when the user's language code is missing or invalid |

Message bundles themselves are configured with Spring Boot's `spring.messages.*` properties.

## Registered Beans

With `easygram.i18n.enabled: true`, `BotI18nAutoConfiguration` registers the following beans, each
replaceable by declaring your own bean of the same type:

| Bean | Purpose |
|---|---|
| `BotLocaleResolver` (`UserLanguageCodeLocaleResolver`) | Resolves the user's `Locale` |
| `BotMessageSource` | Locale-aware wrapper around Spring's `MessageSource` |
| `BotLocaleArgumentResolver` | Injects `Locale` handler parameters |
| `BotLocaleSetterFilter` | Sets `LocaleContextHolder` per update (filter order `Integer.MIN_VALUE + 100`) |
| `BotKeyboardFactory` | Builds localised inline and reply keyboards |
| `BotReplyButtonMatcher` / `BotInlineQueryMatcher` | Match `@BotReplyButton` / `@BotInlineQuery` values as message keys |
| `BotLocalizedReplyReturnTypeHandler` | Handles `LocalizedReply` return values |

---

## LocalizedReply — Message-Key Replies

`LocalizedReply` is a return type for responses that consist of a **single message-bundle key**
with optional formatting arguments. The key is resolved in the user's locale through `BotMessageSource`
and the arguments are substituted with Java `MessageFormat` (`{0}`, `{1}`, …) — no `BotMessageSource`
injection required.

### Usage

```java
@BotController
@RequiredArgsConstructor
public class GreetingHandler {

    // Single key, no arguments
    @BotCommand("/help")
    public LocalizedReply onHelp() {
        return LocalizedReply.of("help.text");
    }

    // Single key with formatting arguments
    @BotCommand("/start")
    public LocalizedReply onStart(User user) {
        return LocalizedReply.of("welcome.message", user.getFirstName());
    }

    // Another simple example
    @BotCommand("/status")
    public LocalizedReply onStatus() {
        return LocalizedReply.of("status.ready");
    }
}
```

Message bundle:
```properties
# bot.properties
help.text         = Here is the help text.
welcome.message   = Welcome, {0}!
status.ready      = System is ready to accept commands.
```

```properties
# bot_uz.properties
help.text         = Mana yordam matni.
welcome.message   = Xush kelibsiz, {0}!
status.ready      = Tizim buyruqlarni qabul qilishga tayyordir.
```

A Russian user calling `/start` receives: `"Добро пожаловать, Иван!"` (assuming the message is translated).

`LocalizedReply` offers the same options as `PlainReply` from `core-api`: attach a keyboard with
`withMarkup("id")`, `withMarkup("id", params)` or `withKeyboard(keyboard)`, remove it with
`removeMarkup()`, edit the callback's message with `withEditMessage()`, answer a callback query with
`asAnswerCallbackQuery()` / `withCallbackAlert()`, and set the parse mode with `withParseMode(...)` or
`@BotParseMode`. A builder is available too:

```java
return LocalizedReply.builder()
        .key("welcome.message")
        .args(user.getFirstName())
        .markupId("main_menu")
        .build();
```

### Several keys in one message

`LocalizedReply` resolves one key. To combine several keys or add literal text, resolve them with
`BotMessageSource` and return a `String` (or `PlainReply`):

```java
@BotCommand("/info")
public String onInfo(BotRequest request, User user) {
    return messages.getMessage("hello", request) + " " + user.getFirstName() + ", "
            + messages.getMessage("how.are.you", request) + "?";
}
```

> `LocalizedTemplate` (with its `${key}` / `#{0}` syntax) was removed in 0.0.6 — see the
> [0.0.5 → 0.0.6 migration guide](../docs/docs/migration/0.0.5-to-0.0.6.md). Move each template into
> a single bundle entry with `{0}` placeholders and return `LocalizedReply`.

### When to Use

| Use Case | Best Option |
|----------|-------------|
| Single message key only | `LocalizedReply` |
| Key + arguments | `LocalizedReply` |
| Multiple keys + mixed text | `BotMessageSource` + `String` / `PlainReply` |
| Literal text (no i18n) | `PlainReply` (or `String`) |

> `LocalizedReply` is handled by `BotLocalizedReplyReturnTypeHandler`, which
> `BotI18nAutoConfiguration` registers when `easygram.i18n.enabled: true`.

---

## PlainReply — Non-i18n Formatted Text

For responses that should **not be translated**, return `PlainReply` from `core-api` (no `core-i18n`
needed). The text is sent as-is; when arguments are given it is formatted with Java `MessageFormat`
(`{0}`, `{1}`, …).

### Usage

```java
@BotController
public class InfoHandler {

    // Plain literal text
    @BotCommand("/version")
    public PlainReply onVersion() {
        return PlainReply.of("Bot version: 1.0.0");
    }

    // With MessageFormat arguments ({0,number,#} prints IDs without digit grouping)
    @BotCommand("/debug")
    public PlainReply onDebug(User user, Chat chat) {
        return PlainReply.of("User ID: {0,number,#}, Chat ID: {1,number,#}", user.getId(), chat.getId());
    }
}
```

> `PlainTextTemplate` (with `String.format` syntax) was removed in 0.0.6 — use `PlainReply` with
> `{0}` placeholders. `PlainReply` is handled by `BotPlainReplyReturnTypeHandler` in `core`.

---

## See Also

- [Root README — Internationalisation section](../README.md#-internationalisation-i18n)
- [spring-boot-starter/README.md](../spring-boot-starter/README.md) — includes `core-i18n` transitively
