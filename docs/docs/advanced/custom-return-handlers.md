---
id: custom-return-handlers
title: Custom Return-Type Handlers
description: Add support for custom return types in Easygram by implementing BotReturnTypeHandler — handle domain objects, CompletableFuture, and specialized Telegram API responses from handlers.
keywords: [BotReturnTypeHandler, custom return type telegram bot, spring boot bot response handler, easygram return type extension, custom Telegram API call]
---

# Custom Return-Type Handlers

Return-type handlers convert handler method return values into `BotApiMethod` calls that are
enqueued in `BotResponse` and sent to Telegram. Add your own handler to support any custom
return type without modifying framework code.

## The BotReturnTypeHandler Interface

```java
package uz.osoncode.easygram.core.returntypehandler;

public interface BotReturnTypeHandler {

    /**
     * Called on every dispatch with the handler method — return true to claim it.
     * Matched against the declared return type of the handler method.
     */
    boolean supportsReturnType(Method method);

    /**
     * Called at runtime with a single value: for elements of a mixed Collection<Object>,
     * and to select the handler for a PlainReply / LocalizedReply return value.
     */
    default boolean supportsElement(Object element) {
        return false;
    }

    /** Main dispatch entry point. */
    void handleReturnType(BotRequest botRequest, BotResponse botResponse, Object returnValue);

    /**
     * Called by the framework for a handler method's return value; override it to read
     * annotations on the method (e.g. @BotReplyMarkup). Delegates to the 3-argument variant.
     */
    default void handleReturnType(BotRequest botRequest, BotResponse botResponse,
                                  Object returnValue, Method method) {
        handleReturnType(botRequest, botResponse, returnValue);
    }
}
```

Register any `BotReturnTypeHandler` as a Spring `@Bean`. The framework collects them all and
returns the **first matching handler** — registration order matters. If no handler supports the
method's return type, the dispatch fails with an `IllegalArgumentException`.

`BotReturnTypeHandlerAdapter` (same package, since 0.0.7) is an abstract base class with these
defaults already in place — extend it and implement only `supportsReturnType` and one of the
`handleReturnType` variants.

## Built-in Handlers

| Return type | Handler class |
|---|---|
| `void` | `BotVoidReturnHandler` — no response sent |
| `String` | `BotStringReturnHandler` → `SendMessage` (honours `@BotParseMode`; skipped with a warning when the update has no chat) |
| `PlainReply` | `BotPlainReplyReturnTypeHandler` — delegates to `BotReplyActionChain` |
| `BotApiMethod<?>` | `BotBotApiMethodReturnHandler` — enqueued directly |
| `Collection<BotApiMethod<?>>` | `BotBotApiMethodsReturnHandler` — all enqueued. Wildcard element types such as `List<? extends BotApiMethod<?>>` are accepted since 0.1.0 |
| `Collection<Object>` (mixed) | `BotMixedCollectionReturnTypeHandler` — per-element dispatch |
| `LocalizedReply` *(core-i18n)* | `BotLocalizedReplyReturnTypeHandler` — delegates to `BotReplyActionChain` |

:::tip Customising reply dispatch for `PlainReply` / `LocalizedReply`
Both handlers delegate the actual Bot API call selection to a [`BotReplyActionChain`](./bot-reply-action).
Implement `BotReplyAction` to add actions like forwarding, pinning, or notification without
touching the handler itself.
:::

## Example: Custom Reply Type

Suppose you have a `RichReply` that bundles a text message and an optional photo:

### 1. Define the type

```java
public record RichReply(String text, String photoUrl, String photoCaption) {

    public static RichReply of(String text) {
        return new RichReply(text, null, null);
    }

    public RichReply withPhoto(String url, String caption) {
        return new RichReply(this.text, url, caption);
    }
}
```

### 2. Implement the handler

```java
@Component
public class RichReplyReturnTypeHandler implements BotReturnTypeHandler {

    @Override
    public boolean supportsReturnType(Method method) {
        return RichReply.class.isAssignableFrom(method.getReturnType());
    }

    @Override
    public boolean supportsElement(Object returnValue) {
        return returnValue instanceof RichReply; // needed for Collection<Object> dispatch
    }

    @Override
    public void handleReturnType(BotRequest request, BotResponse response, Object returnValue) {
        RichReply reply = (RichReply) returnValue;
        long chatId = request.getChat().getId();

        response.addBotApiMethod(SendMessage.builder()
                .chatId(chatId)
                .text(reply.text())
                .parseMode("HTML")
                .build());

        if (reply.photoUrl() != null) {
            response.addBotApiMethod(SendPhoto.builder()
                    .chatId(chatId)
                    .photo(new InputFile(reply.photoUrl()))
                    .caption(reply.photoCaption())
                    .build());
        }
    }
}
```

### 3. Use in handlers

```java
@BotController
public class ProductController {

    @BotCommand("/product")
    public RichReply onProduct() {
        return RichReply.of("<b> Product</b>\n\nPrice: $19.99")
                .withPhoto("https://example.com/product.jpg", "Front view");
    }

    @BotCommand("/text-only")
    public RichReply onTextOnly() {
        return RichReply.of("Just text, no photo.");
    }
}
```

## Example: Template Engine Integration

Render messages with Thymeleaf or FreeMarker:

```java
public record TemplateReply(String templateName, Map<String, Object> model) {}

@Component
public class TemplateReplyReturnTypeHandler implements BotReturnTypeHandler {

    private final TemplateEngine templateEngine;

    public TemplateReplyReturnTypeHandler(TemplateEngine templateEngine) {
        this.templateEngine = templateEngine;
    }

    @Override
    public boolean supportsReturnType(Method method) {
        return TemplateReply.class.isAssignableFrom(method.getReturnType());
    }

    @Override
    public void handleReturnType(BotRequest request, BotResponse response, Object returnValue) {
        TemplateReply reply = (TemplateReply) returnValue;
        Context ctx = new Context();
        ctx.setVariables(reply.model());
        String rendered = templateEngine.process(reply.templateName(), ctx);

        response.addBotApiMethod(SendMessage.builder()
                .chatId(request.getChat().getId())
                .text(rendered)
                .parseMode("HTML")
                .build());
    }
}
```

```java
@BotCommand("/invoice")
public TemplateReply onInvoice(AppUser user) {
    return new TemplateReply("invoice", Map.of("user", user, "amount", "29.99"));
}
```

## Using supportsElement for Mixed Collections

Implement `supportsElement` to participate in `Collection<Object>` dispatch. Each non-null
element goes to the first handler whose `supportsElement` returns `true`; `null` elements are
skipped, and an element no handler supports is dropped with a warning. Elements are handled
through the 3-argument `handleReturnType`, so method annotations such as `@BotParseMode` are
not applied to them:

```java
@BotCommand("/order")
public List<Object> onOrder() {
    return List.of(
        "Here is your order:", // → BotStringReturnHandler
        RichReply.of("Product A"), // → RichReplyReturnTypeHandler
        RichReply.of("Product B") // → RichReplyReturnTypeHandler
    );
}
```

## Registration Order

```java
@Component
@Order(10) // Register before built-in handlers if you need priority
public class MyReturnTypeHandler implements BotReturnTypeHandler { ... }
```

:::warning
Keep `supportsReturnType` precise. Returning `true` for `Object` captures every handler and
prevents built-in handlers from running.
:::

## When to Use Return-Type Handlers vs. BotApiMethod

Use a custom handler when:
- The same response structure is produced across many handlers
- You want to separate presentation logic from business logic
- The response involves multiple API calls (text + photo, text + keyboard)

Return `BotApiMethod<?>` directly when:
- You need exact control over a single API call
- The response is unique to that handler

---

See also:
- [Return Types (Core Concept)](../core-concepts/return-types) — built-in return types
- [Custom Reply Actions (BotReplyAction)](./bot-reply-action) — add custom Bot API calls to `PlainReply`/`LocalizedReply` dispatch
- [i18n Setup](./i18n-setup) — `LocalizedReply` usage
- [Custom Argument Resolvers](./custom-argument-resolvers) — complementary extension point
