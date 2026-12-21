# Easygram Documentation

Comprehensive documentation for [Easygram](https://github.com/oson-code/easygram) — the
annotation-driven Spring Boot framework for building Telegram bots. Built with
[Docusaurus 3](https://docusaurus.io/) and published at
[easygram.osoncode.uz](https://easygram.osoncode.uz).

---

## Quick Start (Docker — no local Node.js needed)

Everything runs inside Docker. You do not need Node.js, npm, or yarn installed on your machine.

### Development server (live reload)

```bash
cd docs/

# First time (or after adding/updating npm dependencies):
docker compose build

# Start the dev server:
docker compose up
```

Open [http://localhost:7006](http://localhost:7006).

Changes to the bind-mounted sources (`docs/`, `blog/`, `src/`, `static/`,
`versioned_docs/`, `versioned_sidebars/`, `docusaurus.config.js`, `sidebars.js`,
`versions.json`) are reflected immediately thanks to Docusaurus's hot-reload.
`node_modules` is baked into the Docker image during `docker compose build` and reused on
every subsequent start — no `npm install` on container startup.

### Production build

```bash
cd docs/
docker compose --profile production up doc-prod
```

The site is built inside the container (into `/tmp/docbuild`) and served on port 7006 with
`docusaurus serve`. To get the static files for another host, run `npm run build` (output in
`build/`).

### Stop the server

```bash
docker compose down
```

---

## Docker Compose Reference

The `docker-compose.yml` in this directory defines two services:

| Service | Profile | Purpose |
|---|---|---|
| `doc` | *(default)* | Development server with hot-reload on port 7006 |
| `doc-prod` | `production` | Production build and serve on port 7006 |

Both services build from the local `Dockerfile` (Node 20), which bakes `node_modules` into the
image layer. `npm ci` only runs during `docker compose build` — not on every container start.

---

## Directory Structure

```
docs/
 docs/ # Documentation source (Markdown)
    intro.md # What is Easygram?
    architecture.md # System design and module structure
    quick-start.md # Build your first bot in 5 minutes
    api-reference.md # All annotations, interfaces, models, configuration properties
    faq.md # Frequently asked questions
    contributing.md # How to contribute
    whatsnew-*.md # What's new in each release
   
    core-concepts/ # 6 core-concept guides
       handlers.md # All handler annotations and routing tiers
       filters.md # Filter pipeline and middleware
       parameter-injection.md # Automatic parameter resolution
       chat-state.md # Stateful workflows
       return-types.md # All supported return types
       exception-handling.md # @BotExceptionHandler
   
    transports/ # 4 transport guides
       long-polling-guide.md # Default polling transport
       webhook-guide.md # HTTPS webhook transport
       kafka-consumer-guide.md # Kafka consumer transport
       rabbitmq-consumer-guide.md # RabbitMQ consumer transport
   
    advanced/ # 11 advanced topics
       markup-system.md # @BotMarkup keyboards and the markup registry
       custom-filters.md # BotFilter — auth, rate-limiting, logging
       custom-argument-resolvers.md # BotArgumentResolver extension
       custom-return-handlers.md # BotReturnTypeHandler extension
       bot-reply-action.md # BotReplyAction SPI
       validation.md # Bean Validation on handler parameters
       i18n-setup.md # Internationalization with core-i18n
       chat-state-backends.md # Redis, JDBC, custom state backends
       broker-publishing.md # Kafka/RabbitMQ update forwarding
       observability.md # Micrometer, Prometheus, tracing
       dynamic-callback-query.md # Dynamic callback queries
   
    examples/ # 6 runnable examples
        echo-bot.md # Minimal echo bot (long-polling)
        registration-wizard.md # Multi-step state machine
        i18n-registration-bot.md # Localized registration wizard
        kafka-producer-bot.md # Updates forwarded to Kafka
        producer-bot.md # Docker-ready producer (Kafka / RabbitMQ)
        webhook-bot.md # HTTPS webhook transport
   
    migration/ # Upgrade guides between releases

 versioned_docs/ # Snapshots of older releases (one folder per version)
 versioned_sidebars/ # Sidebars of those snapshots
 versions.json # Released versions shown in the version dropdown
 blog/ # Release notes and announcements
 src/
    components/ # React components (HomepageFeatures)
    css/ # Custom CSS (branding, colors)
    pages/ # Custom pages (landing page index.js)
    theme/ # Swizzled theme components (DocSidebarItem)
 static/ # Static assets (images, favicons)
 docusaurus.config.js # Site configuration (title, navbar, footer, versions)
 sidebars.js # Navigation sidebar structure
 package.json # Node dependencies and scripts
 Dockerfile # Node image with node_modules baked in
 docker-compose.yml # Docker setup (dev + prod)
 README.md # This file
```

`ARCHITECTURE.md`, `CONFIGURATION.md`, `EXTENSION_GUIDE.md`, `OBSERVABILITY.md` and
`MIGRATION.md` in this directory are standalone Markdown notes; they are not part of the site.

---

## Writing Documentation

### Front matter

Every doc must start with YAML front matter:

```markdown
---
id: my-page
title: My Page Title
---

# My Page Title

Content here...
```

### Code blocks

Use fenced code blocks with a language identifier for syntax highlighting:

````markdown
```java
@BotCommand("/start")
public String onStart() {
    return "Hello!";
}
```
````

Supported languages: `java`, `yaml`, `xml`, `json`, `bash`, `sql`, `properties`, `javascript`,
`typescript`, and more.

### Internal links

```markdown
[Quick Start](quick-start) # same directory
[Architecture](../architecture) # parent directory
[Parameter Injection](../core-concepts/parameter-injection) # subdirectory
```

Docusaurus resolves `.md` extensions automatically — omit them in links.

### Callout blocks (admonitions)

```markdown
:::tip
This is a tip.
:::

:::note
This is a note.
:::

:::warning
This is a warning.
:::

:::danger
This is a danger alert.
:::
```

### Tables

```markdown
| Column 1 | Column 2 | Column 3 |
|---|---|---|
| Cell 1 | Cell 2 | Cell 3 |
```

---

## Configuration Files

### docusaurus.config.js

Main site configuration — title, tagline, base URL, navbar, footer, and code highlighting.
Edit here to change branding or add new navbar items.

### sidebars.js

Navigation structure. Add new pages by inserting the doc `id` into the appropriate `items`
array. The sidebar is divided into seven categories:

1. **Getting Started** — intro, architecture, quick-start
2. **Core Concepts** — handlers, filters, parameter-injection, chat-state, return-types, exception-handling
3. **Transports** — long-polling-guide, webhook-guide, kafka-consumer-guide, rabbitmq-consumer-guide
4. **Advanced** — markup-system, custom-filters, custom-argument-resolvers, custom-return-handlers, bot-reply-action, validation, i18n-setup, chat-state-backends, broker-publishing, observability, dynamic-callback-query
5. **Examples** — echo-bot, registration-wizard, i18n-registration-bot, kafka-producer-bot, producer-bot, webhook-bot
6. **Reference** — api-reference, faq, contributing
7. **Migration** — the "What's New" pages and the version-to-version migration guides

---

## Versioning

When releasing a new framework version:

```bash
# Inside the container (or with local Node.js) — snapshot the release the current docs describe:
npx docusaurus docs:version 0.1.0
```

This creates:
- `versioned_docs/version-0.1.0/`
- `versioned_sidebars/version-0.1.0-sidebars.json`
- Updates `versions.json`

Then, in `docusaurus.config.js`, set the label of the `current` docs version to the next
release, and check that the sitemap `ignorePatterns` still exclude the archived versions.
Users can switch versions via the dropdown in the navbar.

---

## Customization

### Colors

Edit `src/css/custom.css`:

```css
:root {
  --ifm-color-primary: #2a2a2a;
  --ifm-color-primary-dark: #1f1f1f;
  /* ... more color variables */
}
```

### Navbar and footer

Edit `docusaurus.config.js`:

```javascript
navbar: {
  title: 'Easygram',
  items: [
    { type: 'docsVersionDropdown', position: 'right' },
    { type: 'docSidebar', sidebarId: 'tutorialSidebar', position: 'left', label: 'Docs' },
    { to: '/blog', label: 'Blog', position: 'left' },
    { href: 'https://github.com/oson-code/easygram', label: 'GitHub', position: 'right' }
  ]
},
footer: {
  links: [ ... ],
  copyright: `Copyright ${new Date().getFullYear()} OSONCODE. MIT License.`
}
```

---

## Deployment

### Static hosting (Netlify, Vercel, Cloudflare Pages)

```bash
# With Node.js locally (or inside the container): static files are written to build/
npm ci
npm run build

# Or preview the production build with Docker on port 7006
docker compose build
docker compose --profile production up doc-prod
```

### GitHub Pages (how the site is published)

[`.github/workflows/docs.yml`](../.github/workflows/docs.yml) builds the site for every pull
request that changes `docs/` (the build fails on any broken internal link) and, on `main`,
publishes it to GitHub Pages, served at `https://easygram.osoncode.uz`. Nothing is deployed by
hand; to republish without a change, run the workflow (Actions → Docs → Run workflow).

One-time repository setup (needs admin rights):

1. Settings → Pages → Build and deployment → Source: **GitHub Actions**.
2. Settings → Pages → Custom domain: `easygram.osoncode.uz`; tick **Enforce HTTPS** once GitHub
   has issued the certificate.
3. DNS (Cloudflare): `easygram` has GitHub Pages' four `A` records (`185.199.108.153` to
   `185.199.111.153`) and four `AAAA` records (`2606:50c0:8000::153` to `2606:50c0:8003::153`),
   all **DNS only** (not proxied), so GitHub can issue the certificate. GitHub usually suggests a
   `CNAME` to `oson-code.github.io`, but a `CNAME` cannot share the name with the Maven Central
   verification `TXT` record kept on `easygram`.

Because of the custom domain the site lives at the root: `url` is
`https://easygram.osoncode.uz` and `baseUrl` is `'/'`. Without a custom domain it would be
`url: 'https://oson-code.github.io'` with `baseUrl: '/easygram/'`.

---

## Troubleshooting

### Port 7006 already in use

Edit `docker-compose.yml` and change `"7006:7006"` to `"7007:7006"`, then:

```bash
docker compose up
# Open http://localhost:7007
```

### node_modules missing or stale (dependencies changed)

```bash
docker compose build   # rebuilds the image with a fresh npm ci
docker compose up
```

### Links returning 404

- Check file path and that the `id` in front matter matches the sidebar entry
- Use relative paths: `../` to go up one directory
- Verify `sidebars.js` includes the page `id`

### CSS not updating

```bash
docker compose down && docker compose up
```

### Build fails

```bash
docker compose build
docker compose --profile production up doc-prod 2>&1 | tail -50
```

---

## Contributing

To update documentation:

1. Edit Markdown files in `docs/`
2. Run `docker compose up` to preview changes at [http://localhost:7006](http://localhost:7006)
3. Verify the production build: `docker compose --profile production up doc-prod`
4. Submit a PR with your changes

**Guidelines:**
- Keep sections focused and concise
- Use code examples liberally — real code from the samples directory when possible
- Include links to related docs
- Update `sidebars.js` if adding new pages
- Write for users who are new to the framework

---

## Learn More

- [Docusaurus Documentation](https://docusaurus.io/docs)
- [Markdown Guide](https://www.markdownguide.org/)
- [Easygram GitHub](https://github.com/oson-code/easygram)

## License

MIT — same as Easygram.
