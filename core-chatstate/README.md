# core-chatstate

> Per-chat conversational state management for the Easygram framework.
> Ships with a thread-safe in-memory default and a clean interface for plugging in
> Redis, JDBC, or any other persistence layer.

---

## Table of Contents

- [Maven Dependency](#maven-dependency)
- [How It Works](#how-it-works)
- [BotChatStateService Interface](#botchatstateservice-interface)
- [@BotChatState Annotation](#botchatstate-annotation)
  - [Method-level](#method-level)
  - [Class-level (default for all handlers)](#class-level-default-for-all-handlers)
  - [Class-level with method-level override](#class-level-with-method-level-override)
- [Annotation-driven State Transitions](#annotation-driven-state-transitions)
  - [@BotForwardChatState](#botforwardchatstate)
  - [@BotClearChatState](#botclearchatstate)
- [State-bound Keyboards](#state-bound-keyboards)
- [Enum-based States (recommended)](#enum-based-states-recommended)
- [Multi-step Wizard Example](#multi-step-wizard-example)
- [Replacing the Default with a Persistent Backend](#replacing-the-default-with-a-persistent-backend)
  - [Redis](#redis)
  - [JDBC / JPA](#jdbc--jpa)
- [Micrometer Metrics](#micrometer-metrics)
  - [Counters](#counters)
  - [Custom BotChatStateMetrics implementation](#custom-botchatstatemetrics-implementation)
- [See Also](#see-also)

---

## Maven Dependency

```xml
<dependency>
    <groupId>uz.osoncode.easygram</groupId>
    <artifactId>core-chatstate</artifactId>
    <version>0.1.0</version>
</dependency>
```

> **Note:** `core-chatstate` is a dependency of `core`, so it is pulled in transitively by
> `longpolling`, `webhook`, `messaging-api`, and `spring-boot-starter`. You only need this
> explicit dependency when building a custom transport module.

---

## How It Works

`InMemoryBotChatStateService` is registered automatically via `@ConditionalOnMissingBean`.
The framework's dispatcher checks `@BotChatState` metadata on each candidate handler
method against the current state before routing an incoming update. State is keyed by
**chat ID** (`Chat.getId()`), which equals the user ID in private chats.

The in-memory default logs a `WARN` at startup: state is lost on restart and not shared between
instances — replace it for production (see [below](#replacing-the-default-with-a-persistent-backend)).

```mermaid
flowchart TD
    U[Incoming Update] --> D[BotDispatcher]
    D -->|for each candidate handler| G{Has @BotChatState?}
    G -->|No| MATCH[Handler matches ✅]
    G -->|Yes| S[Read BotChatStateService\ngetState chatId]
    S --> C{State in\nannotation values?}
    C -->|Yes| MATCH
    C -->|No| SKIP[Skip handler ❌]
    MATCH --> INVOKE[Invoke handler method]
```

---

## BotChatStateService Interface

```java
public interface BotChatStateService {

    /** Returns the current state string, or null if none is set. */
    String getState(Long chatId);

    /** Stores state; null is rejected with IllegalArgumentException — use clearState. */
    void setState(Long chatId, String state);

    /** Removes the current state. */
    void clearState(Long chatId);

    // --- Enum-friendly overloads (default methods) ---

    /** Stores enum.name() as the state string. */
    default void setState(Long chatId, Enum<?> state);

    /** Returns the stored state parsed as an enum constant, or null. */
    default <T extends Enum<T>> T getStateAs(Long chatId, Class<T> type);
}
```

Inject `BotChatStateService` through the `@BotController` constructor (it is **not** resolved as a
handler method parameter):

```java
@BotController
public class MyController {

    private final BotChatStateService chatState;

    public MyController(BotChatStateService chatState) {
        this.chatState = chatState;
    }
}
```

---

## @BotChatState Annotation

`@BotChatState` restricts a handler to run only when the chat is in one of the listed states.

### Method-level

```java
@BotController
public class OrderFlow {

    private final BotChatStateService states;

    public OrderFlow(BotChatStateService states) {
        this.states = states;
    }

    @BotCommand("/order")
    public String startOrder(Chat chat) {
        states.setState(chat.getId(), "AWAITING_PRODUCT");
        return "Which product would you like to order?";
    }

    @BotTextDefault
    @BotChatState("AWAITING_PRODUCT")
    public String collectProduct(@BotTextValue String product, Chat chat) {
        states.setState(chat.getId(), "AWAITING_QUANTITY");
        return "How many units of \"" + product + "\"?";
    }

    @BotTextDefault
    @BotChatState("AWAITING_QUANTITY")
    public String collectQuantity(@BotTextValue String qty, Chat chat) {
        states.clearState(chat.getId());
        return "Order placed: " + qty + " unit(s). Thank you!";
    }
}
```

### Class-level (default for all handlers)

Apply `@BotChatState` to the **class** to set a default guard for every handler inside it.
All methods inherit the restriction without repeating the annotation:

```java
@BotController
@BotChatState("REGISTRATION")   // all handlers here require REGISTRATION state
public class RegistrationFlow {

    @BotTextDefault
    public String handleStep(@BotTextValue String text, ...) { ... }

    @BotContact
    public String handleContact(Contact contact, ...) { ... }
}
```

### Class-level with method-level override

A method can declare its own `@BotChatState` to **override** the class-level default.
An empty array (`@BotChatState` with no values, or `@BotChatState(BotChatState.ANY)`) means
"no state restriction" — useful for an entry-point command that should be reachable regardless of
where the user is:

```java
@BotController
@BotChatState({"AWAITING_NAME", "AWAITING_EMAIL"})   // default for all methods
public class ProfileWizard {

    @BotCommand("/profile")
    @BotChatState       // empty → override class default → accept any state
    @BotForwardChatState("AWAITING_NAME")
    public String startWizard() {
        return "What's your name?";
    }

    @BotTextDefault
    @BotChatState("AWAITING_NAME")
    public String collectName(@BotTextValue String name, ...) { ... }

    @BotTextDefault
    @BotChatState("AWAITING_EMAIL")
    public String collectEmail(@BotTextValue String email, ...) { ... }
}
```

---

## Annotation-driven State Transitions

Calling `BotChatStateService.setState(...)` in every handler is repetitive when the
transition is unconditional. The `@BotForwardChatState` and `@BotClearChatState`
annotations (from `core-api`) let the framework apply the transition **automatically
after a successful handler return**.

### @BotForwardChatState

```java
import uz.osoncode.easygram.core.bind.annotation.BotForwardChatState;

@BotCommand("/register")
@BotChatState            // reachable from any state
@BotForwardChatState("AWAITING_NAME")
public String startRegistration() {
    return "Step 1/3 — What is your full name?";
}

@BotTextDefault
@BotChatState("AWAITING_NAME")
@BotForwardChatState("AWAITING_AGE")
public String collectName(@BotTextValue String name) {
    return "✅ Name: " + name + "\nStep 2/3 — How old are you?";
}
```

The state is set to the annotation value **after** the method returns without error.
No `BotChatStateService` field is needed at all. `@BotForwardChatState(BotForwardChatState.ANY)`
(a blank value) clears the state instead.

### @BotClearChatState

```java
import uz.osoncode.easygram.core.bind.annotation.BotClearChatState;

@BotTextDefault
@BotChatState("AWAITING_CITY")
@BotClearChatState
public String collectCity(@BotTextValue String city) {
    return "🎉 Registration complete! City: " + city;
    // state is automatically cleared after this method returns
}
```

### Precedence rules

- If **both** annotations are present on the same method, `@BotClearChatState` takes precedence.
- Both annotations are **silently ignored** if no `BotChatStateService` bean is present or the
  update has no chat.
- The transition runs only when the handler method and the processing of its return value complete
  without an exception — on error the state is left unchanged.

### When to keep manual service calls

Annotations apply **unconditionally** after the handler returns. If the transition
depends on runtime conditions (e.g. advance only when input is valid, stay in the same
state on validation failure), continue using `BotChatStateService` directly
(`states` below is the constructor-injected service):

```java
@BotTextDefault
@BotChatState("AWAITING_AGE")
public String collectAge(@BotTextValue String ageText, Chat chat) {
    try {
        int age = Integer.parseInt(ageText.trim());
        states.setState(chat.getId(), "AWAITING_CITY");    // conditional advance
        return "✅ Age: " + age + "\nStep 3/3 — Which city do you live in?";
    } catch (NumberFormatException e) {
        return "⚠️ Please enter a valid number.";           // state unchanged
    }
}
```

---

## State-bound Keyboards

A `@BotMarkup` method in a `@BotConfiguration` class that also carries `@BotChatState("STATE")`
becomes the default keyboard for that state. A handler returning a `String`, `PlainReply` or
`LocalizedReply` that sets no keyboard, markup ID, `removeMarkup()`, `@BotReplyMarkup` or
`@BotClearMarkup` gets the keyboard of the state it leads to — the `@BotForwardChatState` value if
present, otherwise the chat's current state (none after `@BotClearChatState`):

```java
@BotConfiguration
public class WizardMarkups {

    @BotMarkup("kb_cancel")
    @BotChatState({"AWAITING_NAME", "AWAITING_AGE", "AWAITING_CITY"})
    public ReplyKeyboard cancelKeyboard() {
        return ReplyKeyboardMarkup.builder()
                .keyboardRow(new KeyboardRow("❌ Cancel"))
                .resizeKeyboard(true)
                .build();
    }
}
```

In edit-message replies only an `InlineKeyboardMarkup` is applied, because Telegram cannot attach a
reply keyboard to an edited message.

---

## Enum-based States (recommended)

Using an `enum` instead of raw strings gives compile-time safety and IDE autocompletion.
`BotChatStateService` has built-in overloads for enums:

```java
public enum OrderState {
    AWAITING_PRODUCT,
    AWAITING_QUANTITY
}
```

```java
// Store an enum constant
states.setState(chatId, OrderState.AWAITING_PRODUCT);

// Retrieve and parse back
OrderState current = states.getStateAs(chatId, OrderState.class);

// Clear state
states.clearState(chatId);
```

Use the enum's `.name()` string in `@BotChatState`:

```java
@BotTextDefault
@BotChatState("AWAITING_PRODUCT")   // matches OrderState.AWAITING_PRODUCT.name()
public String collectProduct(...) { ... }
```

---

## Multi-step Wizard Example

A three-step registration flow using **annotation-driven state transitions** — no
`BotChatStateService` injection needed except for the conditional `collectAge` step:

```mermaid
stateDiagram-v2
    [*] --> Idle : (no state)
    Idle --> AWAITING_NAME : /register
    AWAITING_NAME --> AWAITING_AGE : valid name sent
    AWAITING_AGE --> AWAITING_AGE : invalid age (re-prompt)
    AWAITING_AGE --> AWAITING_CITY : valid age sent
    AWAITING_CITY --> Idle : city sent → complete ✅
    AWAITING_NAME --> Idle : /cancel
    AWAITING_AGE --> Idle : /cancel
    AWAITING_CITY --> Idle : /cancel
```

```java
public enum RegistrationState {
    AWAITING_NAME, AWAITING_AGE, AWAITING_CITY
}

@BotController
@BotChatState({"AWAITING_NAME", "AWAITING_AGE", "AWAITING_CITY"})
public class RegistrationFlowController {

    private final BotChatStateService states;

    public RegistrationFlowController(BotChatStateService states) {
        this.states = states;
    }

    @BotCommand("/register")
    @BotChatState            // override class guard — reachable from any state
    @BotForwardChatState("AWAITING_NAME")
    public String startRegistration() {
        return "Step 1/3 — What is your full name?";
    }

    @BotTextDefault
    @BotChatState("AWAITING_NAME")
    @BotForwardChatState("AWAITING_AGE")
    public String collectName(@BotTextValue String name) {
        return "✅ Name: " + name + "\nStep 2/3 — How old are you?";
    }

    // Conditional transition — must use BotChatStateService directly
    @BotTextDefault
    @BotChatState("AWAITING_AGE")
    public String collectAge(@BotTextValue String ageText, Chat chat) {
        try {
            int age = Integer.parseInt(ageText.trim());
            states.setState(chat.getId(), RegistrationState.AWAITING_CITY);
            return "✅ Age: " + age + "\nStep 3/3 — Which city do you live in?";
        } catch (NumberFormatException e) {
            return "⚠️ Please enter a number.";
        }
    }

    @BotTextDefault
    @BotChatState("AWAITING_CITY")
    @BotClearChatState
    public String collectCity(@BotTextValue String city) {
        return "🎉 Registration complete! City: " + city;
    }
}

@BotController
public class GlobalCommandController {

    private final BotChatStateService chatState;

    public GlobalCommandController(BotChatStateService chatState) {
        this.chatState = chatState;
    }

    @BotCommand("/cancel")
    @BotClearChatState
    public String cancel(Chat chat) {
        String state = chatState.getState(chat.getId());
        return state == null
               ? "No active wizard."
               : "❌ Wizard cancelled. Use /register to start over.";
    }

    @BotCommand("/status")
    public String status(Chat chat) {
        RegistrationState s = chatState.getStateAs(chat.getId(), RegistrationState.class);
        return s == null ? "No active wizard." : "Current step: " + s;
    }
}
```

> A fully runnable version of this example is in [`samples/chatstate-bot`](../samples/chatstate-bot).

---

## Replacing the Default with a Persistent Backend

`InMemoryBotChatStateService` stores state in a `ConcurrentHashMap`. State is lost on
restart and is not shared across multiple instances. For production, provide your own
`BotChatStateService` bean — `@ConditionalOnMissingBean` ensures the default is skipped.

### Redis

```java
@Bean
public BotChatStateService redisChatStateService(StringRedisTemplate redis) {
    return new BotChatStateService() {

        private static final String KEY_PREFIX = "bot:state:";

        @Override
        public String getState(Long chatId) {
            return redis.opsForValue().get(KEY_PREFIX + chatId);
        }

        @Override
        public void setState(Long chatId, String state) {
            if (state == null) {
                throw new IllegalArgumentException("use clearState(chatId)");
            }
            redis.opsForValue().set(KEY_PREFIX + chatId, state);
        }

        @Override
        public void clearState(Long chatId) {
            redis.delete(KEY_PREFIX + chatId);
        }
    };
}
```

Add a TTL to automatically expire abandoned conversations:

```java
redis.opsForValue().set(key, state, Duration.ofHours(24));
```

### JDBC / JPA

```java
@Bean
public BotChatStateService jdbcChatStateService(JdbcTemplate jdbc) {
    // Assumes table: CREATE TABLE bot_chat_state (chat_id BIGINT PRIMARY KEY, state VARCHAR(255));
    return new BotChatStateService() {

        @Override
        public String getState(Long chatId) {
            // queryForList: no row → empty list (queryForObject would throw)
            return jdbc.queryForList(
                "SELECT state FROM bot_chat_state WHERE chat_id = ?",
                String.class, chatId).stream().findFirst().orElse(null);
        }

        @Override
        public void setState(Long chatId, String state) {
            if (state == null) {
                throw new IllegalArgumentException("use clearState(chatId)");
            }
            jdbc.update("""
                INSERT INTO bot_chat_state (chat_id, state)
                VALUES (?, ?)
                ON CONFLICT (chat_id) DO UPDATE SET state = EXCLUDED.state
                """, chatId, state);
        }

        @Override
        public void clearState(Long chatId) {
            jdbc.update("DELETE FROM bot_chat_state WHERE chat_id = ?", chatId);
        }
    };
}
```

---

## Micrometer Metrics

`InMemoryBotChatStateService` emits counters automatically when `micrometer-core` and a
`MeterRegistry` bean are on the classpath. No configuration is required — the instrumented
variant is wired by `ChatStateAutoConfiguration` only when Micrometer is present. When
Micrometer is absent the service starts with no-op metrics and the application context is
unaffected.

### Counters

| Metric name | Tags | Description |
|---|---|---|
| `easygram.chatstate.get` | `result=hit` | State look-ups that returned a non-null value |
| `easygram.chatstate.get` | `result=miss` | State look-ups where no state was stored |
| `easygram.chatstate.set` | — | State writes (`setState(chatId, value)`) |
| `easygram.chatstate.clear` | — | State removals (`clearState(chatId)`) |

Enable the Prometheus endpoint to scrape these counters:

```yaml
management:
  endpoints:
    web:
      exposure:
        include: prometheus
```

### Custom BotChatStateMetrics implementation

`BotChatStateMetrics` is a public SPI. Implement it if you want to plug in a different
metrics back-end (e.g. Dropwizard, StatsD) or extend the set of tags:

```java
@Configuration
public class MyMetricsConfig {

    @Bean
    @ConditionalOnMissingBean(BotChatStateService.class)
    public BotChatStateService chatStateService() {
        return new InMemoryBotChatStateService(new MyCustomMetrics());
    }

    static class MyCustomMetrics implements BotChatStateMetrics {
        @Override public void recordGet(boolean hit) { /* your impl */ }
        @Override public void recordSet()           { /* your impl */ }
        @Override public void recordClear()         { /* your impl */ }
    }
}
```

> When you supply your own `BotChatStateService` bean, `ChatStateAutoConfiguration` is
> skipped entirely — declare `BotChatStateMetrics` handling inline as shown above.

---

## See Also

- [`samples/chatstate-bot`](../samples/chatstate-bot) — fully runnable registration wizard
- [core/README.md](../core/README.md) — handler annotations and processing pipeline
- [core-api/README.md](../core-api/README.md) — `@BotChatState` annotation reference
