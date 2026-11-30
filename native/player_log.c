/* LibVLC's public 3.x logging ABI. No private JNI structures are accessed. */
#include <jni.h>
#include <android/log.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <strings.h>
#include <pthread.h>

typedef struct libvlc_instance_t libvlc_instance_t;
typedef struct vlc_log_t libvlc_log_t;
typedef void (*libvlc_log_cb)(void *, int, const libvlc_log_t *, const char *, va_list);
extern void libvlc_log_set(libvlc_instance_t *, libvlc_log_cb, void *);
extern void libvlc_log_unset(libvlc_instance_t *);
extern void libvlc_log_get_context(const libvlc_log_t *, const char **, const char **, unsigned *);

static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
static char last_error[768];
static char recent_log[4096];

static int starts_url(const char *text) {
    const char *p = text;
    while ((*p >= 'a' && *p <= 'z') || (*p >= 'A' && *p <= 'Z') || (*p >= '0' && *p <= '9') || *p == '+' || *p == '-' || *p == '.') {
        if (p - text >= 24) return 0;
        p++;
    }
    return p > text && p[0] == ':' && p[1] == '/' && p[2] == '/';
}
/* Logs must not disclose signed playlist URLs, credentials or HTTP cookies. */
static void sanitize(const char *in, char *out, size_t size) {
    size_t used = 0;
    while (*in && used + 1 < size) {
        if (starts_url(in)) {
            const char *replacement = "[stream URL]";
            while (*replacement && used + 1 < size) out[used++] = *replacement++;
            while (*in && *in != ' ' && *in != '\n' && *in != '\r' && *in != '\t') in++;
        } else if (!strncasecmp(in, "authorization:", 14) || !strncasecmp(in, "cookie:", 7)) {
            const char *replacement = "[private HTTP header]";
            while (*replacement && used + 1 < size) out[used++] = *replacement++;
            while (*in && *in != '\n' && *in != '\r') in++;
        } else {
            unsigned char c = (unsigned char) *in++;
            out[used++] = (c >= 32 && c < 127) ? (char)c : ' ';
        }
    }
    out[used] = 0;
}
static void player_log(void *opaque, int level, const libvlc_log_t *ctx, const char *fmt, va_list args) {
    (void) opaque;
    if (level < 2) return; /* Native notices, warnings and errors, no verbose request dumps. */
    char raw[3072], safe[3072], text[3328];
    const char *module = NULL;
    vsnprintf(raw, sizeof(raw), fmt, args);
    sanitize(raw, safe, sizeof(safe));
    libvlc_log_get_context(ctx, &module, NULL, NULL);
    snprintf(text, sizeof(text), "%s: %s", module ? module : "VLC", safe);
    __android_log_write(level >= 4 ? ANDROID_LOG_ERROR : level == 3 ? ANDROID_LOG_WARN : ANDROID_LOG_INFO,
                        "KitsunebiPlayer", text);
    pthread_mutex_lock(&lock);
    if (level >= 4) snprintf(last_error, sizeof(last_error), "%.760s", text);
    char entry[600];
    snprintf(entry, sizeof(entry), "%s %.575s\n", level >= 4 ? "Error" : level == 3 ? "Warning" : "Notice", text);
    size_t add = strlen(entry), used = strlen(recent_log);
    while (used + add >= sizeof(recent_log)) {
        char *line = strchr(recent_log, '\n');
        if (!line) { recent_log[0] = 0; used = 0; break; }
        memmove(recent_log, line + 1, strlen(line + 1) + 1); used = strlen(recent_log);
    }
    memcpy(recent_log + used, entry, add + 1);
    pthread_mutex_unlock(&lock);
}
JNIEXPORT void JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeAttach(JNIEnv *env, jclass type, jlong instance) {
    (void) env; (void) type;
    if (instance) libvlc_log_set((libvlc_instance_t *)(intptr_t)instance, player_log, NULL);
}
JNIEXPORT void JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeDetach(JNIEnv *env, jclass type, jlong instance) {
    (void) env; (void) type;
    if (instance) libvlc_log_unset((libvlc_instance_t *)(intptr_t)instance);
}
JNIEXPORT void JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeClear(JNIEnv *env, jclass type) {
    (void) env; (void) type;
    pthread_mutex_lock(&lock); last_error[0] = 0; recent_log[0] = 0; pthread_mutex_unlock(&lock);
}
JNIEXPORT jstring JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeLastError(JNIEnv *env, jclass type) {
    (void) type;
    char value[sizeof(last_error)];
    pthread_mutex_lock(&lock); memcpy(value, last_error, sizeof(value)); pthread_mutex_unlock(&lock);
    return (*env)->NewStringUTF(env, value);
}

JNIEXPORT jstring JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeRecentLog(JNIEnv *env, jclass type) {
    (void) type;
    char value[sizeof(recent_log)];
    pthread_mutex_lock(&lock); memcpy(value, recent_log, sizeof(value)); pthread_mutex_unlock(&lock);
    return (*env)->NewStringUTF(env, value);
}
