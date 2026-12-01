#include <assert.h>
#include <stdio.h>
#include <string.h>
#include <stdarg.h>
#include <pthread.h>
#include <time.h>
static long long now=10000;
static int fake_clock(clockid_t id,struct timespec *t) {
    (void)id;t->tv_sec=now/1000;t->tv_nsec=now%1000*1000000;return 0;
}
#define clock_gettime fake_clock
#include "../../native/player_diagnostics.h"
#include "../../native/vlc_log_queue.h"
static void full_message(const char *fmt,...) {
    va_list a;va_start(a,fmt);full_log(0,"decoder",fmt,a);va_end(a);
}
static void log_message(const char *fmt,...) {
    va_list a;va_start(a,fmt);diag_capture(fmt,a);va_end(a);
}
int main(void) {
    char out[8192];
    log_message(diag_formats[0],25L);assert(diag_counts[0]==0);
    diag_configure(1,now+5000);
    for(int i=0;i<10000;i++)log_message(diag_formats[0],25L);
    assert(diag_counts[0]==10000);assert(diag_used==1);
    log_message("GET http://user:secret@host/private?token=secret");
    log_message("decoder failed for %s","/sdcard/secret-file");
    log_message(diag_formats[11],"decoder","../../secret");
    assert(diag_counts[11]==0);
    log_message(diag_formats[11],"decoder","mediacodec");
    /* All choices in the same millisecond must survive the generic rate cap. */
    log_message(diag_formats[11],"decoder","cc");
    log_message(diag_formats[11],"text renderer","freetype");
    log_message(diag_formats[11],"spu text","freetype");
    log_message(diag_formats[11],"spu blending","blend");
    log_message(diag_formats[11],"vout display","android_display");
    assert(diag_module_count==6);
    for(int i=0;i<10000;i++)log_message(diag_formats[11],"text renderer","freetype");
    assert(diag_module_count==6);
    log_message(diag_formats[11],"access","private");
    log_message(diag_formats[11],"text renderer","/private/font.ttf");
    log_message(diag_formats[11],"spu blending","private?token=secret");
    assert(diag_module_count==6);
    log_message(diag_formats[5],90,100);
    log_message(diag_formats[7],-3);
    diag_snapshot(out,sizeof(out));
    assert(strstr(out,"late-picture=10000"));assert(strstr(out,"missing 25 ms"));
    assert(strstr(out,"using decoder module \"mediacodec\""));
    assert(strstr(out,"using text renderer module \"freetype\""));
    assert(strstr(out,"using spu blending module \"blend\""));
    assert(strstr(out,"using vout display module \"android_display\""));
    assert(strstr(out,"using decoder module \"cc\""));
    assert(strstr(out,"Stream buffering done (90 ms in 100 ms)"));
    assert(strstr(out,"got decoder error: -3"));assert(!strstr(out,"secret"));
    assert(!strstr(out,"GET"));assert(!strstr(out,"/sdcard"));
    now+=5001;log_message(diag_formats[0],999L);assert(diag_counts[0]==10000);
    diag_configure(2,now+259200001LL);assert(atomic_load(&diag_deadline)==now+259200000LL);
    for(int i=0;i<200;i++){now+=1001;log_message(diag_formats[0],(long)i);}
    assert(diag_used==DIAG_ROWS);diag_snapshot(out,sizeof(out));assert(strlen(out)<sizeof(out)-1);
    pthread_mutex_lock(&diag_lock);log_message(diag_formats[0],1L);pthread_mutex_unlock(&diag_lock);
    assert(diag_counts[0]==200); /* Snapshot contention never blocks the decoder. */
    diag_configure(2,0);log_message(diag_formats[0],200L);assert(diag_counts[0]==200);
    diag_configure(3,now+10000);assert(diag_used==0);assert(diag_counts[0]==0);assert(diag_module_count==0);
    for(int i=0;i<100;i++){char module[40];snprintf(module,sizeof(module),"module_%d",i);log_message(diag_formats[11],"text renderer",module);}
    assert(diag_module_count==DIAG_MODULES);
    char tiny[16];diag_snapshot(tiny,sizeof(tiny));assert(tiny[15]==0);
    full_message("disabled");assert(full_count==0);
    full_config(1,now+10);
    full_message("%s","unfiltered verbose record");
    assert(full_count==1&&strcmp(full_rows[0].text,"unfiltered verbose record")==0);
    for(int i=1;i<FULL_ROWS;i++)full_message("row %d",i);
    full_message("overflow");assert(full_count==FULL_ROWS&&atomic_load(&full_lost)==1);
    full_config(2,now+10);assert(full_count==0&&full_session==2);
    pthread_mutex_lock(&full_lock);full_message("contention");pthread_mutex_unlock(&full_lock);
    assert(full_count==0&&atomic_load(&full_lost)==1);
    full_message("%09000d",1);assert(strstr(full_rows[0].text,"omitted")&&atomic_load(&full_lost)==2);
    now+=10;full_message("expired");assert(full_count==1);
    full_config(2,0);full_message("stopped");assert(full_count==1);
    puts("Native VLC consent, deadline, redaction, ring bounds, rate cap and nonblocking hook tests passed");
}
