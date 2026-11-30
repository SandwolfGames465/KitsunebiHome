"""OsdDialog under Robolectric API 28. Requires Maven and network/cache.
Only MainActivity is a UI host fixture, not the launcher Activity or persistence path.
Production grid, focus helpers, AndroidX classes, and generated R are unmodified.
"""
import os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
srcdir=repo/'src/com/android/cts/kitsunebihome'
for n in ['CaptionSettings','PlayerActivity','LiveClock','LivePlaybackSettings','TabManagement','LiveGuide','HostInputs','PermActivity','RemoteButtonsActivity','SoftmodSettings']:
    assert 'AlertDialog' not in (srcdir/(n+'.java')).read_text(), n+' still uses AlertDialog'
with tempfile.TemporaryDirectory(prefix='real-home-recycler-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    for n in ['OsdDialog']:
        shutil.copy(repo/'src/com/android/cts/kitsunebihome'/(n+'.java'),pkg)
    for n in ['OsdDialogTest.java']: shutil.copy(fixture/n,pkg)
    for f in (repo/'out/gen').rglob('R.java'):
        q=dst/f.relative_to(repo/'out/gen');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(f,q)
    def dep(i,p):
        return '<dependency><groupId>local</groupId><artifactId>jar%d</artifactId><version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'%(i,p)
    jars=[repo/'sdk/android-36/android.jar']+list((repo/'libs/androidx').glob('x/*/classes.jar'))+list((repo/'libs/androidx/jar').glob('*.jar'))
    pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>')
    (work/'pom.xml').write_text(pom)
    subprocess.check_call([mvn,'-q','dependency:resolve'],cwd=work)
    # Plain Maven does not add AAR classes to the test classpath. Extract real test support jars.
    for aar in (Path.home()/'.m2/repository/androidx/test').rglob('*.aar'):
        with zipfile.ZipFile(aar) as z:
            if 'classes.jar' in z.namelist():
                p=work/('aar%d.jar'%len(jars));p.write_bytes(z.read('classes.jar'));jars.append(p)
    pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>')
    (work/'pom.xml').write_text(pom)
    subprocess.check_call([mvn,'-q','test'],cwd=work)
    for report in (work/'target/surefire-reports').glob('*.txt'): print(report.read_text())
