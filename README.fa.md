<div align="center" dir="rtl">

<img src="assets/banner.svg" alt="بنر صدا" width="100%"/>

# صدا · Seda

**حرف بزن، خودش می‌نویسه.** تبدیل گفتار به متن فارسی و انگلیسی، کاملاً آفلاین، برای اندروید و ویندوز.

[English](README.md) · [فارسی](README.fa.md) · [العربية](README.ar.md)

![مجوز](https://img.shields.io/badge/license-GPL--3.0-76C900)
![پلتفرم](https://img.shields.io/badge/platform-Android%20%7C%20Windows-111111)
![آفلاین](https://img.shields.io/badge/100%25-offline-76C900)

<img src="assets/cat-logo.png" width="140" alt="لوگوی گربه صدا"/>

<img src="assets/waveform.svg" width="80%" alt="موج صدای متحرک"/>

</div>

<div dir="rtl">

## ✨ چرا صدا؟

صدای تو هیچ‌وقت از گوشی‌ات بیرون نمی‌رود. «صدا» اصلاً **اجازه‌ی اینترنت ندارد** و تبدیل گفتار با موتور متن‌باز [TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) تلگرام روی خود دستگاه انجام می‌شود. بدون حساب کاربری، بدون ابر، بدون ردیابی.

## 🚀 امکانات

- 🎙️ **کیبورد دیکته** — میکروفون را بزن یا نگه دار و حرف بزن؛ متن در محل کرسر نوشته می‌شود. بدون دسترس‌پذیری، حتی در Second Space شیائومی.
- 🫧 **حباب شناور** — حباب میکروفون روی همه‌ی برنامه‌ها با انیمیشن موج صدای زنده؛ اندازه، شفافیت و سمتش قابل تنظیم است.
- ♿ **حباب هوشمند (دسترس‌پذیری اختیاری)** — فقط روی باکس‌های متن می‌آید و مستقیم در همان باکس می‌نویسد.
- ⌨️ **نسخه‌ی ویندوز** — `Ctrl+Alt+Space` را نگه دار، حرف بزن، ول کن؛ متن در باکس فعال نوشته می‌شود.
- 📚 **دیکشنری شخصی**، 🕘 **تاریخچه‌ی محلی با جستجو**، 🌗 تم روشن/تیره، تمیزکاری متن و نشانه‌گذاری فارسی و انگلیسی.

## 📱 اسکرین‌شات‌ها

</div>

<p align="center">
<img src="assets/screenshots/screenshot-1-home.png" width="19%"/>
<img src="assets/screenshots/screenshot-2-bubble.png" width="19%"/>
<img src="assets/screenshots/screenshot-3-keyboard.png" width="19%"/>
<img src="assets/screenshots/screenshot-4-settings.png" width="19%"/>
<img src="assets/screenshots/screenshot-5-welcome.png" width="19%"/>
</p>

<div dir="rtl">

## 📥 نصب

- **اندروید:** از مایکت (در حال بررسی) یا ساخت از سورس.
- **ویندوز:** فایل قابل‌حمل `Seda.exe` کنار پوشه‌ی مدل‌ها؛ بدون نصب.

## 🔨 ساخت

مدل‌ها فایل‌های بزرگ‌اند و در گیت نیستند؛ از [docs/MODELS.md](docs/MODELS.md) ببین چطور از منبع رسمی TinyASR بگیری‌شان.

```bash
cd android && ./scripts/build-apk.sh
cd windows && ./build-windows.sh
```

## 🔒 حریم خصوصی

بدون اجازه‌ی اینترنت، میکروفون فقط هنگام ضبط، تاریخچه و دیکشنری فقط روی دستگاه خودت.

## 🙏 اعتبار

موتور گفتار: [TinyASR](https://github.com/dkaraush/tinyasr) تلگرام (GPL-3.0) و Silero VAD.
ساخته‌شده با افتخار توسط [مانی جلالی](https://github.com/mani-jalali) — اپن‌سورس، کلی برنامه، همه‌ی سبک‌ها 🐱

## 📜 مجوز

[GPL-3.0](LICENSE)

</div>
