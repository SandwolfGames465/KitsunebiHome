import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
b=(src/"PlayerBanner.java").read_text(); a=(src/"PlayerActivity.java").read_text()
assert 'SAT_LABEL = "SAT over IP"' in b and "showSat(live)" in b
assert b.count("setFormat(floatingFormat, video, audio)")==1 and "setFormat(format, video, audio)" in b
assert "banner.setLive(live)" in a and "sat ? SAT_LABEL" in b
i=b.index("void setFormat(TextView chip"); assert "return" not in b[i:b.index("chip.setText(label)")]  # never returns early on empty flags
d=tempfile.mkdtemp()
Path(d,"T.java").write_text("""
package com.android.cts.kitsunebihome;
public class T{ public static void main(String[] x){
 if(!PlayerBanner.showSat(true)||PlayerBanner.showSat(false)) throw new AssertionError(1);
 if(!"SAT over IP".equals(PlayerBanner.SAT_LABEL)) throw new AssertionError(2);}}
""")
sdk=str(repo/"sdk/android-36/android.jar"); cls=str(repo/"out/cls")
subprocess.run(["javac","-nowarn","--release","8","-cp",sdk+":"+cls+":"+":".join(map(str,(repo/"libs").glob("*.jar"))),"-d",d,str(src/"PlayerBanner.java"),d+"/T.java"],check=True)
subprocess.run(["java","-cp",d+":"+sdk,"com.android.cts.kitsunebihome.T"],check=True)
print("sat badge checks pass")
