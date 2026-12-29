<div align="center" dir="rtl">

<img src="assets/banner.svg" alt="Seda" width="100%"/>

# صدا · Seda

**تكلّم، وهو يكتب.** تحويل الكلام إلى نص بالفارسية والإنجليزية، دون اتصال بالإنترنت، لأندرويد وويندوز.

[English](README.md) · [فارسی](README.fa.md) · [العربية](README.ar.md)

![License](https://img.shields.io/badge/license-GPL--3.0-76C900)
![Offline](https://img.shields.io/badge/100%25-offline-76C900)

<img src="assets/cat-logo.png" width="140" alt="Seda cat"/>
<img src="assets/waveform.svg" width="80%" alt="waveform"/>

</div>

<div dir="rtl">

## ✨ لماذا صدا؟

صوتك لا يغادر جهازك أبداً. لا يملك التطبيق **إذن الإنترنت** أصلاً، ويعمل بمحرك [TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) المفتوح المصدر من تيليغرام على الجهاز نفسه. بلا حساب، بلا سحابة، بلا تتبّع.

## 🚀 الميزات

- 🎙️ **لوحة مفاتيح الإملاء** — اضغط أو اضغط مطوّلاً وتكلّم، فيُكتب النص عند المؤشر.
- 🫧 **فقاعة عائمة** فوق كل التطبيقات مع موجة صوت متحركة حية.
- ⌨️ **نسخة ويندوز** — اضغط مطوّلاً `Ctrl+Alt+Space` وتكلّم ثم اتركه.
- 📚 قاموس شخصي، 🕘 سجل محلي مع بحث، 🌗 مظهر فاتح/داكن.

## 🔨 البناء

النماذج كبيرة وليست في git؛ راجع [docs/MODELS.md](docs/MODELS.md).

```bash
cd android && ./scripts/build-apk.sh
cd windows && ./build-windows.sh
```

## 🙏 الشكر

محرك الكلام [TinyASR](https://github.com/dkaraush/tinyasr) من تيليغرام (GPL-3.0).
صنعه بفخر [Mani Jalali](https://github.com/mani-jalali) — مفتوح المصدر 🐱

## 📜 الترخيص

[GPL-3.0](LICENSE)

</div>
