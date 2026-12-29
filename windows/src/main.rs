#![windows_subsystem = "windows"]
// Seda (صدا) for Windows — minimal offline dictation, TinyASR fa/en.
// GoMart style: light canvas, giant faded SEDA, black pills, purple accent.
use std::collections::VecDeque;
extern crate tinyasr;
use std::ffi::{c_char, c_void, CString};
use std::io::Read;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU32, Ordering};
use std::sync::Mutex;
use windows_sys::Win32::Foundation::*;
use windows_sys::Win32::Graphics::Gdi::*;
use windows_sys::Win32::System::DataExchange::*;
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::System::Memory::*;
use windows_sys::Win32::System::Registry::*;
use windows_sys::Win32::UI::Input::KeyboardAndMouse::*;
use windows_sys::Win32::UI::Shell::*;
use windows_sys::Win32::UI::WindowsAndMessaging::*;

// ---------- tinyasr C API ----------
#[repr(C)] struct Models { _p: [u8; 0] }
#[repr(C)] struct FileRec { _p: [u8; 0] }
extern "C" {
    fn tinyasr_load_file(asr: *const c_char, vad: *const c_char, err: *mut c_char, err_len: usize) -> *mut Models;
    fn tinyasr_set_threads(m: *mut Models, n: u32);
    fn tinyasr_file_new(m: *mut Models, lang: *const c_char, beam: u32, err: *mut c_char, err_len: usize) -> *mut FileRec;
    fn tinyasr_file_push(f: *mut FileRec, pcm: *const f32, n: usize);
    fn tinyasr_file_finish(f: *mut FileRec);
    fn tinyasr_file_next(f: *mut FileRec) -> *const c_char;
    fn tinyasr_file_free(f: *mut FileRec);
}

// ---------- palette ----------
const BG: u32 = 0x00F5F7F7;       // #F7F7F5 in BGR
const INK: u32 = 0x00111111;
const MUTED: u32 = 0x008A8F8F;
const FAINT: u32 = 0x00E9EBEB;    // giant type
const CARD: u32 = 0x00FFFFFF;
const LINE: u32 = 0x00E4E6E6;
const PURPLE: u32 = 0x00FF5C7C;   // #7C5CFF in BGR
const PURPLE_SOFT: u32 = 0x00FFEBEF;

fn rgb(c: u32) -> COLORREF { c }

// ---------- settings ----------
#[derive(Clone)]
struct Settings {
    lang_en: bool,
    toggle_mode: bool,     // false = hold to talk
    auto_paste: bool,
    type_mode: bool,       // type instead of paste
    cleanup: bool,
    start_with_windows: bool,
    welcomed: bool,
    hotkey_vk: u32,        // default VK_SPACE
    hotkey_mods: u32,      // bit0 ctrl bit1 alt bit2 shift
    dictionary: String,    // lines wrong=right
}
impl Default for Settings {
    fn default() -> Self { Settings { lang_en: false, toggle_mode: false, auto_paste: true,
        type_mode: false, cleanup: true, start_with_windows: false, welcomed: false,
        hotkey_vk: 0x20, hotkey_mods: 0b011, dictionary: String::new() } }
}

fn app_dir() -> PathBuf {
    let base = std::env::var("APPDATA").unwrap_or_else(|_| ".".into());
    let d = PathBuf::from(base).join("Seda");
    let _ = std::fs::create_dir_all(&d);
    d
}
fn exe_dir() -> PathBuf {
    std::env::current_exe().ok().and_then(|p| p.parent().map(|p| p.to_path_buf())).unwrap_or_else(|| PathBuf::from("."))
}
fn load_settings() -> Settings {
    let mut s = Settings::default();
    if let Ok(t) = std::fs::read_to_string(app_dir().join("settings.ini")) {
        for line in t.lines() {
            let (k, v) = match line.split_once('=') { Some(x) => x, None => continue };
            match k.trim() {
                "lang_en" => s.lang_en = v.trim() == "1",
                "toggle" => s.toggle_mode = v.trim() == "1",
                "paste" => s.auto_paste = v.trim() == "1",
                "type" => s.type_mode = v.trim() == "1",
                "cleanup" => s.cleanup = v.trim() == "1",
                "startup" => s.start_with_windows = v.trim() == "1",
                "welcomed" => s.welcomed = v.trim() == "1",
                "vk" => s.hotkey_vk = v.trim().parse().unwrap_or(0x20),
                "mods" => s.hotkey_mods = v.trim().parse().unwrap_or(0b011),
                _ => {}
            }
        }
    }
    if let Ok(d) = std::fs::read_to_string(app_dir().join("dictionary.txt")) { s.dictionary = d; }
    s
}
fn save_settings(s: &Settings) {
    let t = format!("lang_en={}\ntoggle={}\npaste={}\ntype={}\ncleanup={}\nstartup={}\nwelcomed={}\nvk={}\nmods={}\n",
        s.lang_en as u8, s.toggle_mode as u8, s.auto_paste as u8, s.type_mode as u8,
        s.cleanup as u8, s.start_with_windows as u8, s.welcomed as u8, s.hotkey_vk, s.hotkey_mods);
    let _ = std::fs::write(app_dir().join("settings.ini"), t);
    let _ = std::fs::write(app_dir().join("dictionary.txt"), &s.dictionary);
}

// ---------- history ----------
fn load_history() -> Vec<String> {
    std::fs::read_to_string(app_dir().join("history.txt")).map(|t|
        t.lines().map(|l| l.replace("\\n", "\n").replace("\\\\", "\\")).filter(|l| !l.trim().is_empty()).collect()
    ).unwrap_or_default()
}
fn save_history(h: &[String]) {
    let t: Vec<String> = h.iter().take(200).map(|l| l.replace('\\', "\\\\").replace('\n', "\\n")).collect();
    let _ = std::fs::write(app_dir().join("history.txt"), t.join("\n"));
}

// ---------- global state ----------
#[derive(PartialEq, Clone, Copy)]
enum Phase { Idle, Recording, Transcribing }
struct App {
    settings: Settings,
    phase: Phase,
    transcript: String,
    status: String,
    history: Vec<String>,
    panel: u8,            // 0 home, 1 settings, 2 dictionary, 3 welcome
    search: String,
    scroll: i32,
    capture_hotkey: bool,
    started: std::time::Instant,
}
static APP: Mutex<Option<App>> = Mutex::new(None);
static MAIN_WND: AtomicI32 = AtomicI32::new(0);
static OVERLAY_WND: AtomicI32 = AtomicI32::new(0);
static LEVEL: AtomicU32 = AtomicU32::new(0); // 0..1000
static RECORDING: AtomicBool = AtomicBool::new(false);
static SAMPLES: Mutex<Vec<f32>> = Mutex::new(Vec::new());
static LEVELS: Mutex<VecDeque<u32>> = Mutex::new(VecDeque::new());
static MODEL_FA: Mutex<usize> = Mutex::new(0);
static MODEL_EN: Mutex<usize> = Mutex::new(0);
static HOTKEY_DOWN: AtomicBool = AtomicBool::new(false);

const WM_APP_STATE: u32 = WM_APP + 1;
const WM_TRAY: u32 = WM_APP + 2;

fn with_app<R>(f: impl FnOnce(&mut App) -> R) -> Option<R> {
    APP.lock().ok().and_then(|mut g| g.as_mut().map(f))
}
fn refresh() {
    unsafe {
        let m = MAIN_WND.load(Ordering::SeqCst) as HWND;
        if !m.is_null() { InvalidateRect(m, std::ptr::null(), 0); }
        let o = OVERLAY_WND.load(Ordering::SeqCst) as HWND;
        if !o.is_null() { InvalidateRect(o, std::ptr::null(), 0); }
    }
}
fn post_state() {
    unsafe {
        let m = MAIN_WND.load(Ordering::SeqCst) as HWND;
        if !m.is_null() { PostMessageW(m, WM_APP_STATE, 0, 0); }
    }
}
fn wide(s: &str) -> Vec<u16> { s.encode_utf16().chain([0]).collect() }

// ---------- microphone (winmm waveIn, 16kHz mono PCM16) ----------
#[repr(C)]
struct WaveFormatEx { tag: u16, channels: u16, rate: u32, avg_bytes: u32, block_align: u16, bits: u16, size: u16 }
#[repr(C)]
struct WaveHdr { data: *mut c_char, len: u32, recorded: u32, user: usize, flags: u32, loops: u32,
    next: *mut WaveHdr, reserved: usize }
extern "system" {
    fn waveInOpen(h: *mut usize, dev: u32, fmt: *const WaveFormatEx, cb: usize, inst: usize, flags: u32) -> u32;
    fn waveInPrepareHeader(h: usize, hdr: *mut WaveHdr, size: u32) -> u32;
    fn waveInAddBuffer(h: usize, hdr: *mut WaveHdr, size: u32) -> u32;
    fn waveInStart(h: usize) -> u32;
    fn waveInStop(h: usize) -> u32;
    fn waveInReset(h: usize) -> u32;
    fn waveInUnprepareHeader(h: usize, hdr: *mut WaveHdr, size: u32) -> u32;
    fn waveInClose(h: usize) -> u32;
}
const WHDR_DONE: u32 = 1;

fn record_thread() {
    unsafe {
        let fmt = WaveFormatEx { tag: 1, channels: 1, rate: 16000, avg_bytes: 32000, block_align: 2, bits: 16, size: 0 };
        let mut h: usize = 0;
        if waveInOpen(&mut h, 0xFFFFFFFF, &fmt, 0, 0, 0) != 0 {
            with_app(|a| { a.phase = Phase::Idle; a.status = "میکروفون پیدا نشد".into(); });
            RECORDING.store(false, Ordering::SeqCst); post_state(); return;
        }
        const NBUF: usize = 8; const BSZ: usize = 3200; // 100ms
        let mut bufs: Vec<Vec<i16>> = (0..NBUF).map(|_| vec![0i16; BSZ / 2]).collect();
        let mut hdrs: Vec<WaveHdr> = Vec::new();
        for b in bufs.iter_mut() {
            hdrs.push(WaveHdr { data: b.as_mut_ptr() as *mut c_char, len: BSZ as u32, recorded: 0,
                user: 0, flags: 0, loops: 0, next: std::ptr::null_mut(), reserved: 0 });
        }
        for hdr in hdrs.iter_mut() {
            waveInPrepareHeader(h, hdr, std::mem::size_of::<WaveHdr>() as u32);
            waveInAddBuffer(h, hdr, std::mem::size_of::<WaveHdr>() as u32);
        }
        waveInStart(h);
        while RECORDING.load(Ordering::SeqCst) {
            let mut any = false;
            for (i, hdr) in hdrs.iter_mut().enumerate() {
                if hdr.flags & WHDR_DONE != 0 {
                    any = true;
                    let n = (hdr.recorded as usize) / 2;
                    let slice = &bufs[i][..n.min(bufs[i].len())];
                    let mut peak = 0f32;
                    if let Ok(mut s) = SAMPLES.lock() {
                        for &v in slice { let f = v as f32 / 32768.0; peak = peak.max(f.abs()); s.push(f); }
                    }
                    LEVEL.store((peak * 1000.0) as u32, Ordering::SeqCst);
                    if let Ok(mut lv) = LEVELS.lock() {
                        lv.push_back((peak * 1000.0) as u32);
                        while lv.len() > 48 { lv.pop_front(); }
                    }
                    hdr.flags = 0; hdr.recorded = 0;
                    waveInAddBuffer(h, hdr, std::mem::size_of::<WaveHdr>() as u32);
                }
            }
            if !any { std::thread::sleep(std::time::Duration::from_millis(8)); }
        }
        waveInStop(h); waveInReset(h);
        // drain last buffers
        for (i, hdr) in hdrs.iter().enumerate() {
            if hdr.flags & WHDR_DONE != 0 && hdr.recorded > 0 {
                let n = (hdr.recorded as usize) / 2;
                if let Ok(mut s) = SAMPLES.lock() {
                    for &v in &bufs[i][..n.min(bufs[i].len())] { s.push(v as f32 / 32768.0); }
                }
            }
        }
        for hdr in hdrs.iter_mut() { waveInUnprepareHeader(h, hdr, std::mem::size_of::<WaveHdr>() as u32); }
        waveInClose(h);
    }
    LEVEL.store(0, Ordering::SeqCst);
}

fn start_recording() {
    let ok = with_app(|a| {
        if a.phase != Phase::Idle { return false; }
        a.phase = Phase::Recording; a.status = "دارم گوش می‌دم…".into();
        a.started = std::time::Instant::now(); true
    }).unwrap_or(false);
    if !ok { return; }
    if let Ok(mut s) = SAMPLES.lock() { s.clear(); }
    if let Ok(mut lv) = LEVELS.lock() { lv.clear(); }
    RECORDING.store(true, Ordering::SeqCst);
    show_overlay(true);
    std::thread::spawn(record_thread);
    post_state();
}
fn stop_recording() {
    let ok = with_app(|a| {
        if a.phase != Phase::Recording { return false; }
        a.phase = Phase::Transcribing; a.status = "دارم متن می‌کنم…".into(); true
    }).unwrap_or(false);
    if !ok { return; }
    RECORDING.store(false, Ordering::SeqCst);
    post_state();
    std::thread::spawn(|| {
        std::thread::sleep(std::time::Duration::from_millis(220)); // let waveIn drain
        let samples = SAMPLES.lock().map(|s| s.clone()).unwrap_or_default();
        let (en, cleanup, dict, paste, type_mode) = with_app(|a|
            (a.settings.lang_en, a.settings.cleanup, a.settings.dictionary.clone(),
             a.settings.auto_paste, a.settings.type_mode)).unwrap_or((false, true, String::new(), true, false));
        let text = if samples.len() < 4000 { String::new() } else { transcribe(&samples, en) };
        let text = apply_dictionary(&text, &dict);
        let text = if cleanup { cleanup_text(&text) } else { text.trim().to_string() };
        with_app(|a| {
            a.phase = Phase::Idle;
            if text.is_empty() { a.status = "چیزی نشنیدم، دوباره بگو".into(); }
            else {
                a.transcript = text.clone(); a.status = "آماده‌ست".into();
                a.history.retain(|h| h != &text); a.history.insert(0, text.clone());
                save_history(&a.history);
            }
        });
        show_overlay(false);
        post_state();
        if !text.is_empty() && paste {
            std::thread::sleep(std::time::Duration::from_millis(120));
            if type_mode { type_text(&text); } else { paste_text(&text); }
        } else if !text.is_empty() {
            set_clipboard(&text);
        }
    });
}
fn toggle_recording() {
    let phase = with_app(|a| a.phase).unwrap_or(Phase::Idle);
    match phase { Phase::Idle => start_recording(), Phase::Recording => stop_recording(), _ => {} }
}

// ---------- models ----------
fn ensure_model(en: bool) -> Option<(PathBuf, PathBuf)> {
    let dir = app_dir().join("models");
    let _ = std::fs::create_dir_all(&dir);
    let name = if en { "en-ru-uk.tzf" } else { "fa.tzf" };
    let asr = dir.join(name); let vad = dir.join("silero_vad.onnx");
    for (dst, src_name) in [(&asr, format!("{}.gz", name)), (&vad, "silero_vad.onnx.gz".to_string())] {
        if dst.exists() && std::fs::metadata(dst).map(|m| m.len() > 1000).unwrap_or(false) { continue; }
        let src = exe_dir().join("models").join(&src_name);
        let data = std::fs::read(&src).ok()?;
        let mut dec = flate2::read::GzDecoder::new(&data[..]);
        let mut out = Vec::new();
        dec.read_to_end(&mut out).ok()?;
        std::fs::write(dst, out).ok()?;
    }
    Some((asr, vad))
}
fn model_ptr(en: bool) -> usize {
    let cell = if en { &MODEL_EN } else { &MODEL_FA };
    if let Ok(g) = cell.lock() { if *g != 0 { return *g; } }
    let (asr, vad) = match ensure_model(en) { Some(x) => x, None => return 0 };
    unsafe {
        let a = CString::new(asr.to_string_lossy().as_bytes()).unwrap();
        let v = CString::new(vad.to_string_lossy().as_bytes()).unwrap();
        let mut err = [0 as c_char; 512];
        let m = tinyasr_load_file(a.as_ptr(), v.as_ptr(), err.as_mut_ptr(), err.len());
        if m.is_null() { return 0; }
        tinyasr_set_threads(m, 4);
        if let Ok(mut g) = cell.lock() { *g = m as usize; }
        m as usize
    }
}
fn extract_texts(json: &str, out: &mut String) {
    let bytes = json.as_bytes(); let mut i = 0;
    while let Some(pos) = json[i..].find("\"text\"") {
        let mut j = i + pos + 6;
        while j < bytes.len() && bytes[j] != b':' { j += 1; }
        j += 1;
        while j < bytes.len() && (bytes[j] == b' ' || bytes[j] == b'"') { if bytes[j] == b'"' { j += 1; break; } j += 1; }
        let mut s = String::new();
        while j < bytes.len() && bytes[j] != b'"' {
            if bytes[j] == b'\\' && j + 1 < bytes.len() {
                match bytes[j + 1] {
                    b'n' => { s.push('\n'); j += 2; }
                    b'u' if j + 5 < bytes.len() => {
                        let hex = &json[j + 2..j + 6];
                        if let Ok(n) = u32::from_str_radix(hex, 16) {
                            if let Some(c) = char::from_u32(n) { s.push(c); }
                        }
                        j += 6;
                    }
                    c => { s.push(c as char); j += 2; }
                }
            } else {
                let ch_len = json[j..].chars().next().map(|c| c.len_utf8()).unwrap_or(1);
                s.push_str(&json[j..j + ch_len]); j += ch_len;
            }
        }
        if !s.trim().is_empty() {
            if !out.is_empty() && !out.ends_with(' ') && !out.ends_with('\n') { out.push(' '); }
            out.push_str(s.trim());
        }
        i = j.max(i + pos + 6);
    }
}
fn transcribe(samples: &[f32], en: bool) -> String {
    let m = model_ptr(en);
    if m == 0 { return String::new(); }
    unsafe {
        let lang = CString::new(if en { "en" } else { "fa" }).unwrap();
        let mut err = [0 as c_char; 512];
        let f = tinyasr_file_new(m as *mut Models, lang.as_ptr(), 0, err.as_mut_ptr(), err.len());
        if f.is_null() { return String::new(); }
        let mut out = String::new();
        for chunk in samples.chunks(16000) {
            tinyasr_file_push(f, chunk.as_ptr(), chunk.len());
            loop {
                let seg = tinyasr_file_next(f);
                if seg.is_null() { break; }
                extract_texts(&std::ffi::CStr::from_ptr(seg).to_string_lossy(), &mut out);
            }
        }
        tinyasr_file_finish(f);
        loop {
            let seg = tinyasr_file_next(f);
            if seg.is_null() { break; }
            extract_texts(&std::ffi::CStr::from_ptr(seg).to_string_lossy(), &mut out);
        }
        tinyasr_file_free(f);
        out.trim().to_string()
    }
}

// ---------- text polish ----------
fn apply_dictionary(text: &str, dict: &str) -> String {
    let mut t = text.to_string();
    for line in dict.lines() {
        if let Some((a, b)) = line.split_once('=') {
            let (a, b) = (a.trim(), b.trim());
            if !a.is_empty() { t = t.replace(a, b); }
        }
    }
    t
}
fn cleanup_text(text: &str) -> String {
    let mut t = text.trim().to_string();
    for (a, b) in [(" ،", "،"), (" .", "."), (" ؟", "؟"), (" !", "!"), (" :", ":"),
                   ("« ", "«"), (" »", "»"), ("  ", " ")] {
        while t.contains(a) { t = t.replace(a, b); }
    }
    // fix stray standalone ی glued after ه (common fa artifact: حاشیهی -> حاشیه‌ی is kept, drop یی)
    t = t.replace("یی ", "ی ");
    t.trim().to_string()
}

// ---------- clipboard / paste / type ----------
fn get_clipboard() -> Option<String> {
    unsafe {
        if OpenClipboard(std::ptr::null_mut()) == 0 { return None; }
        let h = GetClipboardData(13u32);
        let out = if h.is_null() { None } else {
            let p = GlobalLock(h) as *const u16;
            if p.is_null() { None } else {
                let mut len = 0; while *p.add(len) != 0 { len += 1; }
                let s = String::from_utf16_lossy(std::slice::from_raw_parts(p, len));
                GlobalUnlock(h); Some(s)
            }
        };
        CloseClipboard(); out
    }
}
fn set_clipboard(text: &str) {
    unsafe {
        if OpenClipboard(std::ptr::null_mut()) == 0 { return; }
        EmptyClipboard();
        let w = wide(text);
        let h = GlobalAlloc(GMEM_MOVEABLE, w.len() * 2);
        if !h.is_null() {
            let p = GlobalLock(h) as *mut u16;
            std::ptr::copy_nonoverlapping(w.as_ptr(), p, w.len());
            GlobalUnlock(h);
            SetClipboardData(13u32, h);
        }
        CloseClipboard();
    }
}
fn send_key(vk: u16, up: bool) {
    unsafe {
        let mut inp: INPUT = std::mem::zeroed();
        inp.r#type = INPUT_KEYBOARD;
        inp.Anonymous.ki.wVk = vk;
        inp.Anonymous.ki.dwFlags = if up { KEYEVENTF_KEYUP } else { 0 };
        SendInput(1, &inp, std::mem::size_of::<INPUT>() as i32);
    }
}
fn paste_text(text: &str) {
    let prev = get_clipboard();
    set_clipboard(text);
    std::thread::sleep(std::time::Duration::from_millis(60));
    send_key(0x11, false); send_key(0x56, false); send_key(0x56, true); send_key(0x11, true);
    std::thread::spawn(move || {
        std::thread::sleep(std::time::Duration::from_millis(500));
        if let Some(p) = prev { set_clipboard(&p); }
    });
}
fn type_text(text: &str) {
    unsafe {
        for u in text.encode_utf16() {
            for up in [false, true] {
                let mut inp: INPUT = std::mem::zeroed();
                inp.r#type = INPUT_KEYBOARD;
                inp.Anonymous.ki.wScan = u;
                inp.Anonymous.ki.dwFlags = KEYEVENTF_UNICODE | if up { KEYEVENTF_KEYUP } else { 0 };
                SendInput(1, &inp, std::mem::size_of::<INPUT>() as i32);
            }
        }
    }
}

// ---------- drawing helpers ----------
fn font(size: i32, bold: bool) -> HFONT {
    unsafe {
        CreateFontW(-size, 0, 0, 0, if bold { 700 } else { 400 }, 0, 0, 0, 1, 0, 0, 5, 0,
            wide("Segoe UI").as_ptr())
    }
}
fn brush(c: u32) -> HBRUSH { unsafe { CreateSolidBrush(rgb(c)) } }
fn fill(dc: HDC, r: &RECT, c: u32) {
    unsafe { let b = brush(c); FillRect(dc, r, b); DeleteObject(b as HGDIOBJ); }
}
fn round(dc: HDC, r: &RECT, rad: i32, fill_c: u32, line_c: Option<u32>) {
    unsafe {
        let b = brush(fill_c);
        let pen = CreatePen(PS_SOLID, 1, rgb(line_c.unwrap_or(fill_c)));
        let ob = SelectObject(dc, b as HGDIOBJ);
        let op = SelectObject(dc, pen as HGDIOBJ);
        RoundRect(dc, r.left, r.top, r.right, r.bottom, rad, rad);
        SelectObject(dc, ob); SelectObject(dc, op);
        DeleteObject(b as HGDIOBJ); DeleteObject(pen as HGDIOBJ);
    }
}
fn circle(dc: HDC, cx: i32, cy: i32, rad: i32, c: u32) {
    unsafe {
        let b = brush(c); let pen = CreatePen(PS_SOLID, 1, rgb(c));
        let ob = SelectObject(dc, b as HGDIOBJ); let op = SelectObject(dc, pen as HGDIOBJ);
        Ellipse(dc, cx - rad, cy - rad, cx + rad, cy + rad);
        SelectObject(dc, ob); SelectObject(dc, op);
        DeleteObject(b as HGDIOBJ); DeleteObject(pen as HGDIOBJ);
    }
}
fn text(dc: HDC, s: &str, mut r: RECT, size: i32, bold: bool, c: u32, flags: u32) {
    unsafe {
        let f = font(size, bold);
        let of = SelectObject(dc, f as HGDIOBJ);
        SetBkMode(dc, TRANSPARENT as i32);
        SetTextColor(dc, rgb(c));
        let mut w: Vec<u16> = s.encode_utf16().collect();
        DrawTextW(dc, w.as_mut_ptr(), w.len() as i32, &mut r, flags);
        SelectObject(dc, of); DeleteObject(f as HGDIOBJ);
    }
}
fn mic_icon(dc: HDC, cx: i32, cy: i32, s: i32, body: u32, ring: u32) {
    // capsule
    round(dc, &RECT { left: cx - s / 4, top: cy - s / 2, right: cx + s / 4, bottom: cy + s / 5 }, s / 2, body, None);
    unsafe {
        let pen = CreatePen(PS_SOLID, (s / 9).max(2), rgb(ring));
        let op = SelectObject(dc, pen as HGDIOBJ);
        let nb = GetStockObject(NULL_BRUSH as i32);
        let ob = SelectObject(dc, nb);
        Arc(dc, cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2, cx + s / 2, cy, cx - s / 2, cy);
        MoveToEx(dc, cx, cy + s / 2, std::ptr::null_mut());
        LineTo(dc, cx, cy + s / 2 + s / 4);
        MoveToEx(dc, cx - s / 4, cy + s / 2 + s / 4, std::ptr::null_mut());
        LineTo(dc, cx + s / 4, cy + s / 2 + s / 4);
        SelectObject(dc, ob); SelectObject(dc, op); DeleteObject(pen as HGDIOBJ);
    }
}
fn logo(dc: HDC, cx: i32, cy: i32, rad: i32) {
    circle(dc, cx, cy, rad, INK);
    mic_icon(dc, cx, cy - rad / 8, rad, PURPLE, 0x00FFFFFF);
}

thread_local! {
    static HITS: std::cell::RefCell<Vec<(RECT, i32)>> = std::cell::RefCell::new(Vec::new());
}
fn hit(r: RECT, action: i32) { HITS.with(|h| h.borrow_mut().push((r, action))); }
const A_RECORD: i32 = 1; const A_COPY: i32 = 2; const A_LANG: i32 = 3;
const A_NAV_HOME: i32 = 10; const A_NAV_HIST: i32 = 11; const A_NAV_SET: i32 = 12; const A_NAV_DICT: i32 = 13;
const A_TOGGLE_BASE: i32 = 100; // +index
const A_HIST_BASE: i32 = 1000;
const A_WELCOME_NEXT: i32 = 50; const A_WELCOME_SKIP: i32 = 51;
const A_HOTKEY: i32 = 60; const A_DICT_SAVE: i32 = 61; const A_CLEAR_HIST: i32 = 62;

fn hotkey_label(s: &Settings) -> String {
    let mut parts = Vec::new();
    if s.hotkey_mods & 1 != 0 { parts.push("Ctrl"); }
    if s.hotkey_mods & 2 != 0 { parts.push("Alt"); }
    if s.hotkey_mods & 4 != 0 { parts.push("Shift"); }
    let key = match s.hotkey_vk {
        0x20 => "Space".to_string(),
        v @ 0x41..=0x5A => ((v as u8) as char).to_string(),
        v @ 0x70..=0x7B => format!("F{}", v - 0x6F),
        v => format!("Key {}", v),
    };
    parts.push(&key);
    parts.join(" + ")
}

fn paint_main(dc: HDC, w: i32, h: i32) {
    HITS.with(|hh| hh.borrow_mut().clear());
    fill(dc, &RECT { left: 0, top: 0, right: w, bottom: h }, BG);
    // giant faded type
    text(dc, "SEDA", RECT { left: -18, top: -52, right: w, bottom: 190 }, 205, true, FAINT, DT_LEFT | DT_SINGLELINE);
    let (panel, phase, status, transcript, lang_en, started) = with_app(|a|
        (a.panel, a.phase, a.status.clone(), a.transcript.clone(), a.settings.lang_en, a.started))
        .unwrap_or((0, Phase::Idle, String::new(), String::new(), false, std::time::Instant::now()));

    if panel == 3 { paint_welcome(dc, w, h); return; }

    // header
    logo(dc, 64, 64, 27);
    text(dc, "صدا", RECT { left: 104, top: 38, right: 300, bottom: 78 }, 34, true, INK, DT_LEFT | DT_RTLREADING);
    text(dc, "حرف بزن، متن بگیر — کامل آفلاین", RECT { left: 104, top: 76, right: 460, bottom: 104 }, 16, false, MUTED, DT_LEFT | DT_RTLREADING);
    // language pill
    let lr = RECT { left: w - 176, top: 44, right: w - 48, bottom: 86 };
    round(dc, &lr, 42, CARD, Some(LINE));
    let half = (lr.left + lr.right) / 2;
    let sel = if lang_en { RECT { left: half, ..lr } } else { RECT { right: half, ..lr } };
    round(dc, &sel, 42, INK, None);
    text(dc, "فارسی", RECT { left: lr.left, top: lr.top + 9, right: half, bottom: lr.bottom }, 17, true,
        if lang_en { MUTED } else { 0x00FFFFFF }, DT_CENTER | DT_SINGLELINE);
    text(dc, "EN", RECT { left: half, top: lr.top + 9, right: lr.right, bottom: lr.bottom }, 17, true,
        if lang_en { 0x00FFFFFF } else { MUTED }, DT_CENTER | DT_SINGLELINE);
    hit(lr, A_LANG);
    // nav
    let navs = [("خانه", A_NAV_HOME, 0u8), ("تاریخچه", A_NAV_HIST, 1), ("دیکشنری", A_NAV_DICT, 2), ("تنظیمات", A_NAV_SET, 4)];
    let mut nx = 56;
    for (label, act, p) in navs {
        let active = panel == p || (p == 4 && panel == 5);
        let r = RECT { left: nx, top: 122, right: nx + 118, bottom: 162 };
        if active { round(dc, &r, 40, PURPLE_SOFT, None); }
        text(dc, label, RECT { top: 130, ..r }, 18, active, if active { PURPLE } else { MUTED },
            DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
        hit(r, act); nx += 126;
    }

    match panel {
        1 => paint_history(dc, w, h),
        2 => paint_dictionary(dc, w, h),
        5 => paint_settings(dc, w, h),
        _ => {
            // hero
            let cx = w / 2;
            let pulse = ((started.elapsed().as_millis() % 1400) as f32) / 1400.0;
            if phase == Phase::Recording {
                let rad = 92 + (pulse * 26.0) as i32;
                circle(dc, cx, 318, rad, PURPLE_SOFT);
            }
            circle(dc, cx, 318, 86, CARD);
            // waveform / mic
            if phase == Phase::Recording {
                let levels: Vec<u32> = LEVELS.lock().map(|l| l.iter().cloned().collect()).unwrap_or_default();
                let n = 17;
                for i in 0..n {
                    let v = levels.get(levels.len().saturating_sub(n - i)).cloned().unwrap_or(60);
                    let bh = 10 + ((v as f32 / 1000.0) * 64.0) as i32;
                    let x = cx - (n as i32 * 9) / 2 + i as i32 * 9;
                    round(dc, &RECT { left: x, top: 318 - bh / 2, right: x + 5, bottom: 318 + bh / 2 }, 5,
                        if i % 4 == 0 { PURPLE } else { INK }, None);
                }
                let secs = started.elapsed().as_secs();
                text(dc, &format!("{}:{:02}", secs / 60, secs % 60),
                    RECT { left: cx - 60, top: 372, right: cx + 60, bottom: 402 }, 19, true, PURPLE, DT_CENTER | DT_SINGLELINE);
            } else if phase == Phase::Transcribing {
                let dots = ".".repeat(1 + ((started.elapsed().as_millis() / 350) % 3) as usize);
                text(dc, &format!("دارم متن می‌کنم{}", dots), RECT { left: cx - 160, top: 300, right: cx + 160, bottom: 340 },
                    21, true, INK, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
            } else {
                mic_icon(dc, cx, 312, 74, PURPLE, INK);
            }
            text(dc, &status, RECT { left: cx - 300, top: 424, right: cx + 300, bottom: 456 }, 18, false, MUTED,
                DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
            // primary black pill
            let br = RECT { left: cx - 150, top: 468, right: cx + 150, bottom: 540 };
            round(dc, &br, 72, if phase == Phase::Recording { PURPLE } else { INK }, None);
            let label = match phase { Phase::Recording => "توقف", Phase::Transcribing => "صبر کن…", _ => "شروع ضبط" };
            text(dc, label, RECT { top: 488, ..br }, 23, true, 0x00FFFFFF, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
            hit(br, A_RECORD);
            let hk = with_app(|a| hotkey_label(&a.settings)).unwrap_or_default();
            text(dc, &format!("یا هرجا هستی {} رو نگه دار", hk),
                RECT { left: cx - 320, top: 552, right: cx + 320, bottom: 582 }, 16, false, MUTED,
                DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
            // transcript card
            if !transcript.is_empty() {
                let cr = RECT { left: 120, top: 596, right: w - 120, bottom: h - 28 };
                round(dc, &cr, 36, CARD, Some(LINE));
                text(dc, &transcript, RECT { left: cr.left + 28, top: cr.top + 18, right: cr.right - 130, bottom: cr.bottom - 12 },
                    20, false, INK, DT_LEFT | DT_WORDBREAK | DT_RTLREADING);
                let cp = RECT { left: cr.right - 112, top: cr.top + 18, right: cr.right - 20, bottom: cr.top + 58 };
                round(dc, &cp, 40, INK, None);
                text(dc, "کپی", RECT { top: cp.top + 8, ..cp }, 17, true, 0x00FFFFFF, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
                hit(cp, A_COPY);
            }
        }
    }
}

fn paint_history(dc: HDC, w: i32, h: i32) {
    text(dc, "تاریخچه", RECT { left: 56, top: 186, right: 400, bottom: 228 }, 28, true, INK, DT_LEFT | DT_RTLREADING);
    let cr = RECT { left: w - 236, top: 192, right: w - 56, bottom: 232 };
    round(dc, &cr, 40, CARD, Some(LINE));
    text(dc, "پاک کردن همه", RECT { top: cr.top + 8, ..cr }, 16, false, MUTED, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
    hit(cr, A_CLEAR_HIST);
    let (history, search, scroll) = with_app(|a| (a.history.clone(), a.search.clone(), a.scroll)).unwrap_or_default();
    let items: Vec<&String> = history.iter().filter(|t| search.is_empty() || t.contains(&search)).collect();
    if items.is_empty() {
        text(dc, "هنوز چیزی نیست. یه جمله بگو تا اینجا بیاد.",
            RECT { left: 56, top: 320, right: w - 56, bottom: 360 }, 19, false, MUTED, DT_CENTER | DT_RTLREADING);
        return;
    }
    let mut y = 296 - scroll;
    for (i, t) in items.iter().enumerate() {
        if y > h - 40 { break; }
        if y + 74 > 288 {
            let r = RECT { left: 56, top: y, right: w - 56, bottom: y + 74 };
            round(dc, &r, 30, CARD, Some(LINE));
            let one: String = t.chars().take(110).collect();
            text(dc, &one, RECT { left: r.left + 26, top: r.top + 14, right: r.right - 110, bottom: r.bottom - 8 },
                19, false, INK, DT_LEFT | DT_WORDBREAK | DT_RTLREADING);
            text(dc, "کپی", RECT { left: r.right - 96, top: r.top + 24, right: r.right - 20, bottom: r.bottom },
                16, true, PURPLE, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
            hit(r, A_HIST_BASE + i as i32);
        }
        y += 86;
    }
}

fn toggle_row(dc: HDC, w: i32, y: i32, idx: i32, label: &str, desc: &str, on: bool) {
    let r = RECT { left: 56, top: y, right: w - 56, bottom: y + 78 };
    round(dc, &r, 30, CARD, Some(LINE));
    text(dc, label, RECT { left: r.left + 28, top: y + 12, right: r.right - 120, bottom: y + 42 },
        20, true, INK, DT_LEFT | DT_SINGLELINE | DT_RTLREADING);
    text(dc, desc, RECT { left: r.left + 28, top: y + 42, right: r.right - 120, bottom: y + 70 },
        15, false, MUTED, DT_LEFT | DT_SINGLELINE | DT_RTLREADING);
    let tr = RECT { left: r.right - 96, top: y + 20, right: r.right - 28, bottom: y + 58 };
    round(dc, &tr, 38, if on { PURPLE } else { LINE }, None);
    circle(dc, if on { tr.right - 19 } else { tr.left + 19 }, y + 39, 15, 0x00FFFFFF);
    hit(r, A_TOGGLE_BASE + idx);
}
fn paint_settings(dc: HDC, w: i32, _h: i32) {
    text(dc, "تنظیمات", RECT { left: 56, top: 186, right: 400, bottom: 228 }, 28, true, INK, DT_LEFT | DT_RTLREADING);
    let s = with_app(|a| a.settings.clone()).unwrap_or_default();
    let capture = with_app(|a| a.capture_hotkey).unwrap_or(false);
    // hotkey row
    let r = RECT { left: 56, top: 244, right: w - 56, bottom: 322 };
    round(dc, &r, 30, CARD, Some(LINE));
    text(dc, "کلید میانبر", RECT { left: r.left + 28, top: 256, right: r.right - 260, bottom: 286 },
        20, true, INK, DT_LEFT | DT_SINGLELINE | DT_RTLREADING);
    text(dc, "هرجا هستی باهاش ضبط کن", RECT { left: r.left + 28, top: 286, right: r.right - 260, bottom: 312 },
        15, false, MUTED, DT_LEFT | DT_SINGLELINE | DT_RTLREADING);
    let kb = RECT { left: r.right - 248, top: 262, right: r.right - 28, bottom: 306 };
    round(dc, &kb, 44, if capture { PURPLE } else { INK }, None);
    let hk_label = hotkey_label(&s);
    text(dc, if capture { "یه کلید بزن…" } else { &hk_label },
        RECT { top: kb.top + 9, ..kb }, 18, true, 0x00FFFFFF, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
    hit(r, A_HOTKEY);
    toggle_row(dc, w, 338, 0, "حالت کلید", "خاموش: نگه دار و حرف بزن — روشن: یه بار بزن شروع، یه بار توقف", s.toggle_mode);
    toggle_row(dc, w, 428, 1, "نوشتن خودکار", "متن آماده شد خودش توی باکس فعال نوشته بشه", s.auto_paste);
    toggle_row(dc, w, 518, 2, "تایپ به جای پیست", "برای برنامه‌هایی که پیست رو قبول نمی‌کنن", s.type_mode);
    toggle_row(dc, w, 608, 3, "تمیزکاری متن", "فاصله و نشانه‌گذاری رو مرتب کن", s.cleanup);
    // startup is 5th, may overflow small windows: place compact
    toggle_row(dc, w, 698, 4, "شروع با ویندوز", "صدا همیشه آماده باشه", s.start_with_windows);
}
fn paint_dictionary(dc: HDC, w: i32, h: i32) {
    text(dc, "دیکشنری شخصی", RECT { left: 56, top: 186, right: 500, bottom: 228 }, 28, true, INK, DT_LEFT | DT_RTLREADING);
    text(dc, "هر خط یه اصلاح: غلط=درست — مثلاً دیزاین یو آی=DizainUI",
        RECT { left: 56, top: 228, right: w - 56, bottom: 258 }, 16, false, MUTED, DT_LEFT | DT_RTLREADING);
    let br = RECT { left: w / 2 - 110, top: h - 92, right: w / 2 + 110, bottom: h - 32 };
    round(dc, &br, 60, INK, None);
    text(dc, "ذخیره", RECT { top: br.top + 15, ..br }, 20, true, 0x00FFFFFF, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
    hit(br, A_DICT_SAVE);
}
fn paint_welcome(dc: HDC, w: i32, h: i32) {
    let cx = w / 2;
    logo(dc, cx, 220, 54);
    text(dc, "به صدا خوش اومدی", RECT { left: cx - 320, top: 306, right: cx + 320, bottom: 362 },
        42, true, INK, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
    text(dc, "حرف بزن، متن بگیر. کامل روی همین کامپیوتر، بدون اینترنت.",
        RECT { left: cx - 380, top: 372, right: cx + 380, bottom: 408 }, 20, false, MUTED,
        DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
    let hk = with_app(|a| hotkey_label(&a.settings)).unwrap_or_default();
    let card1 = format!("هرجا هستی {} رو نگه دار", hk);
    let cards: [(&str, &str); 3] = [
        ("۱", &card1),
        ("۲", "حرف بزن و ولش کن"),
        ("۳", "متن خودش توی همون باکس نوشته می‌شه"),
    ];
    let mut y = 448;
    for (n, t) in cards {
        let r = RECT { left: cx - 300, top: y, right: cx + 300, bottom: y + 64 };
        round(dc, &r, 32, CARD, Some(LINE));
        circle(dc, r.left + 38, y + 32, 19, PURPLE);
        text(dc, n, RECT { left: r.left + 19, top: y + 19, right: r.left + 57, bottom: y + 45 },
            19, true, 0x00FFFFFF, DT_CENTER | DT_SINGLELINE);
        text(dc, t, RECT { left: r.left + 72, top: y + 17, right: r.right - 24, bottom: y + 48 },
            19, false, INK, DT_LEFT | DT_SINGLELINE | DT_RTLREADING);
        y += 78;
    }
    let br = RECT { left: cx - 150, top: h - 118, right: cx + 150, bottom: h - 46 };
    round(dc, &br, 72, INK, None);
    text(dc, "شروع کنیم", RECT { top: br.top + 20, ..br }, 23, true, 0x00FFFFFF, DT_CENTER | DT_SINGLELINE | DT_RTLREADING);
    hit(br, A_WELCOME_NEXT);
}

// ---------- overlay pill ----------
fn show_overlay(show: bool) {
    unsafe {
        let o = OVERLAY_WND.load(Ordering::SeqCst) as HWND;
        if o.is_null() { return; }
        if show {
            let mut wa: RECT = std::mem::zeroed();
            SystemParametersInfoW(SPI_GETWORKAREA, 0, &mut wa as *mut _ as *mut c_void, 0);
            let (ow, oh) = (340, 68);
            SetWindowPos(o, HWND_TOPMOST, (wa.left + wa.right - ow) / 2, wa.bottom - oh - 28, ow, oh,
                SWP_SHOWWINDOW | SWP_NOACTIVATE);
            let rgn = CreateRoundRectRgn(0, 0, ow + 1, oh + 1, oh, oh);
            SetWindowRgn(o, rgn, 1);
        } else {
            ShowWindow(o, SW_HIDE);
        }
        InvalidateRect(o, std::ptr::null(), 0);
    }
}
fn paint_overlay(dc: HDC, w: i32, h: i32) {
    fill(dc, &RECT { left: 0, top: 0, right: w, bottom: h }, INK);
    let (phase, started) = with_app(|a| (a.phase, a.started))
        .unwrap_or((Phase::Idle, std::time::Instant::now()));
    mic_icon(dc, 38, h / 2 - 4, 34, PURPLE, 0x00FFFFFF);
    if phase == Phase::Recording {
        let levels: Vec<u32> = LEVELS.lock().map(|l| l.iter().cloned().collect()).unwrap_or_default();
        let n = 24;
        for i in 0..n {
            let v = levels.get(levels.len().saturating_sub(n - i)).cloned().unwrap_or(50);
            let bh = 6 + ((v as f32 / 1000.0) * 36.0) as i32;
            let x = 72 + i as i32 * 8;
            round(dc, &RECT { left: x, top: h / 2 - bh / 2, right: x + 4, bottom: h / 2 + bh / 2 }, 4,
                if i % 5 == 0 { PURPLE } else { 0x00FFFFFF }, None);
        }
        let secs = started.elapsed().as_secs();
        text(dc, &format!("{}:{:02}", secs / 60, secs % 60),
            RECT { left: w - 72, top: h / 2 - 14, right: w - 18, bottom: h / 2 + 16 },
            20, true, 0x00FFFFFF, DT_CENTER | DT_SINGLELINE);
    } else {
        let dots = ".".repeat(1 + ((started.elapsed().as_millis() / 350) % 3) as usize);
        text(dc, &format!("دارم متن می‌کنم{}", dots),
            RECT { left: 72, top: h / 2 - 15, right: w - 20, bottom: h / 2 + 17 },
            19, true, 0x00FFFFFF, DT_LEFT | DT_SINGLELINE | DT_RTLREADING);
    }
}

// ---------- actions ----------
static SEARCH_EDIT: AtomicI32 = AtomicI32::new(0);
static DICT_EDIT: AtomicI32 = AtomicI32::new(0);
fn sync_children(hwnd: HWND) {
    unsafe {
        let mut rc: RECT = std::mem::zeroed();
        GetClientRect(hwnd, &mut rc);
        let panel = with_app(|a| a.panel).unwrap_or(0);
        let se = SEARCH_EDIT.load(Ordering::SeqCst) as HWND;
        let de = DICT_EDIT.load(Ordering::SeqCst) as HWND;
        if !se.is_null() {
            ShowWindow(se, if panel == 1 { SW_SHOW } else { SW_HIDE });
            if panel == 1 { SetWindowPos(se, std::ptr::null_mut(), 56, 238, rc.right - 112, 42, SWP_NOZORDER); }
        }
        if !de.is_null() {
            ShowWindow(de, if panel == 2 { SW_SHOW } else { SW_HIDE });
            if panel == 2 { SetWindowPos(de, std::ptr::null_mut(), 56, 268, rc.right - 112, rc.bottom - 380, SWP_NOZORDER); }
        }
    }
}
fn edit_text(h: HWND) -> String {
    unsafe {
        let len = GetWindowTextLengthW(h);
        if len <= 0 { return String::new(); }
        let mut buf = vec![0u16; len as usize + 1];
        GetWindowTextW(h, buf.as_mut_ptr(), len + 1);
        String::from_utf16_lossy(&buf[..len as usize])
    }
}
fn set_startup(on: bool) {
    unsafe {
        let mut key: HKEY = std::ptr::null_mut();
        let sub = wide("Software\\Microsoft\\Windows\\CurrentVersion\\Run");
        if RegOpenKeyExW(HKEY_CURRENT_USER, sub.as_ptr(), 0, KEY_SET_VALUE, &mut key) == 0 {
            let name = wide("Seda");
            if on {
                let exe = std::env::current_exe().map(|p| format!("\"{}\"", p.display())).unwrap_or_default();
                let v = wide(&exe);
                RegSetValueExW(key, name.as_ptr(), 0, REG_SZ, v.as_ptr() as *const u8, (v.len() * 2) as u32);
            } else {
                RegDeleteValueW(key, name.as_ptr());
            }
            RegCloseKey(key);
        }
    }
}
fn do_action(hwnd: HWND, action: i32) {
    match action {
        A_RECORD => toggle_recording(),
        A_COPY => { if let Some(t) = with_app(|a| a.transcript.clone()) { set_clipboard(&t);
            with_app(|a| a.status = "کپی شد".into()); } }
        A_LANG => { with_app(|a| { a.settings.lang_en = !a.settings.lang_en; save_settings(&a.settings);
            a.status = if a.settings.lang_en { "English".into() } else { "فارسی".into() }; }); }
        A_NAV_HOME => { with_app(|a| a.panel = 0); }
        A_NAV_HIST => { with_app(|a| { a.panel = 1; a.scroll = 0; }); }
        A_NAV_DICT => {
            let d = with_app(|a| { a.panel = 2; a.settings.dictionary.clone() }).unwrap_or_default();
            unsafe { SetWindowTextW(DICT_EDIT.load(Ordering::SeqCst) as HWND, wide(&d).as_ptr()); }
        }
        A_NAV_SET => { with_app(|a| a.panel = 5); }
        A_WELCOME_NEXT | A_WELCOME_SKIP => { with_app(|a| { a.panel = 0; a.settings.welcomed = true; save_settings(&a.settings); }); }
        A_HOTKEY => { with_app(|a| a.capture_hotkey = true); }
        A_DICT_SAVE => {
            let d = edit_text(DICT_EDIT.load(Ordering::SeqCst) as HWND);
            with_app(|a| { a.settings.dictionary = d; save_settings(&a.settings); a.panel = 0; a.status = "دیکشنری ذخیره شد".into(); });
        }
        A_CLEAR_HIST => { with_app(|a| { a.history.clear(); save_history(&a.history); }); }
        a if a >= A_HIST_BASE => {
            let idx = (a - A_HIST_BASE) as usize;
            let t = with_app(|app| {
                let items: Vec<&String> = app.history.iter()
                    .filter(|t| app.search.is_empty() || t.contains(&app.search)).collect();
                items.get(idx).map(|s| (*s).clone())
            }).flatten();
            if let Some(t) = t { set_clipboard(&t); with_app(|app| app.status = "کپی شد".into()); }
        }
        a if a >= A_TOGGLE_BASE => {
            let idx = a - A_TOGGLE_BASE;
            with_app(|app| {
                match idx {
                    0 => app.settings.toggle_mode = !app.settings.toggle_mode,
                    1 => app.settings.auto_paste = !app.settings.auto_paste,
                    2 => app.settings.type_mode = !app.settings.type_mode,
                    3 => app.settings.cleanup = !app.settings.cleanup,
                    4 => { app.settings.start_with_windows = !app.settings.start_with_windows;
                           set_startup(app.settings.start_with_windows); }
                    _ => {}
                }
                save_settings(&app.settings);
            });
        }
        _ => {}
    }
    sync_children(hwnd);
    refresh();
}

// ---------- tray ----------
fn tray(hwnd: HWND, add: bool) {
    unsafe {
        let mut nid: NOTIFYICONDATAW = std::mem::zeroed();
        nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
        nid.hWnd = hwnd; nid.uID = 1;
        nid.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
        nid.uCallbackMessage = WM_TRAY;
        nid.hIcon = LoadIconW(std::ptr::null_mut(), IDI_APPLICATION);
        let tip = wide("صدا — حرف بزن، متن بگیر");
        nid.szTip[..tip.len().min(127)].copy_from_slice(&tip[..tip.len().min(127)]);
        Shell_NotifyIconW(if add { NIM_ADD } else { NIM_DELETE }, &nid);
    }
}

// ---------- global hotkey hook ----------
unsafe extern "system" fn hook_proc(code: i32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
    if code >= 0 {
        let kb = &*(lparam as *const KBDLLHOOKSTRUCT);
        let down = wparam as u32 == WM_KEYDOWN || wparam as u32 == WM_SYSKEYDOWN;
        let up = wparam as u32 == WM_KEYUP || wparam as u32 == WM_SYSKEYUP;
        let capture = with_app(|a| a.capture_hotkey).unwrap_or(false);
        if capture && down && !matches!(kb.vkCode, 0x10 | 0x11 | 0x12 | 0xA0..=0xA5) {
            let mods = (if GetAsyncKeyState(0x11) < 0 { 1 } else { 0 })
                | (if GetAsyncKeyState(0x12) < 0 { 2 } else { 0 })
                | (if GetAsyncKeyState(0x10) < 0 { 4 } else { 0 });
            with_app(|a| { a.settings.hotkey_vk = kb.vkCode; a.settings.hotkey_mods = mods;
                a.capture_hotkey = false; save_settings(&a.settings); });
            post_state();
            return 1;
        }
        let (vk, mods, toggle) = with_app(|a| (a.settings.hotkey_vk, a.settings.hotkey_mods, a.settings.toggle_mode))
            .unwrap_or((0x20, 0b011, false));
        if kb.vkCode == vk {
            let mods_ok = (mods & 1 == 0 || GetAsyncKeyState(0x11) < 0)
                && (mods & 2 == 0 || GetAsyncKeyState(0x12) < 0)
                && (mods & 4 == 0 || GetAsyncKeyState(0x10) < 0);
            if down && mods_ok && !HOTKEY_DOWN.swap(true, Ordering::SeqCst) {
                if toggle { toggle_recording(); } else { start_recording(); }
                return 1;
            }
            if up && HOTKEY_DOWN.swap(false, Ordering::SeqCst) {
                if !toggle { stop_recording(); }
                return 1;
            }
            if down && HOTKEY_DOWN.load(Ordering::SeqCst) { return 1; } // swallow repeats
        }
    }
    CallNextHookEx(std::ptr::null_mut(), code, wparam, lparam)
}

// ---------- window procs ----------
unsafe extern "system" fn main_proc(hwnd: HWND, msg: u32, wp: WPARAM, lp: LPARAM) -> LRESULT {
    match msg {
        WM_PAINT => {
            let mut ps: PAINTSTRUCT = std::mem::zeroed();
            let dc = BeginPaint(hwnd, &mut ps);
            let mut rc: RECT = std::mem::zeroed();
            GetClientRect(hwnd, &mut rc);
            // double buffer
            let mem = CreateCompatibleDC(dc);
            let bmp = CreateCompatibleBitmap(dc, rc.right, rc.bottom);
            let ob = SelectObject(mem, bmp as HGDIOBJ);
            paint_main(mem, rc.right, rc.bottom);
            BitBlt(dc, 0, 0, rc.right, rc.bottom, mem, 0, 0, SRCCOPY);
            SelectObject(mem, ob);
            DeleteObject(bmp as HGDIOBJ); DeleteDC(mem);
            EndPaint(hwnd, &ps);
            0
        }
        WM_LBUTTONDOWN => {
            let (x, y) = ((lp & 0xFFFF) as i16 as i32, ((lp >> 16) & 0xFFFF) as i16 as i32);
            let act = HITS.with(|h| h.borrow().iter().rev()
                .find(|(r, _)| x >= r.left && x < r.right && y >= r.top && y < r.bottom)
                .map(|(_, a)| *a));
            if let Some(a) = act { do_action(hwnd, a); }
            0
        }
        WM_MOUSEWHEEL => {
            let delta = ((wp >> 16) & 0xFFFF) as i16 as i32;
            with_app(|a| { if a.panel == 1 { a.scroll = (a.scroll - delta / 2).max(0); } });
            refresh(); 0
        }
        WM_COMMAND => {
            // search edit changed
            if (wp >> 16) as u32 == EN_CHANGE {
                let t = edit_text(SEARCH_EDIT.load(Ordering::SeqCst) as HWND);
                with_app(|a| { a.search = t; a.scroll = 0; });
                refresh();
            }
            0
        }
        WM_TIMER => { refresh(); 0 }
        WM_APP_STATE => { sync_children(hwnd); refresh(); 0 }
        WM_SIZE => { sync_children(hwnd); refresh(); 0 }
        WM_TRAY => {
            if lp as u32 == WM_LBUTTONDBLCLK || lp as u32 == WM_LBUTTONUP {
                ShowWindow(hwnd, SW_SHOW); SetForegroundWindow(hwnd);
            } else if lp as u32 == WM_RBUTTONUP {
                let menu = CreatePopupMenu();
                AppendMenuW(menu, MF_STRING, 1, wide("ضبط / توقف").as_ptr());
                AppendMenuW(menu, MF_STRING, 2, wide("باز کردن صدا").as_ptr());
                AppendMenuW(menu, MF_SEPARATOR, 0, std::ptr::null());
                AppendMenuW(menu, MF_STRING, 3, wide("خروج").as_ptr());
                let mut pt: POINT = std::mem::zeroed();
                GetCursorPos(&mut pt);
                SetForegroundWindow(hwnd);
                let cmd = TrackPopupMenu(menu, TPM_RETURNCMD | TPM_NONOTIFY, pt.x, pt.y, 0, hwnd, std::ptr::null());
                DestroyMenu(menu);
                match cmd { 1 => toggle_recording(),
                    2 => { ShowWindow(hwnd, SW_SHOW); SetForegroundWindow(hwnd); }
                    3 => { tray(hwnd, false); PostQuitMessage(0); } _ => {} }
            }
            0
        }
        WM_CLOSE => { ShowWindow(hwnd, SW_HIDE); 0 } // keep living in tray
        WM_DESTROY => { tray(hwnd, false); PostQuitMessage(0); 0 }
        _ => DefWindowProcW(hwnd, msg, wp, lp),
    }
}
unsafe extern "system" fn overlay_proc(hwnd: HWND, msg: u32, wp: WPARAM, lp: LPARAM) -> LRESULT {
    match msg {
        WM_PAINT => {
            let mut ps: PAINTSTRUCT = std::mem::zeroed();
            let dc = BeginPaint(hwnd, &mut ps);
            let mut rc: RECT = std::mem::zeroed();
            GetClientRect(hwnd, &mut rc);
            let mem = CreateCompatibleDC(dc);
            let bmp = CreateCompatibleBitmap(dc, rc.right, rc.bottom);
            let ob = SelectObject(mem, bmp as HGDIOBJ);
            paint_overlay(mem, rc.right, rc.bottom);
            BitBlt(dc, 0, 0, rc.right, rc.bottom, mem, 0, 0, SRCCOPY);
            SelectObject(mem, ob);
            DeleteObject(bmp as HGDIOBJ); DeleteDC(mem);
            EndPaint(hwnd, &ps);
            0
        }
        WM_LBUTTONDOWN => { toggle_recording(); 0 }
        _ => DefWindowProcW(hwnd, msg, wp, lp),
    }
}

fn main() {
    unsafe {
        // single instance
        extern "system" { fn CreateMutexW(a: *const c_void, o: i32, n: *const u16) -> HWND; }
        let mutex = CreateMutexW(std::ptr::null(), 0, wide("SedaSingleInstance").as_ptr());
        if GetLastError() == ERROR_ALREADY_EXISTS { return; }
        let _ = mutex;
        let settings = load_settings();
        let panel = if settings.welcomed { 0 } else { 3 };
        *APP.lock().unwrap() = Some(App {
            settings, phase: Phase::Idle, transcript: String::new(),
            status: "آماده‌ام، حرف بزن".into(), history: load_history(),
            panel, search: String::new(), scroll: 0, capture_hotkey: false,
            started: std::time::Instant::now(),
        });
        let hinst = GetModuleHandleW(std::ptr::null());
        let cls = wide("SedaMain");
        let mut wc: WNDCLASSW = std::mem::zeroed();
        wc.lpfnWndProc = Some(main_proc);
        wc.hInstance = hinst;
        wc.lpszClassName = cls.as_ptr();
        wc.hCursor = LoadCursorW(std::ptr::null_mut(), IDC_ARROW);
        wc.hIcon = LoadIconW(std::ptr::null_mut(), IDI_APPLICATION);
        RegisterClassW(&wc);
        let ocls = wide("SedaOverlay");
        let mut owc: WNDCLASSW = std::mem::zeroed();
        owc.lpfnWndProc = Some(overlay_proc);
        owc.hInstance = hinst;
        owc.lpszClassName = ocls.as_ptr();
        owc.hCursor = LoadCursorW(std::ptr::null_mut(), IDC_ARROW);
        RegisterClassW(&owc);

        let hwnd = CreateWindowExW(0, cls.as_ptr(), wide("صدا").as_ptr(),
            WS_OVERLAPPEDWINDOW, CW_USEDEFAULT, CW_USEDEFAULT, 1020, 860,
            std::ptr::null_mut(), std::ptr::null_mut(), hinst, std::ptr::null());
        MAIN_WND.store(hwnd as i32, Ordering::SeqCst);
        // child edits
        let edit_cls = wide("EDIT");
        let se = CreateWindowExW(WS_EX_CLIENTEDGE, edit_cls.as_ptr(), wide("").as_ptr(),
            WS_CHILD | ES_AUTOHSCROLL as u32, 56, 238, 800, 40, hwnd,
            std::ptr::null_mut(), hinst, std::ptr::null());
        SEARCH_EDIT.store(se as i32, Ordering::SeqCst);
        let de = CreateWindowExW(WS_EX_CLIENTEDGE, edit_cls.as_ptr(), wide("").as_ptr(),
            WS_CHILD | ES_MULTILINE as u32 | ES_AUTOVSCROLL as u32 | WS_VSCROLL, 56, 268, 800, 400, hwnd,
            std::ptr::null_mut(), hinst, std::ptr::null());
        DICT_EDIT.store(de as i32, Ordering::SeqCst);
        let f = font(19, false);
        SendMessageW(se, WM_SETFONT, f as WPARAM, 1);
        SendMessageW(de, WM_SETFONT, f as WPARAM, 1);

        let overlay = CreateWindowExW(WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE,
            ocls.as_ptr(), wide("").as_ptr(), WS_POPUP, 0, 0, 340, 68,
            std::ptr::null_mut(), std::ptr::null_mut(), hinst, std::ptr::null());
        OVERLAY_WND.store(overlay as i32, Ordering::SeqCst);

        SetWindowsHookExW(WH_KEYBOARD_LL, Some(hook_proc), hinst, 0);
        SetTimer(hwnd, 1, 60, None);
        tray(hwnd, true);
        ShowWindow(hwnd, SW_SHOW);
        UpdateWindow(hwnd);
        sync_children(hwnd);
        // preload Persian model in background so first dictation is instant
        std::thread::spawn(|| { model_ptr(false); });
        let mut msg: MSG = std::mem::zeroed();
        while GetMessageW(&mut msg, std::ptr::null_mut(), 0, 0) > 0 {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
    }
}
