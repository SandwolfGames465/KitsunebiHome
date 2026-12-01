#!/usr/bin/env python3
"""Compile actual native log callback on host; no VLC/device or stream required."""
from pathlib import Path
import os, shutil, subprocess, tempfile
r = Path(__file__).resolve().parents[1]
java = Path(shutil.which("javac")).resolve().parent.parent
with tempfile.TemporaryDirectory() as d:
    d = Path(d)
    (d/"android").mkdir()
    (d/"android/log.h").write_text("#define ANDROID_LOG_ERROR 6\n#define ANDROID_LOG_WARN 5\n#define ANDROID_LOG_INFO 4\nint __android_log_write(int,const char*,const char*);\n")
    (d/"test.c").write_text('#include "' + str(r/"native/player_log.c") + '"\n' + r"""
#include <assert.h>
int __android_log_write(int p,const char*t,const char*x) { (void)p;(void)t;(void)x;return 0; }
void libvlc_log_set(libvlc_instance_t *i,libvlc_log_cb c,void *o){(void)i;(void)c;(void)o;}
void libvlc_log_unset(libvlc_instance_t *i){(void)i;}
void libvlc_log_get_context(const libvlc_log_t*c,const char**m,const char**f,unsigned*l){(void)c;(void)f;(void)l;*m="VLC";}
static void emit(int level,const char *fmt,...) {
 va_list a;va_start(a,fmt);player_log(NULL,level,NULL,fmt,a);va_end(a);
}
int main(void) {
 emit(0,"using %s module \"%s\"","vout display","android_display");
 assert(strstr(output_path,"android_display"));
 emit(0,"using %s module \"%s\"","decoder","cc");
 assert(strstr(output_path,"decoder module \"cc\""));
 char saved[sizeof(output_path)];strcpy(saved,output_path);
 for(int n=0;n<10000;n++) emit(0,"subtitle %s", "private cue");
 emit(0,"using %s module \"%s\"","access","privateplaylist");
 emit(0,"using %s module \"%s\"","decoder","https://private/token");
 assert(!strcmp(saved,output_path));
 assert(!strstr(recent_log,"private") && !strstr(output_path,"private"));
 for(int n=0;n<100;n++) emit(0,"using %s module \"%s\"","decoder","cc");
 assert(output_lines==8 && strlen(output_path)<sizeof(output_path));
 emit(0,"using %s module \"%s\"","vout display","gles2");
 assert(strstr(output_path,"gles2"));
 Java_com_android_cts_kitsunebihome_PlayerLog_nativeClear(NULL,NULL);
 assert(!output_path[0] && !output_lines);
 emit(4,"request https://private/token");
 assert(!strstr(recent_log,"private/token") && strstr(recent_log,"[stream URL]"));
 return 0;
}
""")
    subprocess.run(["gcc","-std=c11","-D_GNU_SOURCE","-Wall","-Wextra","-Werror","-Wno-format-truncation","-I"+str(d),"-I"+str(java/"include"),"-I"+str(java/"include/linux"),str(d/"test.c"),"-lpthread","-o",str(d/"test")],check=True)
    subprocess.run([str(d/"test")],check=True)
print("Native module allowlist, ignored per-frame/private payloads, 8-line ring and clear pass")
