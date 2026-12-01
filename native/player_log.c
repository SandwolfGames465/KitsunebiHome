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
#include "player_diagnostics.h"
#ifdef FULL_VLC_TEST
#include "vlc_log_queue.h"
#endif

static char last_error[768];
static char recent_log[4096];
static char output_path[1536];
static unsigned output_lines;
/* Only module-selection metadata, never request dumps, cue text, or per-frame messages. */
static void capture_output(const char *fmt, va_list args) {
    if (strcmp(fmt, "using %s module \"%s\"")) return;
    char text[160];
    vsnprintf(text, sizeof(text), fmt, args);
    if (strncmp(text, "using vout display module ", 26) &&
        strncmp(text, "using decoder module ", 21) &&
        strncmp(text, "using text renderer module ", 27) &&
        strncmp(text, "using spu blender module ", 25)) return;
    /* Module names are plugin identifiers, not arbitrary log payloads. */
    for (const char *p = text; *p; p++)
        if (!((*p >= 'a' && *p <= 'z') || (*p >= 'A' && *p <= 'Z') ||
              (*p >= '0' && *p <= '9') || strchr(" _-\"", *p))) return;
    pthread_mutex_lock(&lock);
    if (output_lines == 8) {
        char *line = strchr(output_path, '\n');
        if (line) memmove(output_path, line + 1, strlen(line + 1) + 1);
        else output_path[0] = 0;
        output_lines--;
    }
    {
        size_t used = strlen(output_path);
        snprintf(output_path + used, sizeof(output_path) - used, "%s\n", text);
        output_lines++;
    }
    pthread_mutex_unlock(&lock);
}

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
#ifdef FULL_VLC_TEST
    if (atomic_load(&full_until)) {
        const char *source=NULL;
        libvlc_log_get_context(ctx,&source,NULL,NULL);
        va_list complete;
        va_copy(complete,args); full_log(level,source,fmt,complete); va_end(complete);
        /* Full capture never sends request text to logcat. */
        va_list diagnostics;
        va_copy(diagnostics,args); diag_capture(fmt,diagnostics); va_end(diagnostics);
        if(level<2)capture_output(fmt,args);
        return;
    }
#endif
    va_list diagnostics;
    va_copy(diagnostics, args); diag_capture(fmt, diagnostics); va_end(diagnostics);
    if (level < 2) { capture_output(fmt, args); return; } /* Selection metadata only. */
    /* Native notices, warnings and errors, no verbose request dumps. */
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
    pthread_mutex_lock(&lock); last_error[0] = 0; recent_log[0] = 0; output_path[0] = 0; output_lines = 0; pthread_mutex_unlock(&lock);
}
JNIEXPORT jstring JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeLastError(JNIEnv *env, jclass type) {
    (void) type;
    char value[sizeof(last_error)];
    pthread_mutex_lock(&lock); memcpy(value, last_error, sizeof(value)); pthread_mutex_unlock(&lock);
    return (*env)->NewStringUTF(env, value);
}

JNIEXPORT jstring JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeRecentLog(JNIEnv *env, jclass type) {
    (void) type;
    char value[sizeof(recent_log) + sizeof(output_path) + 96];
    pthread_mutex_lock(&lock);
    snprintf(value, sizeof(value), "Native module observations (not surface-path proof):\n%s%s", output_path[0] ? output_path : "Not observed\n", recent_log);
    pthread_mutex_unlock(&lock);
    return (*env)->NewStringUTF(env, value);
}

JNIEXPORT void JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeDiagnosticsConfigure(JNIEnv *env, jclass type, jlong session, jlong remaining) {
    (void)env; (void)type; diag_configure(session, remaining);
}
JNIEXPORT jstring JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeDiagnosticsSnapshot(JNIEnv *env, jclass type) {
    (void)type; char value[8192]; diag_snapshot(value, sizeof(value));
    return (*env)->NewStringUTF(env, value);
}

JNIEXPORT void JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeFullConfigure(JNIEnv *env,jclass type,jlong session,jlong until) {
    (void)env; (void)type; (void)session; (void)until;
#ifdef FULL_VLC_TEST
    full_config(session,until);
#endif
}
JNIEXPORT void JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeFullEvent(JNIEnv *env,jclass type,jboolean tune,jbyteArray value) {
    (void)env; (void)type; (void)tune; (void)value;
#ifdef FULL_VLC_TEST
    char text[4096];
    jsize length=(*env)->GetArrayLength(env,value);
    if(length<0||(size_t)length>=sizeof(text))return;
    (*env)->GetByteArrayRegion(env,value,0,length,(jbyte*)text);text[length]=0;
    struct full_row *r=NULL;
    if(tune) {
        /* Tune boundaries must survive a full queue. The drain never does I/O under this lock. */
        pthread_mutex_lock(&full_lock);
        long long until=atomic_load(&full_until);
        if(until>diag_now()) {
            if(full_count==FULL_ROWS) {
                full_read=(full_read+1)%FULL_ROWS;full_count--;atomic_fetch_add(&full_lost,1);
            }
            r=&full_rows[(full_read+full_count)%FULL_ROWS];
            r->at=diag_now();r->level=-1;r->tune=++full_tune;
            snprintf(r->module,sizeof(r->module),"player");
        } else pthread_mutex_unlock(&full_lock);
    } else r=full_reserve(-1,"player");
    if(r)full_finish(r,snprintf(r->text,sizeof(r->text),"%s",text));
#endif
}
JNIEXPORT jbyteArray JNICALL Java_com_android_cts_kitsunebihome_PlayerLog_nativeFullDrain(JNIEnv *env,jclass type,jlong session) {
    (void)env; (void)type; (void)session;
#ifdef FULL_VLC_TEST
    /* Worker only. Take one record per lock, never through Binder. */
    struct full_row row;
    unsigned lost;
    pthread_mutex_lock(&full_lock);
    if (session!=full_session) { pthread_mutex_unlock(&full_lock); return NULL; }
    lost=atomic_exchange(&full_lost,0);
    if (!full_count && !lost) { pthread_mutex_unlock(&full_lock); return NULL; }
    if (lost) {
        row.at=diag_now();row.tune=0;row.level=-2;
        snprintf(row.module,sizeof(row.module),"player");
        snprintf(row.text,sizeof(row.text),"[records omitted or truncated=%u]",lost);
    } else {
        row=full_rows[full_read];
        full_read=(full_read+1)%FULL_ROWS; full_count--;
    }
    pthread_mutex_unlock(&full_lock);
    char packet[FULL_WIDTH+128];
    int n=snprintf(packet,sizeof(packet),"%lld\n%u\n%d\n%s\n%s",row.at,row.tune,row.level,row.module,row.text);
    if(n<0||(size_t)n>=sizeof(packet))return NULL;
    jbyteArray bytes=(*env)->NewByteArray(env,n);
    if(bytes)(*env)->SetByteArrayRegion(env,bytes,0,n,(const jbyte*)packet);
    return bytes;
#else
    return NULL;
#endif
}
