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
- [Releasing](#releasing)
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

No GPG key is needed: signing and Maven Central publishing only run in the `release` profile
(see [Releasing](#releasing)).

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
├── core-api/               # Public API: annotations, reply types, SPI interfaces (incl. BotChatStateService)
├── core-chatstate/         # In-memory BotChatStateService + optional Micrometer counters
├── core/                   # Core implementation: dispatcher, filters, argument resolvers, auto-config
├── core-i18n/              # i18n support: LocalizedReply, BotMessageSource, BotKeyboardFactory, Locale injection
├── core-observability/     # Micrometer observation (metrics + tracing), Actuator health and info
├── longpolling/            # Long-polling transport
├── webhook/                # Webhook transport (Spring MVC)
├── messaging-api/          # BotUpdatePublisher SPI, Kafka/RabbitMQ publishers and consumer transports
├── spring-boot-starter/    # Aggregator starter (longpolling, webhook, messaging-api, core-i18n; core-observability optional)
├── samples/                # Example bots (separate Maven reactor; producer-bot is standalone)
└── e2e/                    # Docker end-to-end suite with a mock Telegram Bot API
```

**Dependency direction:** every module inherits `spring-boot-starter`, `telegrambots-client` and Lombok from the parent POM. `core-api` depends on no other Easygram module. `core-chatstate` depends on `core-api`; `core` depends on `core-api` and `core-chatstate`; `core-i18n` depends on `core-api`. Transport, messaging and observability modules depend on `core`.

---

## Running the Samples

```bash
cd samples/<sample-name>
export BOT_TOKEN="your_telegram_bot_token"
mvn spring-boot:run
```

Samples that need a broker or an observability stack ship a `docker-compose.yml` — run
`docker compose up -d` in the sample directory first. The samples use the `library.version`
set in `samples/pom.xml`; to try unreleased library changes, run `mvn install -DskipTests` at
the root first. See [samples/README.md](samples/README.md).

---

## Code Style

- **Java 17** — use records, sealed classes, text blocks where appropriate
- **Lombok** — use `@Slf4j`, `@RequiredArgsConstructor`, etc. Avoid `@Data` on mutable types
- **Immutability** — reply types (`PlainReply`, `LocalizedReply`, etc.) are immutable; wither methods return new instances
- **Builder pattern** — public API types expose a static inner `Builder` class with a `builder()` factory method and `build()` terminal method
- **Message arguments** — use `java.text.MessageFormat` placeholders `{0}`, `{1}`, ... (0-based) with `PlainReply.of(text, args...)` and `LocalizedReply.of(key, args...)`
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
| `build` | Build system, dependencies, release configuration |
| `ci` | GitHub Actions workflows |
| `chore` | Other tooling or maintenance changes |

**Examples:**

```
feat(core-api): add builder pattern to PlainReply
fix(webhook): validate secret-token header before deserialization
docs(transports): add jprq local testing guide to webhook-guide
```

---

## Releasing

Releases are published to Maven Central by [`.github/workflows/release.yml`](.github/workflows/release.yml)
when a GitHub release is published.

1. **Set the release version** on a branch and merge it to `main` through a pull request. Every
   module and both sample `library.version` properties must carry it (Maven Central versions are
   immutable — a published version can never be replaced):
   ```bash
   V=0.1.1
   mvn versions:set -DnewVersion=$V -DgenerateBackupPoms=false
   mvn -f samples/pom.xml versions:set-property -Dproperty=library.version -DnewVersion=$V -DgenerateBackupPoms=false
   mvn -f samples/pom.xml versions:set -DnewVersion=$V -DgenerateBackupPoms=false
   mvn -f samples/producer-bot/pom.xml versions:set-property -Dproperty=library.version -DnewVersion=$V -DgenerateBackupPoms=false
   mvn -f samples/producer-bot/pom.xml versions:set -DnewVersion=$V -DgenerateBackupPoms=false
   mvn -f e2e/telegram-mock-server/pom.xml versions:set -DnewVersion=$V -DgenerateBackupPoms=false
   ```
   Also update the version in the dependency snippets of the README and the guides, and add a
   *What's New* page and a migration guide under `docs/docs/`.
2. **Publish a GitHub release** whose tag is the version (`0.1.1` or `v0.1.1`; earlier releases
   use no `v`) on that commit.
3. The workflow runs the full CI (build, tests, samples, e2e) on the tag, checks that the tag, the
   modules and the samples all carry the same non-snapshot version, then signs the artifacts and
   uploads them to the Central Portal with automatic publishing. The job finishes once Central
   reports the release as published; it appears on Maven Central shortly after.

The `publish` job runs in the `maven-central` GitHub environment; add required reviewers there for
a manual approval step. It needs four secrets (repository or environment):

| Secret | Value |
|---|---|
| `MAVEN_CENTRAL_USERNAME` | Central Portal user token — username (central.sonatype.com → Account → Generate User Token) |
| `MAVEN_CENTRAL_PASSWORD` | Central Portal user token — password |
| `MAVEN_GPG_KEY` | ASCII-armored private signing key: `gpg --armor --export-secret-keys <key-id>` |
| `MAVEN_GPG_PASSPHRASE` | Passphrase of that key |

The key's public part must be on a public key server (e.g. `gpg --keyserver keys.openpgp.org --send-keys <key-id>`).
Running the workflow by hand (Actions → Release → Run workflow) never publishes:

- **validate** (default): signs, uploads the bundle to the Central Portal, waits until Central has
  validated it (signatures, POM metadata, sources, javadoc), then drops the deployment. Use it to
  test the secrets and the artifacts before a release.
- **dry-run**: builds and signs only; nothing is uploaded.

To release from a workstation instead: `mvn -P release deploy`, with a `central` server holding the
user token in `~/.m2/settings.xml` and the key in the local GPG keyring. Add
`-DautoPublish=true -DwaitUntil=published` to skip the manual "Publish" step in the Central Portal.

---

## License

By contributing to Easygram you agree that your contributions will be licensed under the [MIT License](LICENSE).

Copyright (c) 2026 OSONCODE
