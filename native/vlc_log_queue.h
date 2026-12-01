/* Temporary build only. Raw diagnostic data lives only in this bounded RAM queue. */
#define FULL_ROWS 128
#define FULL_WIDTH 8192
struct full_row { long long at; unsigned tune; int level; char module[64], text[FULL_WIDTH]; };
static struct full_row full_rows[FULL_ROWS];
static unsigned full_read, full_count, full_tune;
static atomic_uint full_lost;
static atomic_llong full_until;
static pthread_mutex_t full_lock = PTHREAD_MUTEX_INITIALIZER;
static long long full_session;

static void full_config(long long session, long long until) {
    pthread_mutex_lock(&full_lock);
    if (until > 0 && full_session != session) {
        full_session=session; full_read=full_count=full_tune=0; atomic_store(&full_lost,0);
    }
    atomic_store(&full_until,until);
    pthread_mutex_unlock(&full_lock);
}
static struct full_row *full_reserve(int level, const char *module) {
    long long deadline=atomic_load(&full_until);
    if (!deadline || diag_now()>=deadline) return NULL;
    if (pthread_mutex_trylock(&full_lock)) { atomic_fetch_add(&full_lost,1); return NULL; }
    if (deadline!=atomic_load(&full_until)) { pthread_mutex_unlock(&full_lock); return NULL; }
    if (full_count==FULL_ROWS) {
        atomic_fetch_add(&full_lost,1); pthread_mutex_unlock(&full_lock); return NULL;
    }
    struct full_row *r=&full_rows[(full_read+full_count)%FULL_ROWS];
    r->at=diag_now(); r->level=level; r->tune=full_tune;
    snprintf(r->module,sizeof(r->module),"%s",module?module:"VLC");
    return r;
}
static void full_finish(struct full_row *r, int n) {
    if (n<0 || (size_t)n>=sizeof(r->text)) {
        /* Never retain a partial credential-bearing record. */
        snprintf(r->text,sizeof(r->text),"[oversized or malformed VLC record omitted]");
        atomic_fetch_add(&full_lost,1);
    }
    full_count++;
    pthread_mutex_unlock(&full_lock);
}
static void full_log(int level,const char *module,const char *fmt,va_list args) {
    struct full_row *r=full_reserve(level,module);
    if (r) full_finish(r,vsnprintf(r->text,sizeof(r->text),fmt,args));
}
