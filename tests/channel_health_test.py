import subprocess,tempfile,glob
from pathlib import Path
repo=Path(__file__).resolve().parents[1];src=repo/'src/com/android/cts/kitsunebihome'
fakes=glob.glob(str(repo/'tests/fixtures/channel_health_fakes/**/*.java'),recursive=True)
with tempfile.TemporaryDirectory() as d:
    # LiveData's Channel is needed; stub it so the test is hermetic
    stub=Path(d)/'src/com/android/cts/kitsunebihome';stub.mkdir(parents=True)
    (stub/'LiveData.java').write_text('package com.android.cts.kitsunebihome;public class LiveData{public static class Channel{public String id,tvgId="",url;public int slot;}}')
    files=fakes+[str(stub/'LiveData.java')]+[str(src/n) for n in('ChannelHealth.java','ChannelHealthPolicy.java','ChannelHealthProvider.java','OnAirPolicy.java')]+[str(repo/'tests/ChannelHealthTest.java')]
    subprocess.check_call(['javac','-nowarn','--release','8','-d',d]+files)
    print(subprocess.check_output(['java','-cp',d,'com.android.cts.kitsunebihome.ChannelHealthTest'],text=True,stderr=subprocess.STDOUT,timeout=15).strip())
    files=[str(stub/'LiveData.java')]+[str(src/n) for n in('ChannelHealth.java','ChannelHealthPolicy.java','ChannelHealthProvider.java','OnAirPolicy.java')]
    subprocess.check_call(['javac','-nowarn','--release','8','-cp',str(repo/'sdk/android-36/android.jar'),'-d',d+'/real']+files)
    print('compiles against android.jar')
