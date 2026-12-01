"""Run focused tests against the real compiled production classes and Android loopers."""
import os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
repo=Path(__file__).resolve().parents[2]
mvn=os.environ.get("MAVEN",shutil.which("mvn") or "/home/kit/.cache/apache-maven-3.9.9/bin/mvn")
repository=Path(os.environ.get("MAVEN_REPO",str(Path.home()/".m2/repository")))
with tempfile.TemporaryDirectory(prefix="performance-report-tests-") as tmp:
    work=Path(tmp)
    dst=work/"src/test/java/com/android/cts/kitsunebihome"
    dst.mkdir(parents=True)
    shutil.copy(repo/"tests/performance_report/PerformanceReportTest.java",dst)
    shutil.copytree(repo/"out/cls",work/"target/classes")
    jars=[Path(os.environ.get("ANDROID_JAR",str(repo/"sdk/android-36/android.jar"))),repo/"libs/classes.jar"]
    jars+=sorted((repo/"libs/androidx").glob("x/*/classes.jar"))
    jars+=sorted((repo/"libs/androidx/jar").glob("*.jar"))
    template=(repo/"tests/fixtures/real_home_recycler/pom.xml").read_text()
    def pom():
        deps="".join('<dependency><groupId>local</groupId><artifactId>jar%d</artifactId><version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'%(i,p) for i,p in enumerate(jars))
        (work/"pom.xml").write_text(template.replace("</dependencies>",deps+"</dependencies>"))
    pom()
    base=[mvn,"-q","-Dmaven.repo.local="+str(repository)]
    subprocess.check_call(base+["dependency:resolve"],cwd=work)
    for aar in sorted((repository/"androidx/test").rglob("*.aar")):
        with zipfile.ZipFile(aar) as z:
            if "classes.jar" in z.namelist():
                path=work/("support%d.jar"%len(jars))
                path.write_bytes(z.read("classes.jar"));jars.append(path)
    pom()
    try:
        subprocess.check_call(base+["test"],cwd=work)
    finally:
        for f in (work/"target/surefire-reports").glob("*.txt"):print(f.read_text())
