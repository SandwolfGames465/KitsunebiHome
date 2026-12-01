"""Production launcher/playlist-tab runtime regressions on Robolectric API 28.
Run from the integrated checkout. Requires existing generated R classes and Maven.
No APK build, device install or release. The Host fixture uses a real guide grid
with deterministic channel data instead of the asynchronous network loader.
"""
import os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
with tempfile.TemporaryDirectory(prefix='live-tab-gate-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    for src in (repo/'src').rglob('*.java'):
        q=dst/src.relative_to(repo/'src');q.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy(src,q)
    shutil.copy(fixture/'LiveTabGateRobolectricTest.java',pkg)
    pass
    # This landscape 960dp fixture is a tablet-class width, so the real qualified tablet dimensions must resolve.
    aapt=Path(os.environ.get('AAPT2',str(repo/'tools/aapt2')))
    if not aapt.is_file(): subprocess.check_call(['sh',str(repo/'tools/bootstrap-aapt2.sh')])
    sdkjar=os.environ.get('ANDROID_JAR',str(repo/'sdk/android-36/android.jar'))
    resarchive=work/'tablet-res.ap_'
    subprocess.check_call([str(aapt),'compile','--dir',str(repo/'res'),'-o',str(work/'tablet-res.zip')])
    subprocess.check_call([str(aapt),'link','-o',str(resarchive),'-I',sdkjar,'--manifest',str(repo/'AndroidManifest.xml'),'--min-sdk-version','21','--target-sdk-version','36','--java',str(dst),str(work/'tablet-res.zip')])
    shutil.copy(repo/'tests/fixtures/icon_physics/TabletTestApplication.java',pkg)
    (work/'src/test/resources').mkdir(parents=True,exist_ok=True)
    (work/'src/test/resources/robolectric.properties').write_text('application=com.android.cts.kitsunebihome.TabletTestApplication\n')
    test_env=dict(os.environ); test_env['JAVA_TOOL_OPTIONS']=test_env.get('JAVA_TOOL_OPTIONS','')+' -Dtablet.resourceArchive='+str(resarchive)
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
    subprocess.check_call([mvn,'-q','test']+(['-Dhome.expectMissingKtx=true'] if os.environ.get('HOME_TEST_OMIT_KTX') else []),cwd=work,env=test_env)
    for report in (work/'target/surefire-reports').glob('*.txt'): print(report.read_text())
