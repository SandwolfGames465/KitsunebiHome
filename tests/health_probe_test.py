import subprocess,tempfile,threading,time,socket,sys
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
J=repo/"src/com/android/cts/kitsunebihome"
sdk=repo/"sdk/android-36/android.jar"; js="/usr/share/java/com.android.json.jar"
log=[]
def mk(name):
    class H(BaseHTTPRequestHandler):
        protocol_version="HTTP/1.1"
        def log_message(self,*a): pass
        def send(self,code,body,ctype="application/vnd.apple.mpegurl",extra=()):
            self.send_response(code); self.send_header("Content-Type",ctype); self.send_header("Content-Length",str(len(body)))
            for k,v in extra: self.send_header(k,v)
            self.end_headers(); self.wfile.write(body)
        def do_GET(self):
            p=self.path; log.append((name,p,dict((k.lower(),v) for k,v in self.headers.items())))
            try: self.route(p)
            except (BrokenPipeError,ConnectionResetError): pass
        def route(self,p):
            if name=="B":
                if p=="/media.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\ns1.ts\n#EXTINF:2.0,\ns2.ts\n")
                return self.send(200,b"x"*60000,"video/mp2t")
            if p=="/master.m3u8": return self.send(200,b"#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=500000\nv1.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=1000000\nv2.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2000000\nv3.m3u8\n")
            if p=="/v2.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\nseg0.ts\n#EXTINF:2.0,\nseg1.ts\n#EXTINF:2.0,\nseg2.ts\n")
            if p.startswith("/seg"): return self.send(200,b"y"*100000,"video/mp2t")
            if p=="/redir": return self.send(302,b"",extra=[("Location","/master.m3u8")])
            if p.startswith("/chain"): n=int(p[6:]); return self.send(302,b"",extra=[("Location","/chain%d"%(n+1))])
            if p=="/loop": return self.send(302,b"",extra=[("Location","/loop")])
            if p=="/html.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\nh.ts\n#EXTINF:2.0,\nh.ts\n")
            if p=="/h.ts": return self.send(200,b"<html><body>"+b"x"*100000+b"</body></html>","text/html")
            if p=="/tsunk.m3u8": return self.send(200,b"#EXTM3U\nt.ts\nt.ts\n")
            if p=="/t.ts": return self.send(200,TS,"video/mp2t")
            if p=="/okts.m3u8": return self.send(200,b"#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=100000\no.m3u8\n")
            if p=="/o.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\nt.ts\n#EXTINF:2.0,\nt.ts\n")
            if p=="/fmp4.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\nm.m4s\n")
            if p=="/frag.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\nf.m4s\n")
            if p=="/f.m4s": return self.send(200,b"\0\0\0\x18ftypiso5\0\0\0\0iso5iso6\0\0\x80\0moof"+b"\0"*60000,"video/mp4")
            if p=="/m.m4s": return self.send(200,b"\0\0\0\x18ftypiso5"+b"\0"*60000,"video/mp4")
            if p=="/empty.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\ne.ts\n#EXTINF:2.0,\ne.ts\n")
            if p=="/e.ts": return self.send(200,b"","video/mp2t")
            if p=="/au401.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\ns401.ts\n")
            if p=="/s401.ts": return self.send(401,b"no")
            if p=="/au_timeout.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\nst.ts\n")
            if p=="/st.ts": time.sleep(4); return self.send(200,b"x")
            if p=="/gone.m3u8": return self.send(404,b"no")
            if p=="/busy.m3u8": return self.send(503,b"no")
            if p=="/x.mpd.txt": return self.send(200,b"<MPD></MPD>","application/dash+xml")
            if p=="/live.bin": return self.send(200,b"\x47"+b"\0"*2000000,"video/mp2t")
            if p=="/slow.m3u8": return self.send(200,b"#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXTINF:0.5,\nslow.ts\n#EXTINF:0.5,\nslow.ts\n")
            if p=="/slow.ts":
                self.send_response(200); self.send_header("Content-Length","64000"); self.end_headers()
                for i in range(8): self.wfile.write(b"z"*8000); self.wfile.flush(); time.sleep(0.2)
                return
            if p=="/big.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:2.0,\nbig.ts\n#EXTINF:2.0,\nbig.ts\n")
            if p=="/big.ts": return self.send(200,b"b"*5000000,"video/mp2t")  # ignores Range
            if p=="/range.m3u8": return self.send(200,b"#EXTM3U\n#EXTINF:4.0,\n#EXT-X-BYTERANGE:200000@0\nfile.ts\n#EXTINF:4.0,\n#EXT-X-BYTERANGE:200000@200000\nfile.ts\n")
            if p=="/file.ts":
                r=self.headers.get("Range"); a,b=map(int,r.split("=")[1].split("-")); b=min(b,999999)
                return self.send(206,b"r"*(b-a+1),"video/mp2t",[("Content-Range","bytes %d-%d/1000000"%(a,b))])
            if p=="/xorigin": return self.send(302,b"",extra=[("Location",PB[0]+"/media.m3u8")])
            if p=="/hang.m3u8": time.sleep(5); return self.send(200,b"#EXTM3U\n")
            if p=="/drip.m3u8":
                self.send_response(200); self.send_header("Content-Length","100000"); self.end_headers()
                self.wfile.write(b"#EXTM3U\n"); self.wfile.flush()
                for i in range(100):
                    time.sleep(0.5); self.wfile.write(b"#"); self.wfile.flush()
                return
            self.send(404,b"")
    return H
PB=[None]
TS=b"".join((b"\x47"+b"\0"*187) for _ in range(400))
def serve(n):
    s=ThreadingHTTPServer(("127.0.0.1",0),mk(n)); s.daemon_threads=True; threading.Thread(target=s.serve_forever,daemon=True).start(); return s
sa,sb=serve("A"),serve("B"); pa,pb=sa.server_port,sb.server_port; PB[0]="http://127.0.0.1:%d"%pb
d=Path(tempfile.mkdtemp()); out=d/"o"; out.mkdir()
fx=repo/"tests/HealthProbeTest.java"
srcs=[str(J/n) for n in ("HealthProbePolicy.java","ChannelProbe.java","PlaybackRequest.java","LiveData.java","GuideLoadProgress.java","ChannelNumbers.java","ChannelOrder.java")]+[str(fx)]
# Compile actual ordering/progress/numbering alongside LiveData. Only unrelated UI
# boundaries are doubled, and fail loudly if the host HTTP probe reaches them.
osd=d/"OsdDialog.java"
osd.write_text('''package com.android.cts.kitsunebihome;
final class OsdDialog { static class Builder {
 Builder(android.content.Context c){throw new UnsupportedOperationException("UI outside probe test");}
 Builder setTitle(String s){throw new UnsupportedOperationException("UI outside probe test");}
 Builder setSingleChoiceItems(String[] a,int i,android.content.DialogInterface.OnClickListener l){throw new UnsupportedOperationException("UI outside probe test");}
 Builder setNegativeButton(String s,android.content.DialogInterface.OnClickListener l){throw new UnsupportedOperationException("UI outside probe test");}
 void show(){throw new UnsupportedOperationException("UI outside probe test");}
}}''')
srcs.append(str(osd))
sync=d/"LauncherSync.java"
sync.write_text('package com.android.cts.kitsunebihome; final class LauncherSync {static void changed(android.content.Context c){throw new UnsupportedOperationException("UI outside probe test");}}')
srcs.append(str(sync))
# Only clock dependency boundary is doubled, not probe/loader implementation.
clock=d/"ClockFormat.java";clock.write_text('package com.android.cts.kitsunebihome; final class ClockFormat {static java.text.SimpleDateFormat timeFormatter(android.content.Context c){return new java.text.SimpleDateFormat("h:mm a",java.util.Locale.US);}}');srcs.append(str(clock))
subprocess.check_call(["javac","--release","8","-nowarn","-cp",str(sdk)+":"+js,"-d",str(out)]+srcs)
cp=str(out)+":"+js
def run(sc):
    r=subprocess.run(["java","-cp",cp,"com.android.cts.kitsunebihome.HealthProbeTest",sc,str(pa),str(pb)],capture_output=True,text=True)
    print(r.stdout.strip(),r.stderr[-400:]); assert r.returncode==0,sc
for sc in ("policy","ok","slow","big","range","redir","loop","chain","404","503","mpd","ts","hang","gate","budget","html","tsunk","fmp4","frag","empty","seg401","segtimeout","okts"): run(sc)
# redirect: Cookie/Auth only to original origin; Referer kept; Host/Range/odd headers never forwarded
log.clear(); run("hdr")
a=[e for e in log if e[0]=="A" and e[1]=="/xorigin"][0][2]; b=[e for e in log if e[0]=="B"]
assert a.get("cookie")=="sid=1" and a.get("authorization")=="Bearer z" and a.get("referer")=="https://ref.test/",a
assert len(b)==3 and all("cookie" not in e[2] and "authorization" not in e[2] and e[2].get("referer")=="https://ref.test/" for e in b),b
assert all("x-odd" not in e[2] and e[2].get("host","").startswith("127.0.0.1") and "range" not in e[2] for e in log if e[1]=="/xorigin" or e[1]=="/media.m3u8")
assert all(e[2].get("accept-encoding")=="identity" for e in log)
# byte-range requests
log.clear(); run("range"); rr=[e[2].get("range") for e in log if e[1]=="/file.ts"]; assert rr==["bytes=0-199999","bytes=200000-399999"],rr
# big: range requested but server ignores it, client stops at cap
log.clear(); run("big"); assert [e[2].get("range") for e in log if e[1]=="/big.ts"]==["bytes=0-524287"]*2
# HTTP call count: master, variant, 2 segments
log.clear(); run("ok"); assert len([e for e in log if e[0]=="A"])==4,log
log.clear(); run("chain"); assert len([e for e in log if e[1].startswith("/chain")])<=4,log
run("deadline")
print("health probe tests pass")
