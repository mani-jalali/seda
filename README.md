<div align="center">

<img src="assets/banner.svg" alt="Seda banner" width="100%"/>

# Seda · صدا

**Speak. It types.** Offline Persian + English speech-to-text for Android & Windows.

[English](README.md) · [فارسی](README.fa.md) · [العربية](README.ar.md)

![License](https://img.shields.io/badge/license-GPL--3.0-76C900)
![Platform](https://img.shields.io/badge/platform-Android%20%7C%20Windows-111111)
![Offline](https://img.shields.io/badge/100%25-offline-76C900)
![No Internet](https://img.shields.io/badge/INTERNET%20permission-none-111111)
![Languages](https://img.shields.io/badge/fa%20%2B%20en-speech--to--text-76C900)

<img src="assets/cat-logo.png" width="140" alt="Seda cat logo"/>

<img src="assets/waveform.svg" width="80%" alt="Animated waveform"/>

</div>

## ✨ Why Seda?

Your voice never leaves your device. Seda has **no INTERNET permission** — transcription runs fully on-device with Telegram's open-source [TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) engine. No account, no cloud, no telemetry.

## 🚀 Features

- 🎙️ **Dictation keyboard (IME)** — tap or hold the mic, text lands at your cursor in any app. No accessibility needed; works in Xiaomi Second Space.
- 🫧 **Floating bubble** — draggable mic bubble over any app, with a live animated waveform pill while you speak. Adjustable size, opacity and side.
- ♿ **Smart bubble (optional accessibility)** — appears only on text fields and writes directly into the focused box.
- ⌨️ **Windows app** — hold `Ctrl+Alt+Space`, speak, release: text is typed into the active box. Floating bubble, tray, searchable history.
- 📚 **Personal dictionary** — teach it your words (`wrong=right`), applied everywhere.
- 🕘 **Local history** with search, copy & share.
- 🌗 Light / dark / system theme, vibration & sound feedback, text cleanup.
- 🇮🇷🇬🇧 Persian + English, punctuation included.

## 📱 Screenshots

<p align="center">
<img src="assets/screenshots/screenshot-1-home.png" width="19%"/>
<img src="assets/screenshots/screenshot-2-bubble.png" width="19%"/>
<img src="assets/screenshots/screenshot-3-keyboard.png" width="19%"/>
<img src="assets/screenshots/screenshot-4-settings.png" width="19%"/>
<img src="assets/screenshots/screenshot-5-welcome.png" width="19%"/>
</p>

## 📥 Install

- **Android:** get it on Myket (under review) or build from source below.
- **Windows:** portable `Seda.exe` + models folder — extract and run, no install.

## 🔨 Build

Models are large binaries and are **not** in git. See [docs/MODELS.md](docs/MODELS.md) to fetch them from the official TinyASR Hugging Face repo.

```bash
# Android (no Gradle: aapt2 + javac + d8 + NDK clang + apksigner)
cd android && ./scripts/build-apk.sh

# Windows (Rust + raw Win32, TinyASR statically linked)
cd windows && ./build-windows.sh
```

## 🔒 Privacy

- No INTERNET permission on Android; fully offline on Windows.
- Microphone is used only while you record.
- Overlay is only the floating bubble; optional accessibility only writes dictated text into the focused field.
- History and dictionary stay on your device.

## 🙏 Credits

- Speech engine: [TinyASR](https://github.com/dkaraush/tinyasr) by Telegram (GPL-3.0), models from [Hugging Face](https://huggingface.co/TelegramMessenger/TinyASR), Silero VAD.
- Made with pride by [Mani Jalali](https://github.com/mani-jalali) — open source, many apps, every style. 🐱

## 📜 License

[GPL-3.0](LICENSE) — same as TinyASR. If you distribute Seda, share your source too.
