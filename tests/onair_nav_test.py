import subprocess,tempfile,glob
from pathlib import Path
repo=Path(__file__).resolve().parents[1];src=repo/'src/com/android/cts/kitsunebihome'
ax=':'.join(sorted(glob.glob(str(repo/'libs/androidx/jar/*.jar'))+glob.glob(str(repo/'libs/androidx/x/*/classes.jar'))))
cp=str(repo/'sdk/android-36/android.jar')+':'+str(repo/'libs/classes.jar')+':'+ax
with tempfile.TemporaryDirectory() as d:
    subprocess.check_call(['javac','-nowarn','--release','8','-cp',cp,'-sourcepath',str(repo/'src')+':'+str(repo/'out/gen'),'-d',d,str(src/'OnAirPolicy.java'),str(src/'PlaybackRequest.java'),str(repo/'tests/OnAirNavTest.java')])
    print(subprocess.check_output(['java','-cp',d+':/usr/share/java/com.android.json.jar','com.android.cts.kitsunebihome.OnAirNavTest'],text=True,stderr=subprocess.STDOUT,timeout=20).strip())
