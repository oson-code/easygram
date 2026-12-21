---
id: contributing
title: Contributing
description: Learn how to contribute to Easygram — code conventions, module structure, build commands, pull request guidelines, and how to test your changes locally on the framework.
keywords: [contribute easygram, telegram bot framework open source, easygram development, spring boot telegram bot github]
---

# Contributing to Easygram

Thank you for your interest in contributing! This guide covers everything you need to get started.

## Prerequisites

| Tool | Minimum Version |
|------|----------------|
| Java | 17 |
| Maven | 3.8+ |
| Git | any recent version |

## Getting the Code

```bash
# Fork the repo on GitHub, then clone your fork
git clone https://github.com/<your-username>/easygram.git
cd easygram

# Add the upstream remote
git remote add upstream https://github.com/oson-code/easygram.git
```

## Building the Project

```bash
# Full build (compiles all modules, runs tests)
mvn install

# Skip tests for a faster build during development
mvn install -DskipTests

# Build a specific module
mvn install -pl core-api -am
```

No GPG key is needed: signing and Maven Central publishing only run in the `release` profile
(see [Releasing](#releasing)).

## End-to-end Tests

`e2e/` runs every sample bot in Docker against a mock Telegram Bot API, with real Kafka, RabbitMQ
and Tempo (requires Docker with Compose v2 and Python 3):

```bash
e2e/run.sh            # build, start, run all scenarios, tear down
e2e/run.sh --keep     # leave the containers running afterwards
```

See [e2e/README.md](https://github.com/oson-code/easygram/blob/main/e2e/README.md). CI runs the same suite on every pull request.

## Project Structure

```
easygram/
├── core-api/               # Public API: annotations, reply types, SPI interfaces (incl. BotChatStateService)
├── core-chatstate/         # In-memory BotChatStateService + optional Micrometer counters
├── core/                   # Core implementation: dispatcher, filters, argument resolvers, auto-config
├── core-i18n/              # i18n support: LocalizedReply, BotMessageSource, BotKeyboardFactory, Locale injection
├── core-observability/     # Micrometer observation (metrics + tracing), Actuator health and info
├── longpolling/            # Long-polling transport
├── webhook/                # Webhook transport (Spring MVC)
├── messaging-api/          # Unified broker module: publisher SPI + Kafka + RabbitMQ (producers & consumers)
├── spring-boot-starter/    # Aggregator starter (longpolling, webhook, messaging-api, core-i18n; core-observability optional)
├── samples/                # Example bots (separate Maven reactor; producer-bot is standalone)
└── e2e/                    # Docker end-to-end suite with a mock Telegram Bot API
```

**Dependency direction:** `core-api` depends on no other Easygram module. `core-chatstate` depends on `core-api`; `core` depends on `core-api` and `core-chatstate`; `core-i18n` depends on `core-api`. Transport, messaging and observability modules depend on `core`.

## Running the Samples

```bash
cd samples/<sample-name>
export BOT_TOKEN="your_telegram_bot_token"
mvn spring-boot:run
```

Samples that need a broker or an observability stack ship a `docker-compose.yml` — run
`docker compose up -d` in the sample directory first. The samples use the `library.version`
set in `samples/pom.xml` (`0.1.0`, resolved from Maven Central); to try unreleased library
changes, run `mvn install -DskipTests` at the root first.

## Code Style

- **Java 17** — use records, sealed classes, text blocks where appropriate
- **Lombok** — use `@Slf4j`, `@RequiredArgsConstructor`, etc. Avoid `@Data` on mutable types
- **Immutability** — reply types (`PlainReply`, `LocalizedReply`, etc.) are immutable; wither methods (`withMarkup`, etc.) return new instances
- **Builder pattern** — public API types expose a static inner `Builder` class with a `builder()` factory and `build()` terminal method
- **Message arguments** — use `java.text.MessageFormat` placeholders `{0}`, `{1}`, ... (0-based) with `PlainReply.of(text, args...)` and `LocalizedReply.of(key, args...)`
- **Javadoc** — all public types and methods must have Javadoc; include `@since` with the version introduced
- **No wildcard imports** — configure your IDE to expand them

## Reporting Bugs

1. Search [existing issues](https://github.com/oson-code/easygram/issues) first
2. Open a new issue with the **Bug** label
3. Include:
   - Easygram version
   - Java and Spring Boot versions
   - Minimal reproducer
   - Expected vs actual behaviour
   - Full stack trace if applicable

## Requesting Features

1. Search [existing issues](https://github.com/oson-code/easygram/issues) for similar requests
2. Open a new issue with the **Enhancement** label
3. Describe the use case and why it cannot be solved with existing APIs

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

5. **Push and open a PR** against `main`:
   ```bash
   git push origin feature/my-feature
   ```

6. In your PR description, explain what changed, reference any related issue (`Fixes #123`), and list breaking changes.

## Commit Message Conventions

Use [Conventional Commits](https://www.conventionalcommits.org/) format:

```
<type>(<scope>): <short summary>
```

| Type | When to use |
|------|-------------|
| `feat` | New feature |
| `fix` | Bug fix |
| `docs` | Documentation only |
| `refactor` | Code change that is neither a fix nor a feature |
| `test` | Adding or updating tests |
| `build` | Build system, dependencies, release configuration |
| `ci` | GitHub Actions workflows |
| `chore` | Other tooling or maintenance changes |

**Examples:**

```
feat(core-api): add builder pattern to PlainReply
fix(webhook): validate secret-token header before deserialization
docs(transports): add jprq local testing guide to webhook-guide
```

## Releasing

Releases are published to Maven Central by
[`.github/workflows/release.yml`](https://github.com/oson-code/easygram/blob/main/.github/workflows/release.yml)
when a GitHub release is published.

1. **Set the release version** on a branch and merge it to `main` through a pull request. Every
   module and both sample `library.version` properties must carry it (Maven Central versions are
   immutable — a published version can never be replaced):
   ```bash
   mvn versions:set -DnewVersion=0.0.8 -DgenerateBackupPoms=false
   mvn -f samples/pom.xml versions:set-property -Dproperty=library.version -DnewVersion=0.0.8 -DgenerateBackupPoms=false
   mvn -f samples/pom.xml versions:set -DnewVersion=0.0.8 -DgenerateBackupPoms=false
   mvn -f samples/producer-bot/pom.xml versions:set-property -Dproperty=library.version -DnewVersion=0.0.8 -DgenerateBackupPoms=false
   ```
2. **Publish a GitHub release** whose tag is the version (`0.0.8` or `v0.0.8`) on that commit.
3. The workflow runs the full CI (build, tests, samples, e2e) on the tag, checks that the tag, the
   modules and the samples all carry the same non-snapshot version, then signs the artifacts and
   uploads them to the Central Portal with automatic publishing.

The `publish` job runs in the `maven-central` GitHub environment and needs the secrets
`MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD` (a Central Portal user token), `MAVEN_GPG_KEY`
(ASCII-armored private signing key) and `MAVEN_GPG_PASSPHRASE`. Running the workflow by hand
(Actions → Release → Run workflow) never publishes: **validate** (default) uploads the signed
bundle, waits for Central to validate it and then drops it; **dry-run** only builds and signs.

To release from a workstation instead, run `mvn -P release deploy` with a `central` server in
`~/.m2/settings.xml` and the key in the local GPG keyring. The full procedure is in
[CONTRIBUTING.md](https://github.com/oson-code/easygram/blob/main/CONTRIBUTING.md#releasing).

## License

By contributing you agree that your contributions will be licensed under the [MIT License](https://github.com/oson-code/easygram/blob/main/LICENSE).
