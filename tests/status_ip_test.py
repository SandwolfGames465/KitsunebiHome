#!/usr/bin/env python3
"""Pure JVM local IPv4 choice and TV-only visibility, plus lifecycle wiring checks."""
from pathlib import Path
import subprocess,tempfile
repo=Path(__file__).resolve().parents[1];src=repo/'src/com/android/cts/kitsunebihome'
a=(src/'MainActivity.java').read_text();c=(src/'LauncherControls.java').read_text();m=(src/'StatusIp.java').read_text()
assert 'if (StatusIp.offered(a)) toggle(a, body, "Show IP on Status Bar", StatusIp.KEY' in c
assert 'a.sp.getBoolean(KEY,false)' in m
assert 'statusIp.start()' in a and a.count('statusIp.stop()')==3
assert 'registerNetworkCallback(request,cb)' in m and 'unregisterNetworkCallback(callback)' in m
assert 'onLinkPropertiesChanged' in m and 'onLost' in m and 'generation==token' in m
assert 'FEATURE_LEANBACK' in m and 'UI_MODE_TYPE_TELEVISION' in m
# Existing hint filtering and rendering remain byte-for-byte untouched.
old=subprocess.check_output(['git','show','3b98704:src/com/android/cts/kitsunebihome/MainActivity.java'],cwd=repo,text=True)
def hints(s):return s.split('  void updateHint() {',1)[1].split('  @Override public boolean dispatchKeyEvent',1)[0]
assert hints(a).split('  ImmersiveBars immersive;')[0].replace(' immersiveHint(false);','').replace('    immersiveHint(true);\n','')==hints(old)
with tempfile.TemporaryDirectory() as d:
 t=Path(d)/'StatusIpTest.java';t.write_text('''package com.android.cts.kitsunebihome;
import java.net.*;import java.util.*;
public class StatusIpTest {
 static int n;static void ok(boolean b){n++;if(!b)throw new AssertionError(n);}
 static StatusIpPolicy.Address a(String ip,int transport,boolean active)throws Exception{return new StatusIpPolicy.Address(InetAddress.getByName(ip),transport,active);}
 public static void main(String[] x)throws Exception{
  ok(!StatusIpPolicy.offered(false,false));ok(StatusIpPolicy.offered(true,false));ok(StatusIpPolicy.offered(false,true));ok(StatusIpPolicy.offered(true,true));
  for(boolean tv:new boolean[]{false,true})for(boolean enabled:new boolean[]{false,true})for(String ip:new String[]{null,"","192.168.1.4"})ok(StatusIpPolicy.visible(tv,enabled,ip)==(tv&&enabled&&ip!=null&&!ip.isEmpty()));
  ok(StatusIpPolicy.pick(Collections.<StatusIpPolicy.Address>emptyList()).isEmpty());
  List<StatusIpPolicy.Address> list=new ArrayList<>();
  for(String ip:new String[]{"127.0.0.1","169.254.1.3","0.0.0.0","224.0.0.1","::1","fe80::1","2001:db8::1"}){list.add(a(ip,1,true));ok(StatusIpPolicy.pick(list).isEmpty());}
  list.add(a("10.0.0.8",0,true));ok(StatusIpPolicy.pick(list).isEmpty());
  list.add(a("192.168.1.8",1,false));ok(StatusIpPolicy.pick(list).equals("192.168.1.8"));
  list.add(a("10.0.0.2",2,false));ok(StatusIpPolicy.pick(list).equals("10.0.0.2"));
  list.add(a("192.168.1.9",1,true));ok(StatusIpPolicy.pick(list).equals("192.168.1.9"));
  list.add(a("10.0.0.3",2,true));ok(StatusIpPolicy.pick(list).equals("10.0.0.3"));
  System.out.println(n+" status IP policy checks passed");
 }
}''')
 subprocess.run(['javac','--release','8','-d',d,str(src/'StatusIpPolicy.java'),str(t)],check=True)
 subprocess.run(['java','-cp',d,'com.android.cts.kitsunebihome.StatusIpTest'],check=True)
print('TV-only default-off preference, callbacks, lifecycle and unchanged hint logic verified')
