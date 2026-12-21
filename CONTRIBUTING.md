# Contributing to Easygram

Thank you for your interest in contributing! This guide covers everything you need to get started.

## Table of Contents

- [Code of Conduct](#code-of-conduct)
- [Prerequisites](#prerequisites)
- [Getting the Code](#getting-the-code)
- [Building the Project](#building-the-project)
- [End-to-end Tests](#end-to-end-tests)
- [Project Structure](#project-structure)
- [Running the Samples](#running-the-samples)
- [Code Style](#code-style)
- [Reporting Bugs](#reporting-bugs)
- [Requesting Features](#requesting-features)
- [Submitting a Pull Request](#submitting-a-pull-request)
- [Commit Message Conventions](#commit-message-conventions)
- [License](#license)

---

## Code of Conduct

Be respectful and constructive. We welcome contributors of all backgrounds and experience levels.

---

## Prerequisites

| Tool | Minimum Version |
|------|----------------|
| Java | 17 |
| Maven | 3.8+ |
| Git | any recent version |

---

## Getting the Code

```bash
# Fork the repo on GitHub, then clone your fork
git clone https://github.com/<your-username>/easygram.git
cd easygram

# Add the upstream remote
git remote add upstream https://github.com/oson-code/easygram.git
```

---

## Building the Project

```bash
# Full build (compiles all modules, runs tests)
mvn install

# Skip tests for a faster build during development
mvn install -DskipTests

# Build a specific module
mvn install -pl core-api -am
```

No GPG key is needed: signing and Maven Central publishing only run in the `release` profile.

---

## End-to-end Tests

`e2e/` runs every sample bot in Docker against a mock Telegram Bot API, with real Kafka, RabbitMQ
and Tempo (requires Docker with Compose v2 and Python 3):

```bash
e2e/run.sh            # build, start, run all scenarios, tear down
e2e/run.sh --keep     # leave the containers running afterwards
```

See [e2e/README.md](e2e/README.md). CI runs the same suite on every pull request.

---

## Project Structure

```
easygram/
├── core-api/               # Public API: annotations, reply types, interfaces
├── core/                   # Core implementation: dispatcher, filters, auto-config
├── core-i18n/              # i18n support: LocalizedReply, LocalizedTemplate
├── core-chatstate/         # Chat state persistence interfaces
├── core-observability/     # Micrometer metrics and actuator endpoint
├── longpolling/            # Long-polling transport
├── webhook/                # Webhook transport
├── messaging-api/          # Messaging abstraction (BotUpdatePublisher)
├── messaging-producer/     # Producer type selection auto-config
├── messaging-consumer/     # Consumer type selection auto-config
├── messaging-kafka/        # Kafka publisher implementation
├── messaging-kafka-consumer/  # Kafka consumer transport
├── messaging-rabbit/       # RabbitMQ publisher implementation
├── messaging-rabbit-consumer/ # RabbitMQ consumer transport
├── spring-boot-starter/    # Aggregator starter (includes all transports)
└── samples/                # Example bots
```

**Dependency direction:** `core-api` has no framework dependencies. Everything else depends on `core-api`. `core` depends on `core-api`. Transport/messaging modules depend on `core`.

---

## Running the Samples

```bash
cd samples/<sample-name>
export BOT_TOKEN="your_telegram_bot_token"
mvn spring-boot:run
```

---

## Code Style

- **Java 17** — use records, sealed classes, text blocks where appropriate
- **Lombok** — use `@Slf4j`, `@RequiredArgsConstructor`, etc. Avoid `@Data` on mutable types
- **Immutability** — reply types (`PlainReply`, `LocalizedReply`, etc.) are immutable; wither methods return new instances
- **Builder pattern** — public API types expose a static inner `Builder` class with a `builder()` factory method and `build()` terminal method
- **Template tokens** — use `#{0}`, `#{1}`, ... (0-based) for positional substitution in `PlainTextTemplate` and `LocalizedTemplate`
- **Javadoc** — all public types and methods must have Javadoc; include `@since` tag with the version it was introduced
- **No wildcard imports** — configure your IDE to expand them

---

## Reporting Bugs

1. Search [existing issues](https://github.com/oson-code/easygram/issues) first
2. Open a new issue with the **Bug** label
3. Include:
   - Easygram version
   - Java and Spring Boot versions
   - Minimal reproducer (code snippet or sample project)
   - Expected vs actual behaviour
   - Full stack trace if applicable

---

## Requesting Features

1. Search [existing issues](https://github.com/oson-code/easygram/issues) for similar requests
2. Open a new issue with the **Enhancement** label
3. Describe the use case and why it cannot be solved with existing APIs

---

## Submitting a Pull Request

1. **Create a branch** from `main`:
   ```bash
   git checkout -b feature/my-feature
   ```

2. **Make your changes** — keep them focused on a single concern

3. **Build and verify:**
   ```bash
   mvn install
   e2e/run.sh   # optional locally — CI runs it on the pull request
   ```

4. **Commit** following the [conventions below](#commit-message-conventions)

5. **Push** and open a PR against `main`:
   ```bash
   git push origin feature/my-feature
   ```

6. In your PR description:
   - Explain what changed and why
   - Reference any related issue (`Fixes #123`)
   - List any breaking changes

PRs are reviewed by the maintainers. Please be patient and responsive to feedback.

---

## Commit Message Conventions

Use the [Conventional Commits](https://www.conventionalcommits.org/) format:

```
<type>(<scope>): <short summary>

[optional body]

[optional footer]
```

**Types:**

| Type | When to use |
|------|-------------|
| `feat` | New feature |
| `fix` | Bug fix |
| `docs` | Documentation only |
| `refactor` | Code change that is neither a fix nor a feature |
| `test` | Adding or updating tests |
| `chore` | Build, CI, or tooling changes |

**Examples:**

```
feat(core-api): add builder pattern to PlainReply
fix(webhook): validate secret-token header before deserialization
docs(transports): add jprq local testing guide to webhook-guide
```

---

## License

By contributing to Easygram you agree that your contributions will be licensed under the [MIT License](LICENSE).

Copyright (c) 2026 OSONCODE
