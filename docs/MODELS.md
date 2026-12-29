# Models / مدل‌ها

Speech models are large binaries (~35 MB each) and are **not** stored in this git repo.

Download them from the official TinyASR Hugging Face repo:
https://huggingface.co/TelegramMessenger/TinyASR

Needed files:

| File | Place at |
|---|---|
| `fa.tzf.gz` (Persian) | `android/app/src/main/assets/models/` |
| `en-ru-uk.tzf.gz` (English) | `android/app/src/main/assets/models/` |
| `silero_vad.onnx.gz` | `android/app/src/main/assets/models/` |

For Windows, put the same models in a `models/` folder next to `Seda.exe`,
and build the TinyASR static library into `windows/lib/` (see `windows/build-windows.sh`).
TinyASR source: https://github.com/dkaraush/tinyasr (GPL-3.0).

Alternative: use Git LFS if you fork and want models in-repo.
