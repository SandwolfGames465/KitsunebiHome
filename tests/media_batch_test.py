"""Production media fixtures, no playback/device access. Parent runs after integration.
MEDIA_BATCH_OVERLAY=/home/kit/media-batch-stage/slice5 tests staged sources over current repo.
"""
import os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/media_batch'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
overlay=Path(os.environ['MEDIA_BATCH_OVERLAY']) if os.environ.get('MEDIA_BATCH_OVERLAY') else None
if overlay: fixture=overlay/'tests/fixtures/media_batch'
with tempfile.TemporaryDirectory(prefix='media-batch-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    for src in (repo/'src').rglob('*.java'):
        q=dst/src.relative_to(repo/'src');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(src,q)
    if overlay:
        for src in (overlay/'src').rglob('*.java'):
            q=dst/src.relative_to(overlay/'src');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(src,q)
    for src in fixture.glob('*.java'): shutil.copy(src,pkg)
    for f in (repo/'out/gen').rglob('R.java'):
        q=dst/f.relative_to(repo/'out/gen');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(f,q)
    def dep(i,p):
        return '<dependency><groupId>local</groupId><artifactId>jar%d</artifactId><version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'%(i,p)
    jars=[repo/'sdk/android-36/android.jar',repo/'libs/classes.jar']+list((repo/'libs/androidx').glob('x/*/classes.jar'))+list((repo/'libs/androidx/jar').glob('*.jar'))
    template=(repo/'tests/fixtures/real_home_recycler/pom.xml').read_text()
    (work/'pom.xml').write_text(template.replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>'))
    subprocess.check_call([mvn,'-q','dependency:resolve'],cwd=work)
    for aar in (Path.home()/'.m2/repository/androidx/test').rglob('*.aar'):
        with zipfile.ZipFile(aar) as z:
            if 'classes.jar' in z.namelist():
                p=work/('aar%d.jar'%len(jars));p.write_bytes(z.read('classes.jar'));jars.append(p)
    (work/'pom.xml').write_text(template.replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>'))
    subprocess.check_call([mvn,'-q','test','-Dtest=MediaBatch*Test','-DfailIfNoTests=false'],cwd=work)
    for report in (work/'target/surefire-reports').glob('*.txt'): print(report.read_text())
