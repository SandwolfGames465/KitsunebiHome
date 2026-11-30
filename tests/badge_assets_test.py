#!/usr/bin/env python3
"""Audio flag PNGs must have no transparent padding so a 20dp row shows 20dp of art."""
import glob
from PIL import Image
fs=sorted(glob.glob('res/drawable-nodpi/audio_flag_*.png')); assert len(fs)==7
for f in fs:
    a=Image.open(f).convert('RGBA').getchannel('A'); w,h=a.size
    bb=a.point(lambda v:255 if v>0 else 0).getbbox()
    assert bb==(0,0,w,h) or (bb[1]==0 and bb[3]==h), (f,bb,a.size)
    assert bb[0]==0 and bb[2]==w,(f,bb)
print('audio flag alpha bounds fill full height/width')
