import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1];src=repo/'src/com/android/cts/kitsunebihome'
with tempfile.TemporaryDirectory() as d:
    subprocess.check_call(['javac','-nowarn','--release','17','-d',d,str(src/'SearchWidgetSizer.java'),str(repo/'tests/SearchWidgetSizerTest.java')])
    print(subprocess.check_output(['java','-cp',d,'com.android.cts.kitsunebihome.SearchWidgetSizerTest'],text=True).strip())
