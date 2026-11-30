"""Offline metadata availability on API21/28/34 with native-vector UI checks on API28/34.
Serial JVM owner only. Temporary fixture keys, no APK request/install/reboot. Requires generated R.
"""
import os, shutil, subprocess, tempfile, zipfile, json, hashlib
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
with tempfile.TemporaryDirectory(prefix='real-home-recycler-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    # Ephemeral TEST ONLY signing identity for the real mandatory F-Droid entry.jar chain.
    meta=work/'metadata';meta.mkdir();key=meta/'test-only.jks'
    def tool(*args):subprocess.check_call([str(a) for a in args],cwd=work)
    tool('keytool','-J-Xmx128m','-genkeypair','-keystore',key,'-storetype','JKS','-alias','fixture',
         '-storepass','fixture-only','-keypass','fixture-only','-keyalg','RSA','-keysize','2048',
         '-validity','3650','-dname','CN=TEST ONLY AVAILABILITY')
    tool('keytool','-J-Xmx128m','-exportcert','-keystore',key,'-alias','fixture','-storepass','fixture-only','-file',meta/'fixture.der')
    (meta/'pin.txt').write_text(hashlib.sha256((meta/'fixture.der').read_bytes()).hexdigest())
    stamp=1800000000000
    index=json.dumps({'repo':{'timestamp':stamp},'packages':{'org.example.app':{'versions':{'0'*64:{
        'file':{'name':'/NEVER_REQUEST.apk','sha256':'0'*64,'size':12},
        'manifest':{'versionCode':7,'versionName':'7.0','usesSdk':{'minSdkVersion':21}}}}}}},separators=(',',':')).encode()
    (meta/'index-v2.json').write_bytes(index)
    entry={'timestamp':stamp,'version':20002,'index':{'name':'/index-v2.json','size':len(index),'sha256':hashlib.sha256(index).hexdigest()}}
    with zipfile.ZipFile(meta/'entry.jar','w',compression=zipfile.ZIP_DEFLATED) as z:z.writestr('entry.json',json.dumps(entry,separators=(',',':')))
    tool('jarsigner','-J-Xmx128m','-keystore',key,'-storepass','fixture-only','-keypass','fixture-only',
         '-sigalg','SHA256withRSA','-digestalg','SHA-256',meta/'entry.jar','fixture')

    for src in (repo/'src').rglob('*.java'):
        q=dst/src.relative_to(repo/'src');q.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy(src,q)
    for n in ['UpdaterAvailabilityTest.java','UpdaterAvailabilityUiTest.java','StorageManagerShadow.java']: shutil.copy(fixture/n,pkg)
    for f in (repo/'out/gen').rglob('R.java'):
        q=dst/f.relative_to(repo/'out/gen');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(f,q)
    def dep(i,p):
        return '<dependency><groupId>local</groupId><artifactId>jar%d</artifactId><version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'%(i,p)
    jars=[repo/'sdk/android-36/android.jar',repo/'libs/classes.jar']+list((repo/'libs/androidx').glob('x/*/classes.jar'))+list((repo/'libs/androidx/jar').glob('*.jar'))
    if os.environ.get('HOME_TEST_EXTRA_JAR'): jars.append(Path(os.environ['HOME_TEST_EXTRA_JAR']).resolve())
    if os.environ.get('HOME_TEST_OMIT_KTX'): jars=[p for p in jars if 'core-ktx' not in str(p)]
    pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>')
    (work/'pom.xml').write_text(pom)
    subprocess.check_call([mvn,'-q','dependency:resolve'],cwd=work)
    # Plain Maven does not add AAR classes to the test classpath. Extract real test support jars.
    for aar in (Path.home()/'.m2/repository/androidx/test').rglob('*.aar'):
        with zipfile.ZipFile(aar) as z:
            if 'classes.jar' in z.namelist():
                p=work/('aar%d.jar'%len(jars));p.write_bytes(z.read('classes.jar'));jars.append(p)
    if os.environ.get('HOME_TEST_OMIT_KTX'): jars=[p for p in jars if 'core-ktx' not in str(p)]
    pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>')
    (work/'pom.xml').write_text(pom)
    subprocess.check_call([mvn,'-q','test','-Dtest=UpdaterAvailabilityTest,UpdaterAvailabilityUiTest','-Davailability.fixture='+str(meta)]+(['-Dhome.expectMissingKtx=true'] if os.environ.get('HOME_TEST_OMIT_KTX') else []),cwd=work)
    for report in (work/'target/surefire-reports').glob('*.txt'): print(report.read_text())
