#!/usr/bin/env python3
"""Real signatures, ephemeral fixture-only keys. Optional API21 ART via TRUST_ADB_SERIAL.
No install, no reboot, no production signing key, no fixture keys committed.
"""
import os, pathlib, re, shutil, struct, subprocess, tempfile
R=pathlib.Path(__file__).resolve().parents[1]
W=pathlib.Path(os.environ.get('TRUST_TEST_WORK', tempfile.mkdtemp(prefix='apk-trust-')))
W.mkdir(parents=True,exist_ok=True)
def run(*args): subprocess.run([str(a) for a in args],check=True)
signer=pathlib.Path(os.environ.get('TRUST_APKSIGNER_JAR','/nonexistent-set-TRUST_APKSIGNER_JAR'))
assert signer.is_file(), 'set TRUST_APKSIGNER_JAR to build-tools 36+ apksigner.jar'
# Real binary manifests exercise apksig's target-SDK minimum scheme rule.
import zipfile
for target,name in ((28,'unsigned'),(30,'target30-unsigned')):
    manifest=W/(name+'.xml')
    manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.example.trustfixture" android:versionCode="1"><uses-sdk android:minSdkVersion="21" android:targetSdkVersion="'+str(target)+'"/><application/></manifest>')
    run(R/'tools/aapt2','link','-I',R/'sdk/android-36/android.jar','--manifest',manifest,'-o',W/(name+'.apk'))
    # Stored payload allows corruption without rewriting the signing block.
    with zipfile.ZipFile(W/(name+'.apk'),'a') as z:
        z.writestr('assets/probe',b'fixture payload',compress_type=zipfile.ZIP_STORED)
for k in ('a','b'):
    if not (W/(k+'.jks')).exists():
        run('keytool','-genkeypair','-keystore',W/(k+'.jks'),'-storetype','JKS','-alias',k,'-storepass','fixture-only','-keypass','fixture-only','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=TEST ONLY '+k)
    run('keytool','-exportcert','-keystore',W/(k+'.jks'),'-alias',k,'-storepass','fixture-only','-file',W/(k+'.der'))
def key(k): return ['--ks',W/(k+'.jks'),'--ks-key-alias',k,'--ks-pass','pass:fixture-only','--key-pass','pass:fixture-only']
def sign(name,v1=True,v2=True,v3=False,extra=(),source='unsigned'):
    run('java','-jar',signer,'sign','--min-sdk-version','21','--v1-signing-enabled',str(v1).lower(),'--v2-signing-enabled',str(v2).lower(),'--v3-signing-enabled',str(v3).lower(),'--v4-signing-enabled','false',*key('a'),*extra,'--out',W/(name+'.apk'),W/(source+'.apk'))
sign('v1',v2=False);sign('v12');sign('v123',v3=True);sign('multi',extra=['--next-signer',*key('b')])
sign('target30-v1',v2=False,source='target30-unsigned')
sign('target30-v12',source='target30-unsigned')
run('java','-jar',signer,'rotate','--out',W/'lineage','--old-signer',*key('a'),'--new-signer',*key('b'))
sign('v31',v3=True,extra=['--next-signer',*key('b'),'--lineage',W/'lineage','--rotation-min-sdk-version','33'])
b=bytearray((W/'v123.apk').read_bytes()); pos=b.index(b'fixture payload'); b[pos]^=1;(W/'payload-tampered.apk').write_bytes(b)
def corrupt_block(src,dst,blockid):
    b=bytearray((W/(src+'.apk')).read_bytes()); e=b.rfind(b'PK\x05\x06');cd=struct.unpack_from('<I',b,e+16)[0];size=struct.unpack_from('<Q',b,cd-24)[0]; p=cd-size-8+8
    while p<cd-24:
        n=struct.unpack_from('<Q',b,p)[0]; ident=struct.unpack_from('<I',b,p+8)[0]
        if ident==blockid:
            # signers length, signer length, signed-data length, signed-data, min/max,
            # signatures length, record length, algorithm, signature length, signature.
            q=p+12+8; sd=struct.unpack_from('<I',b,q)[0];q+=4+sd+8+4+4+4+4
            b[q+8]^=1;(W/(dst+'.apk')).write_bytes(b);return
        p+=8+n
    raise AssertionError('signature block not found')
# Strip the whole v2 signing block, retaining the authenticated v1 .SF marker.
b=bytearray((W/'v12.apk').read_bytes())
e=b.rfind(b'PK\x05\x06');cd=struct.unpack_from('<I',b,e+16)[0]
size=struct.unpack_from('<Q',b,cd-24)[0];start=cd-size-8
stripped=b[:start]+b[cd:]
struct.pack_into('<I',stripped,e-(cd-start)+16,start)
(W/'v2-stripped.apk').write_bytes(stripped)
corrupt_block('v123','v3-tampered',0xf05368c0);corrupt_block('v31','v31-tampered',0x1b93ad61)
cls=W/'cls';cls.mkdir(exist_ok=True)
sources=list((R/'third_party/apksig/com').rglob('*.java'))+[R/'src/com/android/cts/kitsunebihome/ApkTrustVerifier.java',R/'tests/ApkTrustVerifierTest.java']
run('javac','--release','8','-cp',R/'sdk/android-36/android.jar','-d',cls,*sources)
# JVM only facade. API21 ART below uses Android's real Base64, not this test class.
jvm=W/'jvm';jvm.mkdir(exist_ok=True)
stub=W/'jvm-src/android/util/Base64.java';stub.parent.mkdir(parents=True,exist_ok=True)
stub.write_text('package android.util; public final class Base64 { public static final int NO_WRAP=2; public static String encodeToString(byte[] b,int flags){return java.util.Base64.getEncoder().encodeToString(b);} public static byte[] decode(String s,int flags){return java.util.Base64.getDecoder().decode(s);} }')
run('javac','--release','8','-d',jvm,stub)
main='com.android.cts.kitsunebihome.ApkTrustVerifierTest'
jvm_output=subprocess.check_output(['java','-cp',str(jvm)+os.pathsep+str(cls),main,str(W)],text=True,stderr=subprocess.STDOUT)
print(jvm_output)
def passed_checks(output):
    match=re.search(r'^PASS ([1-9][0-9]*) cryptographic trust checks, runtime=',output,re.MULTILINE)
    assert match,output
    return int(match.group(1))
jvm_checks=passed_checks(jvm_output)
serial=os.environ.get('TRUST_ADB_SERIAL')
if serial:
    adb=os.environ.get('ADB','adb'); base=[adb,'-s',serial]
    sdk=subprocess.check_output(base+['shell','getprop','ro.build.version.sdk'],text=True).strip();assert sdk=='21',sdk
    # Use the ACTUAL compiled production APK DEX, plus just the test entrypoint.
    production=pathlib.Path(os.environ.get('TRUST_PRODUCTION_APK',str(R/'out/KitsunebiHome.apk')))
    assert production.is_file(), 'build production APK with PUBLISH_APK=0 first'
    jar=W/'harness.jar';run('jar','cf',jar,'-C',cls,'com/android/cts/kitsunebihome/ApkTrustVerifierTest.class')
    dex=W/'dex';dex.mkdir(exist_ok=True)
    run('java','-cp',R/'tools/r8.jar','com.android.tools.r8.D8','--min-api','21','--lib',R/'sdk/android-36/android.jar','--classpath',production,'--output',dex,jar)
    pd=W/'production-dex';pd.mkdir(exist_ok=True)
    with zipfile.ZipFile(production) as z:
        for name in z.namelist():
            if name.startswith('classes') and name.endswith('.dex') and '/' not in name:
                (pd/name).write_bytes(z.read(name))
    dest='/data/local/tmp/kitsunebi-trust-fixtures'
    run(*base,'shell','mkdir','-p',dest)
    for f in list(W.glob('*.apk'))+list(W.glob('*.der'))+list(dex.glob('*.dex')):
        run(*base,'push',f,dest+'/'+f.name)
    for f in pd.glob('*.dex'): run(*base,'push',f,dest+'/production-'+f.name)
    cp=':'.join([dest+'/'+f.name for f in dex.glob('*.dex')]+[dest+'/production-'+f.name for f in pd.glob('*.dex')])
    output=subprocess.check_output(base+['shell','dalvikvm','-cp',cp,main,dest],text=True,stderr=subprocess.STDOUT)
    print(output);assert passed_checks(output)==jvm_checks,output
    run(*base,'shell','rm','-rf',dest)
else: print('API21 ART NOT RUN. JVM success is not runtime proof.')
print('Fixtures and transient TEST ONLY keys in',W)
