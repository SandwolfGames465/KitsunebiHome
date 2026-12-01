/* Opt-in, bounded VLC diagnostics. Exact format allowlist excludes all media,
 * paths, request payloads and free-form decoder strings. No heap, JNI, IO or
 * callbacks in the VLC log hook. Snapshot formatting runs on a Binder worker. */
#include <time.h>
#include <stdatomic.h>
#include <stdlib.h>

#define DIAG_ROWS 32
#define DIAG_WIDTH 192
#define DIAG_TYPES 12
#define DIAG_MODULES 12
static pthread_mutex_t diag_lock = PTHREAD_MUTEX_INITIALIZER;
static atomic_llong diag_deadline;
static long long diag_session;
static unsigned long long diag_counts[DIAG_TYPES], diag_last[DIAG_TYPES];
static char diag_rows[DIAG_ROWS][DIAG_WIDTH];
static unsigned diag_next, diag_used;
/* Module choices often arrive together. Keep bounded distinct choices outside
 * the one-example/second message ring, so text/SPU selections are not lost. */
static char diag_modules[DIAG_MODULES][128];
static unsigned diag_module_count;
static const char *diag_formats[DIAG_TYPES] = {
    "picture is too late to be displayed (missing %ld ms)",
    "picture might be displayed late (missing %ld ms)",
    "dropping pictures",
    "buffer too late (%ld us): dropped",
    "buffer too early (%ld us): dropped",
    "Stream buffering done (%d ms in %d ms)",
    "Resuming buffering/playback after %ldms",
    "got decoder error: %d",
    "decoder initialization failed",
    "Buffers returned before output format is set, dropping frame",
    "Invalid buffer, dropping frame",
    "using %s module \"%s\""
};
static long long diag_now(void) {
    struct timespec t;
    clock_gettime(CLOCK_BOOTTIME, &t);
    return (long long)t.tv_sec * 1000 + t.tv_nsec / 1000000;
}
static void diag_configure(long long session, long long until) {
    pthread_mutex_lock(&diag_lock);
    if (until > 0 && session != diag_session) {
        memset(diag_counts, 0, sizeof(diag_counts)); memset(diag_last, 0, sizeof(diag_last));
        diag_next = diag_used = diag_module_count = 0; diag_session = session;
    }
    long long now = diag_now();
    if (until > now + 259200000) until = now + 259200000;
    atomic_store(&diag_deadline, until > now ? until : 0);
    pthread_mutex_unlock(&diag_lock);
}
static void diag_capture(const char *fmt, va_list args) {
    long long deadline = atomic_load(&diag_deadline);
    if (!deadline) return;
    unsigned type;
    for (type = 0; type < DIAG_TYPES; type++) if (!strcmp(fmt, diag_formats[type])) break;
    if (type == DIAG_TYPES) return;
    long long now = diag_now();
    if (now >= deadline) return;
    char text[DIAG_WIDTH];
    vsnprintf(text, sizeof(text), fmt, args);
    if (type == 11) {
        if (strncmp(text, "using decoder module ", 21) &&
            strncmp(text, "using vout display module ", 26) &&
            strncmp(text, "using audio output module ", 26) &&
            strncmp(text, "using text renderer module ", 27) &&
            strncmp(text, "using spu text module ", 22) &&
            strncmp(text, "using spu blending module ", 26)) return;
        for (const char *p = text; *p; p++)
            if (!( (*p >= 'a' && *p <= 'z') || (*p >= 'A' && *p <= 'Z') ||
                   (*p >= '0' && *p <= '9') || strchr(" _-\"", *p))) return;
    }
    if (pthread_mutex_trylock(&diag_lock)) return; /* Never wait on report IPC. */
    if (now >= atomic_load(&diag_deadline)) { pthread_mutex_unlock(&diag_lock); return; }
    diag_counts[type]++;
    if (type == 11 && strlen(text) < sizeof(diag_modules[0])) {
        unsigned i;
        for (i = 0; i < diag_module_count; i++) if (!strcmp(text, diag_modules[i])) break;
        if (i == diag_module_count && i < DIAG_MODULES) {
            memcpy(diag_modules[i], text, strlen(text) + 1); diag_module_count++;
        }
    }
    /* Aggregate every observed message; retain at most one example/category/s. */
    if (!diag_last[type] || now - diag_last[type] >= 1000) {
        snprintf(diag_rows[diag_next], DIAG_WIDTH, "%lldms %.156s", now, text);
        diag_next = (diag_next + 1) % DIAG_ROWS; if (diag_used < DIAG_ROWS) diag_used++;
        diag_last[type] = now;
    }
    pthread_mutex_unlock(&diag_lock);
}
static const char *diag_names[DIAG_TYPES] = {
    "late-picture", "possibly-late-picture", "dropping-pictures", "late-audio-buffer",
    "early-audio-buffer", "buffering-complete", "buffering-resumed", "decoder-error",
    "decoder-init-failed", "no-output-format", "invalid-buffer", "module-selection"
};
static void diag_snapshot(char *out, size_t size) {
    pthread_mutex_lock(&diag_lock);
    size_t used = (size_t)snprintf(out, size,
        "VLC observed log-message counts (not decoded/presented frame totals):\n");
    for (unsigned i = 0; i < DIAG_TYPES && used < size; i++)
        used += (size_t)snprintf(out + used, size - used, "%s=%llu\n", diag_names[i], diag_counts[i]);
    if (used < size) used += (size_t)snprintf(out + used, size - used,
        "Observed module choices (not proof of native presentation or per-update cost):\n");
    for (unsigned i = 0; i < diag_module_count && used < size; i++)
        used += (size_t)snprintf(out + used, size - used, "%s\n", diag_modules[i]);
    for (unsigned i = 0; i < diag_used && used < size; i++)
        used += (size_t)snprintf(out + used, size - used, "%s\n",
            diag_rows[(diag_next + DIAG_ROWS - diag_used + i) % DIAG_ROWS]);
    pthread_mutex_unlock(&diag_lock);
}
