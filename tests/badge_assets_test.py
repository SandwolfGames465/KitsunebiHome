#!/usr/bin/env python3
"""Audio vectors share HDTV geometry, fixed cap height and X-only fitting."""
from pathlib import Path
import xml.etree.ElementTree as E
ns='{http://schemas.android.com/apk/res/android}'
ref=E.parse('res/drawable/video_flag_hdtv.xml').getroot()
files=sorted(Path('res/drawable').glob('audio_flag_*.xml'));assert len(files)==10
for f in files:
    root=E.parse(f).getroot()
    for a in ('width','height','viewportWidth','viewportHeight'): assert root.get(ns+a)==ref.get(ns+a),(f,a)
    assert root[0].attrib==ref[0].attrib,f
    assert root[1].get(ns+'translateY')=='4'
    assert 0<float(root[1][0].get(ns+'scaleX'))<=1
    assert all(ns+'scaleY' not in e.attrib for e in root.iter()),f
    assert all(e.get(ns+'fillColor')=='#FFFFFFFF' for e in root.iter('path') if e is not root[0])
    assert len(list(root.iter('path')))>=4
# Reuse the existing block-vector typeface wherever glyphs overlap HDTV.
glyphs=[g[0].get(ns+'pathData') for g in list(ref)[1:]]
for name,index,glyph in [('ac3',0,1),('eac3',0,1),('dts',0,1),('dts',1,2),('vorbis',0,3)]:
    fit=E.parse('res/drawable/audio_flag_'+name+'.xml').getroot()[1][0]
    letters=[e for e in fit if e.tag=='group']
    assert letters[index][0].get(ns+'pathData')==glyphs[glyph],name
assert E.tostring(E.parse('res/drawable/audio_flag_ac3.xml').getroot())==E.tostring(E.parse('res/drawable/audio_flag_eac3.xml').getroot())
assert not list(Path('res/drawable-nodpi').glob('audio_flag_*.png'))
print('10 custom audio vectors match HDTV box/stroke/cap baseline and X-only fit')

lq=E.parse('res/drawable/video_flag_lq.xml').getroot()
assert lq.attrib==ref.attrib and lq[0].attrib==ref[0].attrib
assert all(e.get(ns+'translateY')=='4' for e in list(lq)[1:])
assert all(ns+'scaleY' not in e.attrib and ns+'scaleX' not in e.attrib for e in lq.iter())
assert lq[1][0].get(ns+'pathData')=='M0,0H3V10H10V13H0Z'
print('LQ vector matches HDTV 57x21 outline, block font and unscaled Y=4 caps')
