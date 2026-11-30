import subprocess,tempfile,re,sys
from pathlib import Path
repo=Path(__file__).resolve().parents[1]; S=repo/"src/com/android/cts/kitsunebihome"; F=repo/"tests/fixtures/health"
js="/usr/share/java/com.android.json.jar"; d=Path(tempfile.mkdtemp())
def jc(out,srcs,cp=""):
    out.mkdir(exist_ok=True); subprocess.check_call(["javac","--release","8","-nowarn","-cp",(cp+":" if cp else "")+js,"-d",str(out)]+[str(s) for s in srcs])
fx=[p for p in F.rglob("*.java")]
full=d/"full"; jc(full,fx+[S/n for n in("HealthProbePolicy.java","ChannelProbe.java","PlaybackRequest.java","HealthPlaybackGate.java","ChannelHealthJob.java")]+[repo/"tests/HealthJobTest.java"])
def strip(path):
    t=path.read_text(); return re.sub(r"//D1.*?//D2","",t,flags=re.S)
def old(name,rels):
    o=d/name; src=d/(name+"src"); src.mkdir()
    ps=[]
    for r in rels:
        p=src/Path(r).name; p.write_text(strip(F/r)); ps.append(p)
    jc(o,ps,str(full)); return o
o21=old("o21",["android/net/ConnectivityManager.java","android/app/job/JobParameters.java"])
o23=old("o23",["android/app/job/JobParameters.java"])
for sdk,pre in((21,str(o21)),(23,str(o23)),(28,"")):
    cp=(pre+":" if pre else "")+str(full)+":"+js
    r=subprocess.run(["java","-cp",cp,"com.android.cts.kitsunebihome.HealthJobTest",str(sdk)],capture_output=True,text=True,timeout=15)
    print(r.stdout.strip(),r.stderr[-800:]); assert r.returncode==0,sdk
# guard: API28 symbol only inside nested Api28; API23 symbols only behind SDK_INT checks
j=(S/"ChannelHealthJob.java").read_text()
assert j.count(".getNetwork()")==1 and j.index(".getNetwork()")>j.index("class Api28")
assert j.index("getActiveNetwork()")>j.index("SDK_INT >= 23") and j.index("getNetworkCapabilities")>j.index("SDK_INT >= 23")
print("health job tests pass")
