from pathlib import Path
import hashlib
import subprocess
import tempfile
repo=Path(__file__).resolve().parents[1]
source=repo/'tests/fixtures/vlc-3.0.21-compressor.c'
assert hashlib.sha256(source.read_bytes()).hexdigest()=='0c0da5291c63c8bd5472a833b8a29e44eb7df4e1df286bf6dfc5a9fe9246ee5d'
s=source.read_text()
# Execute the upstream algorithm unmodified, with only VLC host types/mutex stubs.
# This is source-level DSP testing, not Android decoder/output integration.

prefix="""#include <math.h>
#include <stdlib.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#define AOUT_CHAN_MAX 9
typedef struct filter_sys_t filter_sys_t;
typedef int vlc_mutex_t;
typedef void vlc_object_t;
typedef union {float f_float;} vlc_value_t;
typedef struct {int i_nb_samples; void *p_buffer;} block_t;
typedef struct {struct {struct {int i_channels,i_rate;} audio;} fmt_in; void *p_sys;} filter_t;
#define aout_FormatNbChannels(a) ((a)->i_channels)
#define vlc_mutex_lock(a) ((void)0)
#define vlc_mutex_unlock(a) ((void)0)
"""
structs=s[s.index('#define A_TBL'):s.index('/*****************************************************************************\n * Module descriptor')]
work=s[s.index('static block_t * DoWork( filter_t * p_filter, block_t * p_in_buf )'):s.index('/*****************************************************************************\n * Callback functions')]
harness=r"""
int main(int argc, char **argv) {
 float makeup=argc>1?strtof(argv[1],NULL):12;
 filter_sys_t sys={0};filter_t filter={0};filter.p_sys=&sys;filter.fmt_in.audio.i_channels=2;
 sys.f_rms_peak=1;sys.f_attack=1.5;sys.f_release=100;sys.f_threshold=-20;
 sys.f_ratio=4;sys.f_knee=1;sys.f_makeup_gain=makeup;
 sys.pf_as[0]=1;
 for(int i=1;i<A_TBL;i++)sys.pf_as[i]=expf(-1.0f/(48000.0f*i/A_TBL));
 sys.rms.i_count=240;sys.la.i_count=480;DbInit(&sys);
 float b[960*2];double max=0,quiet=0,loud=0;int nq=0,nl=0;
 for(int block=0;block<300;block++){
   for(int i=0;i<960;i++){
    int n=block*960+i;
    float a=block<100?.01f:.99f;
    b[i*2]=b[i*2+1]=a*sinf(2*3.141592653589793*1000*n/48000.0);
   }
   block_t v={960,b};DoWork(&filter,&v);
   for(int i=0;i<960;i++){
    double a=fabs(b[i*2]);if(a>max)max=a;
    if(block>=50&&block<90){quiet+=b[i*2]*b[i*2];nq++;}
    if(block>=200){loud+=b[i*2]*b[i*2];nl++;}
   }
 }
 printf("makeup %.0f dB quiet RMS %.6f loud RMS %.6f max peak %.6f\n",makeup,sqrt(quiet/nq),sqrt(loud/nl),max);
 double scale=pow(10,(makeup-12)/20);
 if(!(sqrt(quiet/nq)>.027*scale && sqrt(quiet/nq)<.029*scale))return 1;
 if(!(sqrt(loud/nl)>.48*scale && sqrt(loud/nl)<.52*scale))return 2;
 // Prevent accidentally documenting this compressor as a real hard limiter.
 if(makeup==12 && !(max>1.0))return 3;
 // This particular fixture has less overshoot at 6 dB. Not a universal ceiling.
 if(makeup==6 && !(max>.50 && max<.53))return 4;
 return 0;
}
"""
with tempfile.TemporaryDirectory() as d:
 p=Path(d); c=p/'compressor.c'; exe=p/'dsp'
 c.write_text(prefix+structs+work+harness)
 subprocess.run(['cc','-O2',str(c),'-lm','-o',str(exe)],check=True)
 subprocess.run([str(exe), "12"],check=True)
 subprocess.run([str(exe), "6"],check=True)
print('Upstream VLC compressor actual C DSP: 12 dB unsafe transient reproduced; 6 dB boost/reduction and reduced fixture peak verified, not a hard limiter')
