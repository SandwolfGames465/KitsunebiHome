"""Production icon DnD tests, real RecyclerView and DynamicAnimation. Run after pinned bootstrap and out/gen creation."""
import os
import shutil
import subprocess
import tempfile
import zipfile
import time
import fnmatch
import xml.etree.ElementTree as ET
from pathlib import Path

repo = Path(__file__).resolve().parents[1]
fixture = repo / 'tests/fixtures/real_home_recycler'
physics = repo / 'tests/fixtures/icon_physics'
mvn = os.environ.get('MAVEN', shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
with tempfile.TemporaryDirectory(prefix='icon-physics-') as tmp:
    work = Path(tmp)
    dst = work / 'src/test/java'
    for source in (repo/'src', repo/'src-prod', repo/'out/gen'):
        for path in source.rglob('*.java'):
            target = dst/path.relative_to(source)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(path, target)
    # Compile the real qualified tablet dimensions for resource and native drawing tests.
    # This is a resource-only test archive, not a built/signed application APK.
    aapt = Path(os.environ.get('AAPT2', str(repo/'tools/aapt2')))
    if not aapt.is_file():
        subprocess.check_call(['sh', str(repo/'tools/bootstrap-aapt2.sh')])
    sdk = os.environ.get('ANDROID_JAR', str(repo/'sdk/android-36/android.jar'))
    archive = work/'tablet-res.ap_'
    subprocess.check_call([str(aapt), 'compile', '--dir', str(repo/'res'), '-o', str(work/'tablet-res.zip')])
    subprocess.check_call([str(aapt), 'compile', '--dir', str(repo/'tests/fixtures/icon_density/res'), '-o', str(work/'icon-fixtures.zip')])
    subprocess.check_call([str(aapt), 'link', '-o', str(archive), '-I', sdk, '--auto-add-overlay',
        '--manifest', str(repo/'AndroidManifest.xml'), '--min-sdk-version', '21', '--target-sdk-version', '36',
        '--java', str(dst), '-A', str(repo/'assets'), str(work/'tablet-res.zip'), str(work/'icon-fixtures.zip')])
    test_env = dict(os.environ)
    previews = test_env.get('TABLET_PREVIEW_DIR', str(work/'tablet-previews'))
    test_env['JAVA_TOOL_OPTIONS'] = test_env.get('JAVA_TOOL_OPTIONS', '') + ' -Dtablet.resourceArchive=' + str(archive) + ' -Dtablet.previewDir=' + previews
    test_resources = work/'src/test/resources'
    test_resources.mkdir(parents=True, exist_ok=True)
    (test_resources/'robolectric.properties').write_text('application=com.android.cts.kitsunebihome.TabletTestApplication\n')
    package = dst/'com/android/cts/kitsunebihome'
    telemetry_only = {'VlcFullLogsRobolectricTest.java', 'PerformanceInteractionActivityRobolectricTest.java'}
    has_telemetry = (repo/'src-temp').is_dir() and os.environ.get('PERFORMANCE_REPORT_TEST') == '1'
    column_test = fixture/'IconGridColumnsRobolectricTest.java'
    for path in list(physics.glob('*.java')) + [column_test]:
        if path.name in telemetry_only and not has_telemetry:
            continue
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
    # This workspace is new for every invocation, so reports cannot come from an older run.
    wanted = {q.stem for q in physics.glob('*.java') if '@Test' in q.read_text() and (q.name not in telemetry_only or has_telemetry)}
    wanted.add(column_test.stem)
    if os.environ.get('ONLY_TESTS'):
        patterns = os.environ['ONLY_TESTS'].split(',')
        wanted = {w for w in wanted if any(fnmatch.fnmatchcase(w, p) for p in patterns)}
    if not wanted:
        raise SystemExit('No expected test classes selected')
    started = time.time()
    try:
        subprocess.check_call([mvn] + ([] if os.environ.get('VERBOSE') else ['-q']) + ['test'] + (['-Dtest=' + os.environ['ONLY_TESTS']] if os.environ.get('ONLY_TESTS') else []), cwd=work, env=test_env)
    finally:
        reports_dir = work/'target/surefire-reports'
        for report in sorted(reports_dir.glob('*.txt')):
            print(report.read_text())
        evidence = os.environ.get('TEST_REPORT_DIR')
        if evidence:
            target = Path(evidence)
            target.mkdir(parents=True, exist_ok=False)
            for report in reports_dir.glob('*'):
                if report.is_file(): shutil.copy(report, target/report.name)
        ran = set()
        for report in reports_dir.glob('TEST-*.xml'):
            if report.stat().st_mtime < started:
                raise SystemExit('Stale report: ' + str(report))
            suite = ET.parse(report).getroot()
            name = suite.attrib['name'].rsplit('.', 1)[-1]
            tests = int(suite.attrib['tests'])
            skipped = int(suite.attrib.get('skipped', '0'))
            if tests <= skipped or int(suite.attrib.get('failures', '0')) or int(suite.attrib.get('errors', '0')):
                raise SystemExit('Empty, skipped-only or failing test class: ' + name)
            ran.add(name)
        if wanted - ran:
            raise SystemExit('MISSING XML test reports: ' + ', '.join(sorted(wanted - ran)))
        print('Verified fresh nonempty XML reports for %d expected classes' % len(wanted))
