"""Production icon DnD tests, real RecyclerView and DynamicAnimation. Run after pinned bootstrap and out/gen creation."""
import os
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

repo = Path(__file__).resolve().parents[1]
fixture = repo / 'tests/fixtures/real_home_recycler'
physics = repo / 'tests/fixtures/icon_physics'
mvn = os.environ.get('MAVEN', shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
with tempfile.TemporaryDirectory(prefix='icon-physics-') as tmp:
    work = Path(tmp)
    dst = work / 'src/test/java'
    for source in (repo/'src', repo/'out/gen'):
        for path in source.rglob('*.java'):
            target = dst/path.relative_to(source)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(path, target)
    package = dst/'com/android/cts/kitsunebihome'
    for path in physics.glob('*.java'):
        shutil.copy(path, package/path.name)
    jars = [Path(os.environ.get('ANDROID_JAR', str(repo/'sdk/android-36/android.jar'))), repo/'libs/classes.jar']
    jars += sorted((repo/'libs/androidx').glob('x/*/classes.jar'))
    jars += sorted((repo/'libs/androidx/jar').glob('*.jar'))
    for filename in ('libs/androidx/x/dynamicanimation-1.1.0/classes.jar', 'libs/androidx/jar/jspecify-1.0.1.jar'):
        if not (repo/filename).is_file():
            raise SystemExit('Missing pinned dependency: ' + filename)
    def write_pom():
        xml = (fixture/'pom.xml').read_text()
        deps = ''.join(
            '<dependency><groupId>local</groupId><artifactId>jar%d</artifactId>'
            '<version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>' % (i, path)
            for i, path in enumerate(jars))
        (work/'pom.xml').write_text(xml.replace('</dependencies>', deps+'</dependencies>'))
    write_pom()
    subprocess.check_call([mvn, '-q', 'dependency:resolve'], cwd=work)
    for aar in sorted((Path.home()/'.m2/repository/androidx/test').rglob('*.aar')):
        with zipfile.ZipFile(aar) as archive:
            if 'classes.jar' in archive.namelist():
                extracted = work/('test-support%d.jar' % len(jars))
                extracted.write_bytes(archive.read('classes.jar'))
                jars.append(extracted)
    write_pom()
    try:
        subprocess.check_call([mvn, '-q', 'test'], cwd=work)
    finally:
        for report in sorted((work/'target/surefire-reports').glob('*.txt')):
            print(report.read_text())
