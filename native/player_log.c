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

/* Logs must not disclose signed playlist URLs, credentials or HTTP cookies. */
static void sanitize(const char *in, char *out, size_t size) {
    size_t used = 0;
    while (*in && used + 1 < size) {
        if (!strncasecmp(in, "http://", 7) || !strncasecmp(in, "https://", 8)
                || !strncasecmp(in, "rtsp://", 7)) {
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
    if (level >= 4) {
        pthread_mutex_lock(&lock);
        snprintf(last_error, sizeof(last_error), "%.760s", text);
        pthread_mutex_unlock(&lock);
    }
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
    pthread_mutex_lock(&lock); last_error[0] = 0; pthread_mutex_unlock(&lock);
}
JNIEXPORT jstring JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeLastError(JNIEnv *env, jclass type) {
    (void) type;
    char value[sizeof(last_error)];
    pthread_mutex_lock(&lock); memcpy(value, last_error, sizeof(value)); pthread_mutex_unlock(&lock);
    return (*env)->NewStringUTF(env, value);
}
