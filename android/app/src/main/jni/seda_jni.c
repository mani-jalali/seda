/* Seda JNI bridge to TinyASR C API (API v10, GPL-3.0-or-later).
 * Declarations match upstream include/tinyasr.h; linked against libtinyasr.a. */
#include <jni.h>
#include <stdint.h>
#include <stddef.h>
#include <stdlib.h>
#include <string.h>

typedef struct tinyasr_models tinyasr_models;
typedef struct tinyasr_file tinyasr_file;
uint32_t tinyasr_version(void);
tinyasr_models *tinyasr_load_file(const char *asr_path, const char *vad_path,
                                  char *err, size_t err_len);
void tinyasr_free(tinyasr_models *m);
void tinyasr_set_threads(tinyasr_models *m, uint32_t threads);
tinyasr_file *tinyasr_file_new(const tinyasr_models *m, const char *lang,
                               uint32_t beam, char *err, size_t err_len);
void tinyasr_file_push(tinyasr_file *f, const float *pcm, size_t n);
void tinyasr_file_finish(tinyasr_file *f);
const char *tinyasr_file_next(tinyasr_file *f);
void tinyasr_file_free(tinyasr_file *f);

static char g_err[512] = "";

JNIEXPORT jint JNICALL
Java_ir_dizainui_seda_NativeBridge_version(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    return (jint)tinyasr_version();
}

JNIEXPORT jstring JNICALL
Java_ir_dizainui_seda_NativeBridge_lastError(JNIEnv *env, jclass cls) {
    (void)cls;
    return (*env)->NewStringUTF(env, g_err);
}

JNIEXPORT jlong JNICALL
Java_ir_dizainui_seda_NativeBridge_loadModel(JNIEnv *env, jclass cls,
                                             jstring asrPath, jstring vadPath) {
    (void)cls;
    const char *asr = (*env)->GetStringUTFChars(env, asrPath, NULL);
    const char *vad = (*env)->GetStringUTFChars(env, vadPath, NULL);
    g_err[0] = 0;
    tinyasr_models *m = tinyasr_load_file(asr, vad, g_err, sizeof(g_err));
    (*env)->ReleaseStringUTFChars(env, asrPath, asr);
    (*env)->ReleaseStringUTFChars(env, vadPath, vad);
    if (m) tinyasr_set_threads(m, 2);
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_ir_dizainui_seda_NativeBridge_freeModel(JNIEnv *env, jclass cls, jlong handle) {
    (void)env; (void)cls;
    tinyasr_free((tinyasr_models *)(intptr_t)handle);
}

/* --- minimal JSON "text" extraction with unescaping --- */
typedef struct { char *buf; size_t len, cap; } Str;
static void str_putc(Str *s, char c) {
    if (s->len + 2 > s->cap) {
        s->cap = s->cap ? s->cap * 2 : 1024;
        s->buf = realloc(s->buf, s->cap);
    }
    s->buf[s->len++] = c;
    s->buf[s->len] = 0;
}
static void str_put_utf8(Str *s, unsigned cp) {
    if (cp < 0x80) str_putc(s, (char)cp);
    else if (cp < 0x800) {
        str_putc(s, (char)(0xC0 | (cp >> 6)));
        str_putc(s, (char)(0x80 | (cp & 0x3F)));
    } else if (cp < 0x10000) {
        str_putc(s, (char)(0xE0 | (cp >> 12)));
        str_putc(s, (char)(0x80 | ((cp >> 6) & 0x3F)));
        str_putc(s, (char)(0x80 | (cp & 0x3F)));
    } else {
        str_putc(s, (char)(0xF0 | (cp >> 18)));
        str_putc(s, (char)(0x80 | ((cp >> 12) & 0x3F)));
        str_putc(s, (char)(0x80 | ((cp >> 6) & 0x3F)));
        str_putc(s, (char)(0x80 | (cp & 0x3F)));
    }
}
static unsigned hex4(const char *p) {
    unsigned v = 0;
    for (int i = 0; i < 4; i++) {
        char c = p[i]; v <<= 4;
        if (c >= '0' && c <= '9') v |= (unsigned)(c - '0');
        else if (c >= 'a' && c <= 'f') v |= (unsigned)(c - 'a' + 10);
        else if (c >= 'A' && c <= 'F') v |= (unsigned)(c - 'A' + 10);
    }
    return v;
}
/* Append every "text":"..." value in a JSON array to out, space-joined. */
static void extract_texts(Str *out, const char *json) {
    const char *p = json;
    while ((p = strstr(p, "\"text\"")) != NULL) {
        p += 6;
        while (*p == ' ' || *p == ':') p++;
        if (*p != '"') continue;
        p++;
        if (out->len > 0 && out->buf[out->len - 1] != ' ' &&
            out->buf[out->len - 1] != '\n') str_putc(out, ' ');
        while (*p && *p != '"') {
            if (*p == '\\' && p[1]) {
                p++;
                switch (*p) {
                    case 'n': str_putc(out, '\n'); break;
                    case 't': str_putc(out, '\t'); break;
                    case 'r': break;
                    case 'u': {
                        unsigned cp = hex4(p + 1); p += 4;
                        if (cp >= 0xD800 && cp <= 0xDBFF && p[1] == '\\' && p[2] == 'u') {
                            unsigned lo = hex4(p + 3);
                            if (lo >= 0xDC00 && lo <= 0xDFFF) {
                                cp = 0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00);
                                p += 6;
                            }
                        }
                        str_put_utf8(out, cp);
                        break;
                    }
                    default: str_putc(out, *p); break;
                }
                p++;
            } else {
                str_putc(out, *p++);
            }
        }
        if (*p == '"') p++;
    }
}

JNIEXPORT jstring JNICALL
Java_ir_dizainui_seda_NativeBridge_transcribe(JNIEnv *env, jclass cls,
                                              jlong handle, jfloatArray pcm, jstring lang) {
    (void)cls;
    tinyasr_models *m = (tinyasr_models *)(intptr_t)handle;
    if (!m) return (*env)->NewStringUTF(env, "");
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    g_err[0] = 0;
    tinyasr_file *f = tinyasr_file_new(m, l, 0, g_err, sizeof(g_err));
    (*env)->ReleaseStringUTFChars(env, lang, l);
    if (!f) return (*env)->NewStringUTF(env, "");

    jsize n = (*env)->GetArrayLength(env, pcm);
    jfloat *data = (*env)->GetFloatArrayElements(env, pcm, NULL);
    Str out = {0};
    const size_t CHUNK = 16000; /* 1 s */
    for (jsize off = 0; off < n; off += (jsize)CHUNK) {
        size_t take = (size_t)(n - off) < CHUNK ? (size_t)(n - off) : CHUNK;
        tinyasr_file_push(f, data + off, take);
        const char *seg;
        while ((seg = tinyasr_file_next(f)) != NULL) extract_texts(&out, seg);
    }
    (*env)->ReleaseFloatArrayElements(env, pcm, data, JNI_ABORT);
    tinyasr_file_finish(f);
    const char *seg;
    while ((seg = tinyasr_file_next(f)) != NULL) extract_texts(&out, seg);
    tinyasr_file_free(f);
    jstring result = (*env)->NewStringUTF(env, out.buf ? out.buf : "");
    free(out.buf);
    return result;
}
