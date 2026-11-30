import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1];src=repo/'src/com/android/cts/kitsunebihome'
with tempfile.TemporaryDirectory() as d:
    subprocess.check_call(['javac','-nowarn','--release','8','-d',d,str(src/'OnAirPolicy.java'),str(src/'GuideLoadProgress.java'),str(repo/'tests/OnAirTest.java')])
    print(subprocess.check_output(['java','-cp',d,'com.android.cts.kitsunebihome.OnAirTest'],text=True,timeout=15).strip())
    subprocess.check_call(['javac','-nowarn','--release','8','-cp',str(repo/'sdk/android-36/android.jar'),'-d',d+'/r',str(src/'OnAirPolicy.java'),str(src/'ChannelHealthProvider.java'),str(src/'ChannelHealth.java'),str(src/'ChannelHealthPolicy.java'),str(src/'LiveData.java')]) if False else None
