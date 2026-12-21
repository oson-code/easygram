---
id: dynamic-callback-query
title: Dynamic Callback Queries
description: Handle dynamic inline keyboard callbacks in Easygram — @BotCallbackQuery with runtime data extraction, AnswerCallbackQuery toast/alert support, URL payloads, and cache time.
keywords: [BotCallbackQuery, telegram inline keyboard java, AnswerCallbackQuery spring boot, dynamic callback data telegram, easygram callback query]
---

# Dynamic Callback Queries

Telegram limits inline button callback data to **64 bytes**. When you need to pass richer
payloads through a button click — product IDs, form state, multi-field context — you can
store the data server-side and put only a lookup key in the button. Easygram provides
first-class support for this pattern via `@BotDynamicCallbackQuery`.

---

## How it works

1. **Build the button** — store a `BotDynamicCallbackData` payload via
   `BotDynamicCallbackQueryService` and put a generated UUID key as the button's
   `callbackData`. `BotKeyboardFactory` does this in one call.
2. **User clicks the button** — Telegram sends a callback query containing the UUID key.
3. **Framework resolves the payload** — `BotDynamicCallbackQueryMetaDataResolver` looks up
   the key, checks the payload's `type` field, and routes to the matching handler.
4. **Handler receives the data** — `BotDynamicCallbackData` is injected as a method parameter.

A callback that does not match — its key is unknown (e.g. removed or expired) or its payload
type has no handler — falls through to the regular callback routing (`@BotCallbackQuery`,
`@BotDefaultCallbackQuery`). Callbacks without `data` (game buttons send `game_short_name`
instead) skip the dynamic lookup entirely since 0.1.0.

```
Button callbackData = "a3f2b1c0-…"  (UUID key)
        ↓
BotDynamicCallbackQueryService.resolve("a3f2b1c0-…")
        ↓
BotDynamicCallbackData { type = "product_buy", data = { id: 42, currency: "USD" } }
        ↓
@BotDynamicCallbackQuery("product_buy")  handler invoked
```

---

## `BotDynamicCallbackData`

An immutable `record` (package `uz.osoncode.easygram.core.dynamiccallback`) with a **type**
discriminator and a flexible `Map<String, Object>` payload. `type` must not be `null`; the map
is copied and unmodifiable. Besides `put(key, value)`, the builder offers `data(Map)` to
replace the whole map, and the record has both `type()` / `data()` and `getType()` /
`getData()` accessors.

```java
BotDynamicCallbackData payload = BotDynamicCallbackData.builder()
    .type("product_buy")
    .put("id", 42L)
    .put("currency", "USD")
    .build();

String type = payload.getType();               // "product_buy"
Long   id   = (Long) payload.getData().get("id"); // 42
```

---

## `BotDynamicCallbackQueryService`

SPI interface for storing and retrieving payloads. The default in-memory implementation is
registered automatically (`@ConditionalOnMissingBean(BotDynamicCallbackQueryService.class)`).
Replace it with your own `@Bean` for Redis or database persistence.

```java
public interface BotDynamicCallbackQueryService {
    BotDynamicCallbackData resolve(String callbackData);   // null when the key is unknown
    void store(String callbackData, BotDynamicCallbackData payload);
    void remove(String callbackData);                      // no-op when the key is unknown
}
```

:::note
A store that serializes the payload (Redis, JDBC) may not return the same Java types you put
in — a JSON round-trip turns `42L` into an `Integer`, for example. Read numeric values as
`Number` (`((Number) data.getData().get("id")).longValue()`) when the store is not in-memory.
:::

### Custom implementation (e.g., Redis)

```java
@Bean
public BotDynamicCallbackQueryService redisDynamicCallbackService(RedisTemplate<String, Object> redis) {
    return new RedisBotDynamicCallbackQueryService(redis);
}
```

---

## `@BotDynamicCallbackQuery`

Method-level annotation that routes callback queries by payload type.

```java
@BotController
public class ProductHandler {

    @BotDynamicCallbackQuery("product_buy")
    public String onBuy(BotDynamicCallbackData data) {
        Long id = (Long) data.getData().get("id");
        return "You bought product #" + id + "!";
    }

    @BotDynamicCallbackQuery("product_view")
    public String onView(BotDynamicCallbackData data) {
        return "Viewing product #" + data.getData().get("id");
    }
}
```

Multiple types can be matched in one handler:

```java
@BotDynamicCallbackQuery({"product_buy", "product_view"})
public String onProductAction(BotDynamicCallbackData data) {
    return "Action: " + data.getType();
}
```

Unlike `@BotCallbackQuery()`, an empty `@BotDynamicCallbackQuery` is **not** a catch-all — it
matches no payload type, so always list at least one type.

---

## Building dynamic buttons with `BotKeyboardFactory`

`BotKeyboardFactory` lives in `core-i18n` and is only registered when
`easygram.i18n.enabled: true` (see [i18n Setup](./i18n-setup.md)). Button labels are message
keys resolved in the user's locale. Without i18n, store the payload yourself and use the key
as plain callback data:

```java
String key = UUID.randomUUID().toString();
dynamicService.store(key, BotDynamicCallbackData.builder().type("product_buy").put("id", productId).build());
InlineKeyboardButton btn = InlineKeyboardButton.builder().text("Buy").callbackData(key).build();
```

### Direct helper

```java
@Autowired BotKeyboardFactory keyboardFactory;

// Single button — UUID key generated automatically, payload stored in service
InlineKeyboardButton btn = keyboardFactory.dynamicInlineButton(
    "btn.buy",
    BotDynamicCallbackData.builder().type("product_buy").put("id", productId).build(),
    request    // or a Locale
);
```

### Fluent builder — `dynamicRow`

```java
InlineKeyboardMarkup keyboard = keyboardFactory.inline(request)
    .dynamicRow("btn.buy",
        BotDynamicCallbackData.builder().type("product_buy").put("id", productId).build())
    .dynamicRow(
        BotKeyboardFactory.entry("btn.view",
            BotDynamicCallbackData.builder().type("product_view").put("id", productId).build()),
        BotKeyboardFactory.entry("btn.cancel",
            BotDynamicCallbackData.builder().type("product_cancel").put("id", productId).build()))
    .build();
```

---

## Cleaning up after handling

Call `remove()` after processing to prevent unbounded memory growth (especially with the
default in-memory service):

```java
@Autowired BotDynamicCallbackQueryService dynamicService;

@BotDynamicCallbackQuery("product_buy")
public String onBuy(BotDynamicCallbackData data, @BotCallbackQueryData String callbackKey) {
    dynamicService.remove(callbackKey);   // clean up the stored entry
    Long id = (Long) data.getData().get("id");
    return "Bought product #" + id;
}
```

---

## Full example

```java
@BotController
public class ShopHandler {

    @Autowired private BotKeyboardFactory keyboardFactory;
    @Autowired private BotDynamicCallbackQueryService dynamicService;

    @BotCommand("/shop")
    public SendMessage showProducts(BotRequest request) {
        long productId = 42L;

        InlineKeyboardMarkup keyboard = keyboardFactory.inline(request)
            .dynamicRow(
                BotKeyboardFactory.entry("btn.buy",
                    BotDynamicCallbackData.builder()
                        .type("product_buy").put("id", productId).build()),
                BotKeyboardFactory.entry("btn.details",
                    BotDynamicCallbackData.builder()
                        .type("product_view").put("id", productId).build()))
            .build();

        return SendMessage.builder()
            .chatId(request.getChat().getId())
            .text("Choose an action:")
            .replyMarkup(keyboard)
            .build();
    }

    @BotDynamicCallbackQuery("product_buy")
    public String onBuy(BotDynamicCallbackData data, @BotCallbackQueryData String key) {
        dynamicService.remove(key);
        return "You bought product #" + data.getData().get("id") + "!";
    }

    @BotDynamicCallbackQuery("product_view")
    public String onView(BotDynamicCallbackData data) {
        return "Details for product #" + data.getData().get("id");
    }
}
```

---

## Memory management

The default `InMemoryBotDynamicCallbackQueryService` is an unbounded `ConcurrentHashMap`.
For long-running bots, either:
- Call `dynamicService.remove(key)` in every handler, or
- Use a TTL-backed store (e.g., Redis with key expiry).
