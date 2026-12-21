---
id: exception-handling
title: Exception Handling
description: Handle exceptions in Telegram bot handlers using @BotExceptionHandler. Learn exception propagation, markup support in exception responses, and global vs per-controller handler scoping.
keywords: [BotExceptionHandler, telegram bot exception handling java, spring boot bot error handler, '@BotReplyMarkup exception', easygram exception]
---

# Exception Handling

Gracefully handle errors with `@BotExceptionHandler`.

## @BotExceptionHandler

Catch specific exceptions in a handler:

```java
@BotExceptionHandler(IllegalArgumentException.class)
public String handleValidationError(IllegalArgumentException e) {
    return "Validation failed: " + e.getMessage();
}

@BotExceptionHandler(SQLException.class)
public String handleDatabaseError(SQLException e) {
    log.error("Database error", e);
    return "Sorry, a database error occurred.";
}
```

Scope: The containing `@BotController` class only.

The `value` is required and may list several types —
`@BotExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})`. Method
parameters are resolved like those of a regular handler (`User`, `Chat`, `Update`, …); a
parameter of type `Throwable` (or a subclass) receives the exception being handled. The return
value is sent like a regular handler's (`String`, `PlainReply`, `BotApiMethod<?>`, …).

## Multiple Exception Handlers

```java
@BotController
public class MyBot {
    
    @BotExceptionHandler(IllegalArgumentException.class)
    public String handleValidation(IllegalArgumentException e) {
        return "Invalid input: " + e.getMessage();
    }
    
    @BotExceptionHandler(NullPointerException.class)
    public String handleNull(NullPointerException e) {
        return "Null error occurred";
    }
    
    @BotExceptionHandler(Exception.class)
    public String handleGeneric(Exception e) {
        return "An error occurred";
    }
}
```

Most specific exception handler is tried first. If no match, generic handlers catch it.

## @BotControllerAdvice

Global exception handling across all `@BotController` classes:

```java
@BotControllerAdvice
public class GlobalExceptionHandler {
    
    @BotExceptionHandler(UnauthorizedException.class)
    public String handleUnauthorized(UnauthorizedException e) {
        return "You don't have permission!";
    }
    
    @BotExceptionHandler(Exception.class)
    public String handleAll(Exception e) {
        log.error("Unhandled exception", e);
        return "Sorry, an error occurred!";
    }
}
```

Optional scope by packages, types, or annotations:

```java
// Scope to specific packages
@BotControllerAdvice(basePackages = "com.example.payment")
public class PaymentExceptionHandler { ... }

// Scope to specific classes
@BotControllerAdvice(assignableTypes = PaymentController.class)
public class PaymentHandler { ... }

// Scope to classes with specific annotation
@BotControllerAdvice(annotations = RequiresAuth.class)
public class AuthHandler { ... }
```

## Exception Resolution Order

1. Most specific, state-matched handler in the same `@BotController`
2. Generic handler in the same `@BotController`
3. Most specific, state-matched handler in `@BotControllerAdvice` (matching scope)
4. Generic handler in `@BotControllerAdvice`
5. If no handler matches the exception, steps 1–4 are repeated for its cause, then the cause's
   cause, and so on (e.g. a `TelegramApiException` wrapped in a `RuntimeException`); the handler
   receives the matched cause
6. Default error handling (logs the unhandled exception and rethrows it to the transport)

Exception handlers run once per exception (since 0.1.0; before, an exception could be routed
again by every filter on its way out). A failure to send a reply to Telegram is raised by
`BotApiMethodsSenderFilter` after the replies were sent, so a reply returned by the handler that
catches it is not delivered — use an injected `TelegramClient` there (see
[Filter Pipeline](filters.md)).

A `@BotExceptionHandler` inside a `@BotController` only handles exceptions raised while that
controller handled the update (since 0.1.0) — thrown by its handler methods, while processing
their return value, or by a filter after the handler ran. Exceptions from another controller, or
raised before any controller was chosen (a filter's pre-processing, "No handler found for
update"), go to `@BotControllerAdvice` handlers only.

`@BotControllerAdvice` scoping by `basePackages` matches by package prefix. When several of
`basePackages`, `assignableTypes` and `annotations` are set, a controller matching any one of
them is in scope.

If an exception handler itself throws, the secondary failure is logged as a warning and the
original exception is treated as unhandled (step 6).

## @BotChatState on Exception Handlers

`@BotExceptionHandler` methods respect `@BotChatState` — a handler annotated with a state restriction is only selected when the current chat is in one of the declared states at the time the exception occurs.

This lets you show context-appropriate error messages depending on which flow the user is currently in.

### Method-level state restriction

```java
@BotController
public class RegistrationBot {

    @BotChatState("AWAITING_NAME")
    @BotText
    public String handleName(@BotTextValue String name) {
        if (name.isBlank()) throw new IllegalArgumentException("Name cannot be blank");
        // ...
    }

    @BotChatState("AWAITING_EMAIL")
    @BotText
    public String handleEmail(@BotTextValue String email) {
        if (!email.contains("@")) throw new IllegalArgumentException("Invalid email");
        // ...
    }

    // Only fires when chat is in AWAITING_NAME state
    @BotChatState("AWAITING_NAME")
    @BotExceptionHandler(IllegalArgumentException.class)
    public String handleNameError(IllegalArgumentException e) {
        return "Please enter a valid name: " + e.getMessage();
    }

    // Only fires when chat is in AWAITING_EMAIL state
    @BotChatState("AWAITING_EMAIL")
    @BotExceptionHandler(IllegalArgumentException.class)
    public String handleEmailError(IllegalArgumentException e) {
        return "Please enter a valid email address.";
    }

    // No @BotChatState — catches any other runtime error in any state
    @BotExceptionHandler(RuntimeException.class)
    public String handleGenericError(RuntimeException e) {
        return "Something went wrong: " + e.getMessage();
    }
}
```

The state-restricted handlers win in their states because `IllegalArgumentException` is more
specific than `RuntimeException`. The chat state itself does not affect the order: two matching
handlers for the same exception type in the same group are tried in registration order. Don't
declare a state-restricted and an unrestricted handler for the same exception type.

### Class-level state restriction

Placing `@BotChatState` on the controller class applies the restriction to all `@BotExceptionHandler` methods in that class, just like it does for regular handlers:

```java
@BotController
@BotChatState("PAYMENT_FLOW")
public class PaymentController {

    @BotText
    public String handleAmount(@BotTextValue String amount) {
        // ...
    }

    // Inherited class-level state — only active during PAYMENT_FLOW
    @BotExceptionHandler(PaymentException.class)
    public String handlePaymentError(PaymentException e) {
        return "Payment failed: " + e.getMessage();
    }

    // Method-level @BotChatState with empty value overrides class-level → matches any state
    @BotChatState
    @BotExceptionHandler(Exception.class)
    public String handleAnyState(Exception e) {
        return "An error occurred.";
    }
}
```

:::note
Exception handlers do not change the chat state: `@BotForwardChatState` and `@BotClearChatState`
on an `@BotExceptionHandler` method are not applied. Inject `BotChatStateService` to change the
state from an exception handler.
:::

## Example: Complete Error Handling

```java
@BotController
public class OrderBot {
    
    @Autowired
    private OrderService orderService;
    
    @BotCommand("/order")
    public String placeOrder(@BotCommandQueryParam String orderId) {  // "/order 42" → "42"
        Order order = orderService.getOrder(orderId);  // May throw OrderNotFoundException
        return "Order: " + order.getName() + ", Price: $" + order.getPrice();
    }
    
    @BotExceptionHandler(OrderNotFoundException.class)
    public String handleOrderNotFound(OrderNotFoundException e) {
        return "Order not found: " + e.getOrderId();
    }
    
    @BotExceptionHandler(IllegalArgumentException.class)
    public String handleValidation(IllegalArgumentException e) {
        return "Invalid order ID format";
    }
}

@BotControllerAdvice
public class GlobalHandlers {
    
    @BotExceptionHandler(DatabaseException.class)
    public String handleDatabase(DatabaseException e) {
        log.error("Database error", e);
        return "Database error - please try again later";
    }
    
    @BotExceptionHandler(Exception.class)
    public String handleGeneric(Exception e) {
        log.error("Unexpected error", e);
        return "Sorry, an unexpected error occurred!";
    }
}
```

## Startup Duplicate Detection {#startup-duplicate-detection}

Easygram detects duplicate `@BotExceptionHandler` registrations at application startup,
analogous to how `BotHandlerLoader` detects duplicate routing handler mappings.

If two methods inside the **same** `@BotController` — or two methods inside
`@BotControllerAdvice` beans (advice handlers are global) — declare `@BotExceptionHandler` for
the **same exception type** and the **same effective `@BotChatState`**, the application fails to
start with a `BeanCreationException`:

```
Duplicate @BotExceptionHandler mapping detected for condition [com.example.OrderController|java.lang.RuntimeException:state:]:
  First  : OrderController#onRuntimeError
  Second : OrderController#onRuntimeErrorDuplicate
Remove or rename one of the conflicting exception handler methods.
```

### Duplicate key formula

The conflict key is: `exceptionType.getName() + ":state:" + sortedChatStateValues`, prefixed
with the declaring controller class for `@BotController` handlers.

Two handlers are duplicates when **all** of the following are identical:

| Dimension | Description |
|---|---|
| Scope | The same `@BotController` class, or both in `@BotControllerAdvice` beans |
| Exception type | The fully-qualified exception class name |
| Effective `@BotChatState` | Method-level annotation takes precedence over class-level; no annotation (or `BotChatState.ANY`) = empty state; values are de-duplicated and sorted |

### What is NOT a duplicate

```java
// ✅ Different @BotChatState — different keys, allowed
@BotChatState("CHECKOUT")
@BotExceptionHandler(ValidationException.class)
public String onValidationInCheckout() { ... }

@BotChatState("REGISTRATION")
@BotExceptionHandler(ValidationException.class)
public String onValidationInRegistration() { ... }

// ✅ Same exception in two different @BotController classes — each handles only its own
//    controller's exceptions, allowed
@BotController
public class OrderController {
    @BotExceptionHandler(IllegalStateException.class)
    public String onOrderError() { ... }
}

@BotController
public class PaymentController {
    @BotExceptionHandler(IllegalStateException.class)
    public String onPaymentError() { ... }
}

// ✅ @BotController vs @BotControllerAdvice — separate priority groups, allowed
@BotController
public class OrderController {
    @BotExceptionHandler(Exception.class)   // controller-local, priority 0
    public String onLocalError() { ... }
}

@BotControllerAdvice
public class GlobalAdvice {
    @BotExceptionHandler(Exception.class)   // global advice, priority 1 — not a duplicate
    public String onGlobalError() { ... }
}
```

### Resolving a duplicate

1. **Accidental duplicate** — remove or rename one of the conflicting methods.
2. **Intentional per-state split** — add distinct `@BotChatState` to each method so they
   have different keys.
3. **Global vs local** — move one handler to `@BotControllerAdvice`; controller-local
   handlers take priority over advice handlers for the same exception.

---

## Markup in Exception Handlers

`@BotExceptionHandler` methods participate in the full markup pipeline — the same
`@BotReplyMarkup`, `@BotClearMarkup`, state-bound keyboards, and `MarkupAware` fluent API
that work on regular handler methods work on exception handlers too.

### `@BotReplyMarkup` on an exception handler

```java
@BotControllerAdvice
public class GlobalExceptionHandler {

    // Attaches the "error_kb" keyboard to every error response
    @BotReplyMarkup("error_kb")
    @BotExceptionHandler(Exception.class)
    public String handleGeneric(Exception e) {
        log.error("Unhandled exception", e);
        return "An error occurred. Please choose an option:";
    }
}
```

### Rich return types with inline keyboards

Exception handlers can return any `MarkupAware` type. Markup annotations and fluent methods
work identically to regular handlers:

```java
@BotExceptionHandler(ValidationException.class)
public PlainReply handleValidation(ValidationException e) {
    return PlainReply.of("Invalid input: " + e.getMessage())
            .withMarkup("retry_kb");         // keyboard from registry
}

@BotExceptionHandler(PaymentException.class)
public PlainReply handlePayment(PaymentException e) {
    return PlainReply.of("Payment failed.")
            .withKeyboard(buildRetryKeyboard());  // inline keyboard built directly
}
```

### State-bound keyboards

If a keyboard is registered with `@BotChatState("SOME_STATE")`, it is automatically attached
to any exception handler response when the effective state matches — exactly as it is for
regular handlers:

```java
@BotConfiguration
public class FlowMarkups {

    // Registered as state-bound keyboard for AWAITING_PAYMENT
    @BotMarkup("payment_retry_kb")
    @BotChatState("AWAITING_PAYMENT")
    public ReplyKeyboard paymentRetryKeyboard() {
        return ReplyKeyboardMarkup.builder()
                .keyboardRow(new KeyboardRow("Retry payment"))
                .build();
    }
}

@BotController
public class PaymentController {

    @BotChatState("AWAITING_PAYMENT")
    @BotText
    public String handlePaymentInput(@BotTextValue String input) {
        // may throw PaymentException
    }

    // payment_retry_kb is automatically attached because the current state is AWAITING_PAYMENT
    @BotChatState("AWAITING_PAYMENT")
    @BotExceptionHandler(PaymentException.class)
    public String handlePaymentError(PaymentException e) {
        return "Payment failed: " + e.getMessage();
    }
}
```

### Answering callback queries from exception handlers

Exception handlers can also return `PlainReply.asAnswerCallbackQuery()` to acknowledge the
callback spinner even when an error occurs:

```java
@BotExceptionHandler(IllegalStateException.class)
public PlainReply handleInvalidCallback(IllegalStateException e) {
    return PlainReply.of("This action is no longer valid.")
            .asAnswerCallbackQuery()
            .withCallbackAlert();
}
```

## Logging Errors

```java
@BotExceptionHandler(Exception.class)
public String handleError(Exception e) {
    log.error("Handler failed", e);  // Log before responding
    return "An error occurred. Please try again.";
}
```

## Testing Exception Handlers

```java
@SpringBootTest
public class ErrorHandlingTest {
    
    @Autowired
    private MyBot bot;
    
    @Test
    public void testExceptionHandling() {
        assertThrows(
            IllegalArgumentException.class,
            () -> bot.processOrder(null)
        );
        
        String response = bot.handleValidation(
            new IllegalArgumentException("Invalid")
        );
        
        assertThat(response).contains("Validation failed");
    }
}
```

---

Ready to learn about transports? Check out [Transport Guides](../transports/long-polling-guide).
