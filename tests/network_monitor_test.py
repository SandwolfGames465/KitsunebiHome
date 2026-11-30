import subprocess,tempfile,shutil
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fx=repo/"tests/fixtures/netloss"
J=repo/"src/com/android/cts/kitsunebihome"
d=Path(tempfile.mkdtemp()); o=d/"o"; o2=d/"o2"; o.mkdir(); o2.mkdir()
files=[str(p) for p in fx.rglob("android/**/*.java")]+[str(fx/"M.java"),str(J/"NetworkLossPolicy.java"),str(J/"LiveNetworkMonitor.java")]
subprocess.check_call(["javac","--release","8","-nowarn","-d",str(o)]+files)
# API21 runtime: ConnectivityManager without API24/23 methods (NoSuchMethodError if called)
old=d/"old/android/net"; old.mkdir(parents=True)
t=(fx/"android/net/ConnectivityManager.java").read_text()
a=t.index("//D1"); b=t.index("//D2")
(old/"ConnectivityManager.java").write_text(t[:a]+t[b:])
subprocess.check_call(["javac","--release","8","-nowarn","-cp",str(o),"-d",str(o2),str(old/"ConnectivityManager.java")])
for sdk,cp in (("24",o),("26",o),("23",o),("21",o),("21",str(o2)+":"+str(o))):
    r=subprocess.run(["java","-cp",str(cp),"com.android.cts.kitsunebihome.M",sdk,"old" if cp!=o else "new"],capture_output=True,text=True)
    print(r.stdout.strip(),r.stderr[-300:]); assert r.returncode==0
