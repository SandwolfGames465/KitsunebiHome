"""Icon resources: all densities and round variants, adaptive safe zone, TV banner size, aapt2 compile. No APK."""
import subprocess,sys
from pathlib import Path
from PIL import Image
repo=Path(__file__).resolve().parents[1];res=repo/'res'
for d,s in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144),('xxxhdpi',192)]:
    for n in ('ic_launcher','ic_launcher_round'):
        assert Image.open(res/('mipmap-%s/%s.png'%(d,n))).size==(s,s),(d,n)
fg=Image.open(res/'drawable-nodpi/ic_launcher_foreground.png').convert('RGBA');assert fg.size==(432,432)
bb=fg.split()[3].getbbox();c=432*(1-66/108)/2   # 66dp safe circle inside 108dp
assert bb and bb[0]>=c-1 and bb[1]>=c-1 and bb[2]<=432-c+1 and bb[3]<=432-c+1,bb
assert Image.open(res/'drawable-xhdpi/banner.png').size==(320,180)
for f in ('mipmap-anydpi-v26/ic_launcher.xml','mipmap-anydpi-v26/ic_launcher_round.xml'):assert 'adaptive-icon' in (res/f).read_text()
m=(repo/'AndroidManifest.xml').read_text()
for k in ('@mipmap/ic_launcher"','@mipmap/ic_launcher_round','@drawable/banner'):assert k in m,k
subprocess.check_call(['/usr/lib/android-sdk/build-tools/debian/aapt2','compile','--dir',str(res),'-o','/tmp/icon_res.zip'])
print('icon ok, fg bbox',bb)
