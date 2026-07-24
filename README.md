# Kiana Crawler - Extreme Performance Web Crawler

> Industrial-grade Android crawler with Rust core, Python async engine, and Cloudflare edge backend.

## Architecture

| Layer | Technology | Role |
|-------|-----------|------|
| **UI** | Kotlin + Jetpack Compose (Material 3) | Dark-themed dashboard, real-time stats |
| **Core Engine** | Rust (ureq + scraper + Bloom filter) | HTTP client, HTML parser, URL dedup |
| **Crawler** | Python (aiohttp + lxml) via Chaquopy | Async high-concurrency HTTP crawling |
| **AI** | TFLite (local) + Cloudflare Workers AI (cloud) | Dual-layer inference: classification, summarization, embeddings |
| **Backend** | Cloudflare Workers + Durable Objects | Anti-detection proxy, distributed task queue, Workers AI |
| **Storage** | R2 + D1 + KV + Vectorize | Page snapshots, metadata, config, vector search |

## Three-Tier Crawl Strategy

1. **Tier 1 - HTTP Direct**: Rust ureq / Python aiohttp (fastest, static pages)
2. **Tier 2 - WebView**: Android WebView JS rendering (dynamic pages)
3. **Tier 3 - Cloudflare Browser Rendering**: Cloud-edge Puppeteer (complex anti-crawl)

## Project Structure

```
kiana-next/
├── android/          # Android app (Kotlin + Compose + Chaquopy)
├── rust-core/        # Rust JNI engine (ureq, scraper, Bloom filter)
├── python-crawler/   # Python crawler (aiohttp, lxml)
├── cloudflare/       # Cloudflare Workers backend
└── proto/            # Protobuf schemas
```

## Getting Started

### Prerequisites
- Android Studio (Hedgehog+)
- Rust + cargo-ndk
- Node.js 20+ (for Cloudflare Workers)
- Cloudflare account (Workers Paid plan recommended)

### Build

```bash
# Build Rust core
cd rust-core
cargo ndk -t arm64-v8a -t x86_64 -o ../android/app/src/main/jniLibs build --release

# Build Cloudflare Workers
cd cloudflare
npm install
npx wrangler deploy

# Build Android app
cd android
./gradlew assembleRelease
```

## License

MIT
