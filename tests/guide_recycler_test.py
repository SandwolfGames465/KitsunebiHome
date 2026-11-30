"""Recycled guide and stable channel runtime tests against all production sources on API 28/34.
HOME_TEST_REV selects an immutable historical production tree for RED verification.
Does not build an APK or publish files. Uses the existing generated R classes.
"""
import os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
with tempfile.TemporaryDirectory(prefix='real-home-recycler-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    revision=os.environ.get('HOME_TEST_REV')
    for src in (repo/'src').rglob('*.java'):
        q=dst/src.relative_to(repo/'src');q.parent.mkdir(parents=True,exist_ok=True)
        if revision:
            q.write_bytes(subprocess.check_output(['git','show',revision+':'+str(src.relative_to(repo))],cwd=repo))
        else: shutil.copy(src,q)
    for n in ['GuideRecyclerTest.java', 'GuideDiskProcessTest.java', 'StorageManagerShadow.java']: shutil.copy(fixture/n,pkg)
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
    subprocess.check_call([mvn,'-q','test','-Dtest=GuideRecyclerTest'+('#'+os.environ['GUIDE_TEST_METHODS'] if os.environ.get('GUIDE_TEST_METHODS') else ''),'-DfailIfNoTests=false']+(['-Dhome.expectMissingKtx=true'] if os.environ.get('HOME_TEST_OMIT_KTX') else [])+(['-Dhome.historical=true'] if revision else []),cwd=work)
    for report in (work/'target/surefire-reports').glob('*.txt'): print(report.read_text())

    if not os.environ.get("GUIDE_TEST_METHODS"):
      with tempfile.TemporaryDirectory(prefix="guide-cross-process-") as disk:
        for mode in ("write","read"):
            subprocess.check_call([mvn,"-q","test","-Dtest=GuideDiskProcessTest","-Dguide.disk.dir="+disk,"-Dguide.disk.mode="+mode],cwd=work)
      print("actual separate JVM writer/read channel persistence PASS")
