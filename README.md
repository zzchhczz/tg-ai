<div align="center">

**English** · [Русский](README.ru.md)

</div>

<div align="center">
  <img src="assets/hero-en.svg" width="100%" alt="TG AI — Telegram AI auto-responder for Android with three glass themes">
</div>

<p align="center">
  <a href="https://github.com/zzchhczz/tg-ai/releases/latest"><img src="https://img.shields.io/badge/DOWNLOAD-APK%201.3.0-171013?style=for-the-badge&logo=android&logoColor=ff4d6d" alt="Download APK 1.3.0"></a>
  <a href="https://github.com/zzchhczz/tg-ai/actions/workflows/build.yml"><img src="https://github.com/zzchhczz/tg-ai/actions/workflows/build.yml/badge.svg" alt="Build APK"></a>
  <br>
  <img src="https://img.shields.io/badge/KOTLIN-2.1.21-171013?style=for-the-badge&logo=kotlin&logoColor=f5e6e9" alt="Kotlin 2.1.21">
  <img src="https://img.shields.io/badge/COMPOSE-171013?style=for-the-badge&logo=jetpackcompose&logoColor=f5e6e9" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/ANDROID-8.0%2B-171013?style=for-the-badge&logo=android&logoColor=f5e6e9" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/VERSION-1.3.0-171013?style=for-the-badge&logo=git&logoColor=f5e6e9" alt="Version 1.3.0">
  <img src="https://img.shields.io/badge/LICENSE-GPL--3.0--or--later-171013?style=for-the-badge&logo=opensourceinitiative&logoColor=f5e6e9" alt="License GPL-3.0-or-later">
</p>

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

**TG AI** is the old Go `tg-ai` userbot rewritten as an Android app in **Kotlin + Jetpack Compose**: an AI auto-responder for your own Telegram account with a simple, terminal-free interface. It signs in to Telegram on the phone, reads incoming messages in the chats and groups you allow, waits a human-like pause, shows “typing…” and replies with your chosen AI provider in your own style.

- **No server, no terminal, no `config.go`** — everything is configured with taps: sign in to Telegram, paste an AI key, pick chats from your real Telegram list, press Start. The built-in **welcome guide** explains what it is, why, how to set it up, which model to choose and what every setting does.
- **Three AI providers** — OpenRouter, any OpenAI-compatible API (OpenAI, DeepSeek, Groq, Together, Mistral, Ollama/LM Studio…) and Google Gemini, with an in-app model picker.
- **Three visual themes** — Minimal (the palette tints the whole UI), Liquid Glass (clear liquid glass) and Frosted Glass (real frozen glass with background blur, frost haze and ice crystals) — plus 10 palettes, a custom HEX accent, glass depth, your own background image with blur & dim, fonts and text scale.
- **Alive interface** — spring animations on switches, buttons, cards, lists, dialogs, page and section changes, staggered reveals and animated counters.
- **Chats, fixes and AI agent** — open any selected chat to read its last 50 messages (load more up to 1000), see which messages are AI, edit them in Telegram, delete them or save a correction rule; write personal instructions per chat or by name; ask the AI agent to message several contacts in one instruction.
- **Image generation** — the bot can draw a picture and send it as a photo when asked.
- **Private by design** — the AI key and Telegram session stay in private app storage; no ads, no analytics, no cloud of ours. Russian and English, switchable in the app.
- Built entirely by GitHub Actions (unit tests + debug & release APK); APKs are attached to [Releases](https://github.com/zzchhczz/tg-ai/releases/latest).

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 📥 Download

Ready APK: [**Releases → `TgAI-1.3.0.apk`**](https://github.com/zzchhczz/tg-ai/releases/latest) (version 1.3.0, versionCode 5, ~22 MB, Android 8.0+). Allow installation from unknown sources and install. The debug build and `SHA256SUMS.txt` are attached next to it.

On first launch choose the language and theme, then follow the welcome guide:

1. **Bot tab → Log in to Telegram** — phone number `+79991234567`, the code from the official Telegram chat (or SMS), the 2FA cloud password if set, or log in by QR from another device.
2. **AI tab** — choose OpenRouter / OpenAI-compatible / Gemini, paste the API key, pick a model, tap **Test connection**.
3. **Chats tab** — pick private chats and groups from your chat list, optionally add 1–3 chats for style learning, adjust timing and stop words.
4. **Bot tab → Start the bot** — a silent ongoing notification appears; the bot works in the background. Stop it with the button or from the notification.

## 📖 The welcome guide inside the app

The guide is part of the APK and opens automatically after the welcome screen (8 pages, Russian and English). In short:

### What it is and why

TG AI runs an AI auto-responder inside your own Telegram account. It is useful when you are away or do not want to answer routine messages: it keeps the conversation going in allowed chats, occasionally joins group talks and always answers pings (a reply to your message or `@your_username`).

### Which provider and model to choose

| Provider | Where to get the key | Base URL (auto-filled) | Notes |
| --- | --- | --- | --- |
| **OpenRouter** | [openrouter.ai/keys](https://openrouter.ai/keys) | `https://openrouter.ai/api/v1` | One key for GPT, Claude, Gemini, DeepSeek, Llama and more; free models have the `:free` suffix; `top_k`, `min_p`, repetition penalties and `reasoning` are sent here only |
| **OpenAI-compatible** | provider's dashboard (OpenAI, DeepSeek, Groq, Together, Mistral, Ollama/LM Studio) | e.g. `https://api.openai.com/v1`, `https://api.deepseek.com/v1`, `https://api.groq.com/openai/v1`, `http://192.168.1.10:11434/v1` | Standard `chat/completions` API; one-tap presets in the app |
| **Google Gemini** | [aistudio.google.com/app/apikey](https://aistudio.google.com/app/apikey) | `https://generativelanguage.googleapis.com/v1beta` | Native `generateContent` API; reasoning budgets for Gemini 2.5+ models |

| Use case | Model | Provider |
| --- | --- | --- |
| Cheap and fast for chatting | `openai/gpt-4o-mini` | OpenRouter / OpenAI |
| Cheap and fast for chatting | `gemini-2.5-flash` | Gemini |
| Cheap and fast for chatting | `deepseek/deepseek-chat` | OpenRouter / DeepSeek |
| Cheap and fast for chatting | `llama-3.3-70b-versatile` | Groq |
| Free (lower limits) | any OpenRouter model with the `:free` suffix | OpenRouter |
| Smarter and pricier | `openai/gpt-4o`, `anthropic/claude-3.5-sonnet`, `gemini-2.5-pro` | OpenRouter / OpenAI / Gemini |
| Vision (photos) | `gpt-4o-mini`, `gpt-4o`, `gemini-2.5-flash`, `gemini-2.5-pro` | OpenAI / OpenRouter / Gemini |

The **Model** row opens a searchable catalogue fetched from the provider (with popular presets and a “use custom model” option); **Test connection** sends a tiny prompt to verify key, URL and model.

### All settings

**AI tab — connection and generation**

| Setting | Default | What it does |
| --- | --- | --- |
| Provider | OpenRouter | OpenRouter / OpenAI-compatible / Gemini |
| API key | — | Stored only in private app storage; sent only to the chosen provider |
| Base URL | per provider | Auto-filled; editable for custom servers (cleartext HTTP allowed for LAN Ollama/LM Studio) |
| Model | `openai/gpt-4o-mini` / `gpt-4o-mini` / `gemini-2.5-flash` | Switch by provider; picker fetches the live list |
| Temperature | 0.85 | Speech variety, 0–2; 0.7–1.0 is lively, lower is drier |
| Max tokens | 300 | Maximum reply length (32–4096) |
| Chat history | 12 | How many recent messages are sent to the model (2–1000) |
| Reasoning | off | off / low / medium / high / max (OpenRouter `reasoning`, Gemini `thinkingConfig` for 2.5+) |
| top_p, top_k, min_p | 0 (off) | Word sampling limits; `top_k`/`min_p` go to OpenRouter only |
| presence / frequency / repetition penalty | 0 (off) | Penalties against repeats; repetition penalty goes to OpenRouter only |
| Understand photos | off | Download the photo, downscale to 1280 px JPEG and send to a vision model |
| Max photo size | 4 MB | Larger files are skipped |
| Read links | off | Extracts text from up to 3 links in a message |
| Chars per page | 3000 | How much text to take from each link (300–8000) |
| Generate images | off | When asked to draw something, the model returns a [IMAGE: description] tag, the app generates the picture and sends it as a photo |
| Image model | empty = provider default | `gemini-2.5-flash-image` (Gemini/OpenRouter), `gpt-image-1` (OpenAI-compatible) or your own |

**AI tab — persona and result**

| Setting | Default | What it does |
| --- | --- | --- |
| Prompt presets | Original | “Original” (the old tg-ai prompt), “Very short”, “Friendly”, “With humour”, “Assistant” — or your own text |
| System prompt | empty = built-in | The bot’s character and rules; empty uses the built-in “it’s me” prompt in Russian or English |
| Extra prompt | empty | Appended to the system prompt (bans, topics, facts about you) |
| Reply language | Auto | Auto / Russian / English |
| Clean up the reply | on | Strips markdown (`** * \``), quotes and extra line breaks so the text looks like a messenger message |
| Max characters | 3000 | Long replies are cut with an ellipsis (200–8000) |
| Test reply | — | Shows the raw model answer and the final cleaned result without sending anything to Telegram |

**Chats tab**

| Setting | Default | What it does |
| --- | --- | --- |
| Reply to everyone in private | off | Otherwise only the selected private chats are answered (the bot stays silent by default) |
| Reply in all groups | off | Otherwise only the selected groups are answered |
| Group reply chance | 15% | Chance to answer a regular (non-ping) group message; 0% = pings only |
| Group cooldown | 300 s | Minimum pause between chance-based replies in a group |
| Always answer pings | on | A ping is a reply to your message or a mention of your `@username` |
| Learn my style chats | none | 1–3 chats read on start: your messages become style samples, others’ messages give context and “who is who” |
| Messages per chat | 75 | How many recent messages to read (5–1000, paginated) |
| Remember people | on | Adds a contact list (name, id, @username) to the prompt |
| Style / others samples, max people | 60 / 20 / 40 | Caps for the learned context block (each up to 1000, 0 = none) |
| Personal personas | none | Per chat or by name/@username (smart recognition with cases and typos; several names comma-separated), scope everywhere / private / groups; each persona can have its own system prompt, extra prompt and personal instruction |
| My chats | — | Every selected chat with AI reply count; tap to open history, edit/delete AI messages or save corrections for the bot |
| Study again | — | Re-reads the chosen chats immediately |
| Stop words | `перевод, перевести, деньги, скинь, карт` | Messages containing them are skipped (group pings still answered) |

**Chats tab — timing and limits**

| Setting | Default | What it does |
| --- | --- | --- |
| Reply delay, from / to | 10 s / 180 s | Random pause before replying (0–1000 s); 0–1 s looks robotic |
| Typing speed, from / to | 2.5 / 5 chars/s | How long “typing…” stays on (reply length ÷ speed, at least 3 s) |
| Max “typing…” time | 60 s | Upper cap (0–1000 s); 0 = no “typing…”, reply instantly |
| Gap between sends | 20 s | Minimum pause between any two replies (0–1000 s, 0 = none) |
| Replies per hour | 15 | Hourly limit (0–1000); 0 = unlimited (not recommended) |

> Every numeric slider goes up to 1000 (or the documented maximum) with − / + buttons next to the value for precise tuning; old low caps were removed.

**More tab — advanced, commands, account**

- Custom `api_id` / `api_hash` (defaults are the embedded keys of the open-source Telegram Android client — like the Telegram Desktop keys in the old Go version).
- Verbose journal — writes the reason for every skip (chat not selected, chance missed, cooldown).
- Commands from your own account in any chat: **`/stop`** mutes the bot in that chat, **`/start`** or **`/unmute`** enables it again.
- Journal with incoming messages, delays, replies, token usage and cost, plus skip reasons — no logcat needed.
- Copy settings (without the API key) to the clipboard; reset the app keeping the Telegram session.

### Safety

- Automating a personal account is a **grey area of Telegram rules**. Do not spam; higher reply chance and hourly limits increase the risk of account restrictions. Defaults are conservative.
- By default the bot replies to **nobody** — you pick every chat and group.
- People may think they are talking to you. The default prompt stays vague about money, transfers, meetings and urgent topics; keep the stop words.
- The AI key and Telegram session live only on the phone; the key goes only to the selected AI provider, the session only to Telegram.

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## ✨ Features

- **Telegram login inside the app** — TDLib (the official Telegram library): phone + code, 2FA password, or QR login; the session is restored on the next launch and after reboot.
- **Chat picker** — private chats and groups from your real Telegram chat list with search, plus adding by `@username` / `t.me/…` link. No chat IDs to copy from logs.
- **My chats & AI corrections** — every selected chat opens a history view (last 50 messages, “Show more” up to 1000) with AI messages marked; edit the AI text right in Telegram, delete the message, or save a correction rule that is appended to the prompt for that chat.
- **Personal personas** — how to answer a specific chat or person: bind to a chat or use smart name recognition (cases, typos, @username, several names comma-separated), scoped to everywhere / private / groups; each persona has its own system prompt (replaces the general one), extra prompt and personal instruction. Also: chat avatars in pickers/lists, per-participant colour highlighting in groups based on avatar hue, photos visible in “My chats”, and battery-optimisation status detection.
- **AI agent** — describe in one phrase who to message and what; AI fuzzy-matches names among your selected chats, drafts messages for several people at once, you edit/send them, or toggle “write to everyone in the list”.
- **Image generation** — enabled in AI settings; on “draw …” the model returns a description, the app generates the picture (OpenAI-compatible images API, Gemini image models or OpenRouter image modality) and sends it as a Telegram photo.
- **Human-like behaviour** — random delay, “typing…” simulation, min gap, hourly limit, stop words, flood-wait retry, seeding history from the chat.
- **Style learning** — reads chosen chats; your messages become style samples (with “→ Name:” for group replies), others’ messages become context and a people list.
- **Photos and links** — optional vision input and page-text extraction for links.
- **Foreground service** — keeps the bot alive with a silent ongoing notification, Stop action and restart after reboot; battery-optimisation shortcut in the app.
- **In-app journal** — readable events and skip reasons, token and cost info per reply.
- **Full customisation** — 3 themes (Minimal / Liquid Glass / Frosted Glass), 10 palettes that tint the whole UI + custom HEX accent, glass depth, background image + blur + dim, fonts (system / serif / mono / own TTF/OTF), text scale, animations toggle, live preview.
- **Bilingual** — Russian and English everywhere, including the guide.

## 🛠 How it works

- `telegram/TelegramEngine.kt` — single TDLib client: auth, chat list, history, sending, typing, file download.
- `telegram/BotRuntime.kt` — decision engine: filters → delay → AI → sanitize → typing → limits → send, short-term history and learned context, `/stop` `/start`.
- `ai/AiClient.kt` — request builders and response parsers for OpenAI-compatible, OpenRouter and Gemini, model catalogues, connection test.
- `service/BotService.kt` — foreground service (`specialUse`) + boot receiver; `ui/` — Jetpack Compose screens and the Glass theme; `data/` — JSON config, SharedPreferences, bilingual strings and guide text.
- `app/src/test/` — pure-JVM tests for bot rules, prompts, AI request/response JSON and config round-trips.

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## ✅ Tests

Builds and unit tests run on GitHub Actions; no local build is required. **This 1.3.0 release has not been verified on a physical device yet** — CI only runs JVM tests and builds the APK, so install it and check Telegram login, the AI test button and real replies on your own phone before relying on it.

`app/src/test/...` — 55 JVM tests: `BotLogicTest` (reply sanitizing, stop words, mentions, delay/typing math, learned context, personal rules and feedback, image tags, link extraction), `AiClientTest` (endpoints, OpenAI/OpenRouter/Gemini request builders, vision parts, reasoning/thinking config, response and model-list parsing), `AgentPlannerTest` (fuzzy name matching, multi-person plan parsing, “everyone” mode), `ImageGenClientTest` (image request builders and response parsing for all three providers), `ConfigTest` (RU/EN dictionary parity, 9 guide pages, prompt presets, JSON round-trips including rules/feedback/blur, normalization).

<div align="center">
  <img src="assets/divider.svg" width="100%" alt="">
</div>

## 🔒 Privacy and limitations

- No ads, analytics or trackers; settings, key and session stay in private app storage.
- Requires your own AI provider key; usage is billed by that provider (the journal shows tokens and cost per reply when the provider reports them).
- Android may stop long-running background work on aggressive battery savers — disable battery optimisation for TG AI.
- Automating a personal Telegram account can lead to restrictions; use conservative timings and only allowed chats.
- OpenAI-compatible calls use plain `HttpURLConnection`; HTTP (non-TLS) base URLs are allowed only for local/LAN servers.

## License

Released under **GPL-3.0-or-later** — see [LICENSE](LICENSE). You may use, study, modify and distribute TG AI; any modified version you distribute must stay free under the same terms.
