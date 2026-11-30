"""Aero glass dock: production-source Robolectric on API 21, 28, 31, 34 (real MainActivity, real dock, real cache).
Same harness as dock_columns_activity_test.py. NOT run by its author; parent runs it.
"""
import os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
FILES=['AeroDockRobolectricTest','AeroDockApi21Test','AeroDockApi31Test','AeroDockApi34Test','AeroMathJUnitTest','AeroDecodePinnedTest','AeroDockFailedKeyTest','AeroDockFailedKeyApi21Test','AeroDockFailedKeyApi31Test','AeroDockFailedKeyApi34Test','StorageManagerShadow']
with tempfile.TemporaryDirectory(prefix='aero-dock-') as tmp:
    work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
    for src in (repo/'src').rglob('*.java'):
        q=dst/src.relative_to(repo/'src');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(src,q)
    for n in FILES: shutil.copy(fixture/(n+'.java'),pkg)
    for f in (repo/'out/gen').rglob('R.java'):
        q=dst/f.relative_to(repo/'out/gen');q.parent.mkdir(parents=True,exist_ok=True);shutil.copy(f,q)
    def dep(i,p):
        return '<dependency><groupId>local</groupId><artifactId>jar%d</artifactId><version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'%(i,p)
    jars=[repo/'sdk/android-36/android.jar',repo/'libs/classes.jar']+list((repo/'libs/androidx').glob('x/*/classes.jar'))+list((repo/'libs/androidx/jar').glob('*.jar'))
    pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>')
    resource_zip,resource_apk=work/'resources.zip',work/'resources.apk'
    subprocess.check_call([str(repo/'tools/aapt2'),'compile','--dir',str(repo/'res'),'-o',str(resource_zip)])
    subprocess.check_call([str(repo/'tools/aapt2'),'link','-o',str(resource_apk),'-I',str(repo/'sdk/android-36/android.jar'),'--manifest',str(repo/'AndroidManifest.xml'),'--min-sdk-version','21','--target-sdk-version','36','-A',str(repo/'assets'),str(resource_zip)])
    config=work/'src/test/resources/com/android/tools/test_config.properties';config.parent.mkdir(parents=True)
    config.write_text('android_resource_apk=%s\nandroid_merged_assets=%s\nandroid_custom_package=com.android.cts.kitsunebihome\n'%(resource_apk,repo/'assets'))
    (work/'pom.xml').write_text(pom)
    subprocess.check_call([mvn,'-q','dependency:resolve'],cwd=work)
    for aar in (Path.home()/'.m2/repository/androidx/test').rglob('*.aar'):
        with zipfile.ZipFile(aar) as z:
            if 'classes.jar' in z.namelist():
                p=work/('aar%d.jar'%len(jars));p.write_bytes(z.read('classes.jar'));jars.append(p)
    pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>')
    (work/'pom.xml').write_text(pom)
    subprocess.check_call([mvn,'-q','test','-Dtest=Aero*'],cwd=work)
    reports=list((work/'target/surefire-reports').glob('*.txt'))
    for report in reports: print(report.read_text())
    assert len(reports)>=5, 'expected all four API classes plus math test'
