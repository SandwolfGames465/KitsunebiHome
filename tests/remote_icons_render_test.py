"""Real Robolectric (API 21, 28, 34) inflate/render of all 28 ri_* vectors and real RemoteProfiles.drawable.
Resources come from a fresh aapt2 compile+link of res/ + AndroidManifest + assets (no stale out/base.apk).
Native graphics (real pixel rendering) only on API 28 and 34; API 21 checks inflate/bounds/fallback only.
Robolectric, not hardware."""
import os, re, shutil, subprocess, tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
fixture=repo/'tests/fixtures/real_home_recycler'
mvn=os.environ.get('MAVEN',shutil.which('mvn') or '/home/kit/.cache/apache-maven-3.9.9/bin/mvn')
aapt2=str(repo/'tools/aapt2')
tmpl=(fixture/'RemoteIconsTemplate.java').read_text()
def dep(i,p): return '<dependency><groupId>local</groupId><artifactId>jar%d</artifactId><version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'%(i,p)
fail=0
for sdk in (21,28,34):
    with tempfile.TemporaryDirectory(prefix='ri-%d-'%sdk) as tmp:
        work=Path(tmp); dst=work/'src/test/java'; pkg=dst/'com/android/cts/kitsunebihome'; pkg.mkdir(parents=True)
        for s in (repo/'src').rglob('*.java'):
            q=dst/s.relative_to(repo/'src'); q.parent.mkdir(parents=True,exist_ok=True); shutil.copy(s,q)
        for f in (repo/'out/gen').rglob('R.java'):
            q=dst/f.relative_to(repo/'out/gen'); q.parent.mkdir(parents=True,exist_ok=True); shutil.copy(f,q)
        render='true' if sdk>=28 else 'false'
        gfx=',shadows={}' if False else ''
        src=tmpl.replace('RemoteIconsTemplate','RemoteIconsApi%dTest'%sdk).replace('__SDK__',str(sdk)).replace('__RENDER__',render)
        src=src.replace('__GFX__','\n@GraphicsMode(GraphicsMode.Mode.NATIVE)' if sdk>=28 else '')
        (pkg/('RemoteIconsApi%dTest.java'%sdk)).write_text(src)
        res=work/'res.zip'; apk=work/'resapp.apk'
        subprocess.check_call([aapt2,'compile','--dir',str(repo/'res'),'-o',str(res)])
        subprocess.check_call([aapt2,'link','-o',str(apk),'-I',str(repo/'sdk/android-36/android.jar'),'--manifest',str(repo/'AndroidManifest.xml'),'--min-sdk-version','21','--target-sdk-version','36','-A',str(repo/'assets'),str(res)])
        tr=work/'src/test/resources/com/android/tools'; tr.mkdir(parents=True)
        (tr/'test_config.properties').write_text('android_resource_apk=%s\nandroid_merged_assets=%s\nandroid_custom_package=com.android.cts.kitsunebihome\n'%(apk,repo/'assets'))
        jars=[repo/'sdk/android-36/android.jar',repo/'libs/classes.jar']+list((repo/'libs/androidx').glob('x/*/classes.jar'))+list((repo/'libs/androidx/jar').glob('*.jar'))
        import zipfile
        for aar in (Path.home()/'.m2/repository/androidx/test').rglob('*.aar'):
            with zipfile.ZipFile(aar) as z:
                if 'classes.jar' in z.namelist():
                    p=work/('aar%d.jar'%len(jars)); p.write_bytes(z.read('classes.jar')); jars.append(p)
        pom=(fixture/'pom.xml').read_text().replace('</dependencies>',''.join(dep(i,p) for i,p in enumerate(jars))+'</dependencies>')
        (work/'pom.xml').write_text(pom)
        r=subprocess.run([mvn,'-o','-q','test','-Dtest=RemoteIconsApi%dTest'%sdk],cwd=work,capture_output=True,text=True)
        rep=''.join(p.read_text() for p in (work/'target/surefire-reports').glob('*.txt')) if (work/'target/surefire-reports').exists() else r.stdout[-3000:]+r.stderr[-1500:]
        print('API',sdk,'rc',r.returncode); print(rep[:3500])
        fail|=r.returncode
raise SystemExit(fail)
