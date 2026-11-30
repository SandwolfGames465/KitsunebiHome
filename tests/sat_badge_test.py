import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
b=(src/"PlayerBanner.java").read_text(); a=(src/"PlayerActivity.java").read_text()
assert 'SAT_LABEL = "SAT over IP"' in b and "showSat(live)" in b
assert b.count("setFormat(floatingFormat, v, au)")==1 and "setFormat(format, v, au)" in b
assert "banner.setLive(live)" in a and "t.setText(SAT_LABEL)" in b
assert "formatSlot.setVisibility(format.getChildCount() == 0 ? View.GONE" in b and "[...]" not in b
d=tempfile.mkdtemp()
Path(d,"T.java").write_text("""
package com.android.cts.kitsunebihome;
public class T{ public static void main(String[] x){
 if(!PlayerBanner.showSat(true)||PlayerBanner.showSat(false)) throw new AssertionError(1);
 if(!"SAT over IP".equals(PlayerBanner.SAT_LABEL)) throw new AssertionError(2);
 String[] k=PlayerBanner.badgeKinds(true,1,1); if(!String.join(",",k).equals("sat,audio,video")) throw new AssertionError(3);
 if(!String.join(",",PlayerBanner.badgeKinds(false,0,1)).equals("audio")||PlayerBanner.badgeKinds(false,0,0).length!=0) throw new AssertionError(4);}}
""")
Path(d,"ClockFormat.java").write_text('package com.android.cts.kitsunebihome; final class ClockFormat {static java.text.SimpleDateFormat timeFormatter(android.content.Context c){return new java.text.SimpleDateFormat("h:mm a",java.util.Locale.US);}}')
sdk=str(repo/"sdk/android-36/android.jar"); cls=str(repo/"out/cls")
subprocess.run(["javac","-nowarn","--release","8","-cp",sdk+":"+cls+":"+":".join(map(str,(repo/"libs").glob("*.jar"))),"-d",d,str(src/"PlayerBanner.java"),str(src/"BannerScale.java"),d+"/ClockFormat.java",d+"/T.java"],check=True)
subprocess.run(["java","-cp",d+":"+sdk,"com.android.cts.kitsunebihome.T"],check=True)
print("sat badge checks pass")
