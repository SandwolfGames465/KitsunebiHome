import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as d:
    subprocess.check_call(['javac','-nowarn','--release','8','-d',d,str(repo/'src/com/android/cts/kitsunebihome/ChannelNumbers.java'),str(repo/'tests/ChannelNumbersTest.java')])
    print(subprocess.check_output(['java','-cp',d,'com.android.cts.kitsunebihome.ChannelNumbersTest'],text=True).strip())
