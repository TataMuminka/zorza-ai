# Zorza AI

**Private, local AI chat client for Android.** Zorza (Polish for *aurora*) runs GGUF language models
directly on the phone through [llama.cpp](https://github.com/ggml-org/llama.cpp) — no account, no
telemetry, no Google services required for inference.

> **Early-stage project (alpha).** Zorza AI is under active development. Features are incomplete,
> the UI and data formats may change between releases, and you should expect bugs. Back up your
> chats (JSON export) before updating. Feedback and testing are very welcome.

## Status

Implemented (version 1.29):

- **Local LLM engine** — llama.cpp v1.1.1 built as a native JNI module: GGUF models, model chat
  templates, token streaming, stop, KV-cache reuse, quantized Q8_0 KV cache, automatic history
  compression, repetition-loop guard.
- **CPU inference** — optimised for arm64 (ARMv8.2-A dot-product + FP16 kernels; the loader checks
  HWCAP and shows a clear message on older ARMv8.0/8.1 CPUs). Vulkan GPU offload is compiled in for
  arm64 but intentionally blocked on PowerVR/Imagination drivers (corrupted results on Pixel/Tensor).
- **Chats** — Room database, drawer with search, rename, pin, delete, temporary chats, per-chat
  system prompt and model, Markdown rendering, think-block handling, share/export/import (JSON).
- **Model manager** — recommendations matched to device RAM, Hugging Face downloads with resume,
  size check and mandatory SHA-256 verification, GGUF metadata, tokens/s benchmark, per-chat model
  choice.
- **Web search (stage 4)** — DuckDuckGo HTML (default, no API key), SearXNG (JSON API), Tavily,
  Brave Search and Exa. API keys are stored AES-256-GCM encrypted with a key in Android Keystore.
  Search results (optionally cleaned text of the top pages) are injected into the prompt as
  untrusted data with `[1]`, `[2]` citations; sources are clickable in the answer and listed under
  it. Web search state is persistent and visible as the "Web" tool chip in the composer; the tool
  sheet allows turning it off, choosing a provider and running a connection test.
- **Attachments (stage 5.1)** — text/code files and PDFs are extracted locally, stored with the
  message (database v6) and added to the prompt as clearly marked user data with size limits.
- **Images / vision (stage 5.2, experimental)** — image attachments (jpg/png/webp/gif/bmp) with a
  vision model + `mmproj` projector selected in Settings → Model (libmtmd from llama.cpp). Image
  inference on CPU is slow; models with custom rope (M-RoPE) or exotic architectures may not work
  yet. Exported JSON omits image files.
- **Two flavours** — `full` (INTERNET permission) and `offline` (no network permission at all;
  models are imported from files, web search hidden).
- **Long-term memory** — settings section with enable/auto-save switches and manual entries,
  injected into the system prompt in a `<memories>` block; optional background extraction proposes
  JSON memory operations after each answer (local models only; skip for temporary chats).
- **Chat roles** — built-in prompt presets (Default, Developer, Translator, Analyst) plus custom roles,
  edited in Settings → Chat and switchable from the tools sheet in the composer.
- **UI** — dark theme by default, five colour palettes, Material You, AMOLED, animated aurora
  background and orb, collapsible settings, Polish/English UI from the system language.

Planned: voice input/output (stage 6), remote providers (stage 7), F-Droid polish and further
vision testing (stage 8).

## Requirements

- Android 8.0+ (API 26).
- arm64-v8a phone with ARMv8.2-A (dotprod + FP16) for on-device inference; x86_64 is supported
  for the emulator / desktop emulation (CPU only).
- Enough RAM for the chosen model (the app shows recommendations per device RAM; keep in mind
  Android's per-app memory limit, around 5 GB on a 16 GB phone).
- Building from source: JDK 17+, Android SDK with platform 36/37, NDK 28.2.x, CMake 3.22.1.
  llama.cpp sources are vendored in `third_party/llama.cpp` (see `PATCHES.md`).

## Installation

Download the latest release APK (`ZorzaAI-<version>-universal.apk`) from
[Releases](../../releases) and install it. Release builds are signed with the project key;
updates over an installed release keep working. If you previously installed a debug build, uninstall
it first (export your chats to JSON before uninstalling).

Automatic updates: add the repository URL `https://github.com/TataMuminka/zorza-ai` in
[Obtainium](https://github.com/ImranR98/Obtainium) — it tracks GitHub Releases and installs new
versions from the attached APK.

## Building

```bash
./gradlew assembleFullDebug assembleOfflineDebug   # debug builds
./gradlew testFullDebugUnitTest                    # JVM unit tests
./gradlew exportUniversalApk                       # signed release APK to APK/ and ~/Pobrane
```

Release signing reads an untracked `keystore.properties` from the repository root
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Without it the export task explains and
falls back to debug-signed APKs. Optional Vulkan support for llama.cpp is built when the host has
`glslc`, SPIRV-Headers and Vulkan-Headers under `~/opt/vulkan-deps` (overridable via Gradle
properties); otherwise the native library is CPU-only and Gradle prints a warning.

## Privacy

- No analytics, no accounts, no telemetry, no network access in the `offline` flavour.
- Chat history stays in the app's private database; Android backups are disabled
  (`allowBackup=false`).
- Web search sends only your message text to the selected search provider; API keys are stored
  encrypted with Android Keystore. Search results are treated as untrusted data in the prompt.

## License

GPL-3.0-only — see [LICENSE](LICENSE). Third-party components and their licenses are listed in
`app/src/main/assets/THIRD_PARTY_NOTICES.txt` (also shown in the app under About → Licenses).
llama.cpp and ggml are MIT-licensed; see `third_party/llama.cpp/LICENSE`.
