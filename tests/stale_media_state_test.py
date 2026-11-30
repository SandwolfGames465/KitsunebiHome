"""Offline full-production-copy Robolectric API28 stale-media regression.
Uses existing Maven/Robolectric caches and generated out/gen R.java files only.
STALE_MEDIA_REPO selects the checkout; STALE_MEDIA_STAGE selects an overlay
(defaults to this script's parent checkout). Does not modify production sources.
"""
import os
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

repo = Path(os.environ.get("STALE_MEDIA_REPO", str(Path(__file__).resolve().parents[1])))
stage = Path(os.environ.get("STALE_MEDIA_STAGE", str(repo)))
fixture = repo / "tests/fixtures/real_home_recycler"
mvn = os.environ.get("MAVEN", shutil.which("mvn") or "/home/kit/.cache/apache-maven-3.9.9/bin/mvn")
m2 = Path(os.environ.get("MAVEN_REPO_LOCAL", str(Path.home() / ".m2/repository")))

with tempfile.TemporaryDirectory(prefix="stale-media-") as tmp:
    work = Path(tmp)
    dst = work / "src/test/java"
    pkg = dst / "com/android/cts/kitsunebihome"
    pkg.mkdir(parents=True)
    for src in (repo / "src").rglob("*.java"):
        target = dst / src.relative_to(repo / "src")
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(src, target)
    shutil.copy(stage / "src/com/android/cts/kitsunebihome/MediaPage.java", pkg / "MediaPage.java")
    shutil.copy(stage / "tests/fixtures/real_home_recycler/StaleMediaStateTest.java", pkg)
    for src in (repo / "out/gen").rglob("R.java"):
        target = dst / src.relative_to(repo / "out/gen")
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(src, target)
    jars = [repo / "sdk/android-36/android.jar", repo / "libs/classes.jar"]
    jars += list((repo / "libs/androidx").glob("x/*/classes.jar"))
    jars += list((repo / "libs/androidx/jar").glob("*.jar"))
    for aar in (m2 / "androidx/test").rglob("*.aar"):
        with zipfile.ZipFile(aar) as archive:
            if "classes.jar" in archive.namelist():
                path = work / ("aar%d.jar" % len(jars))
                path.write_bytes(archive.read("classes.jar"))
                jars.append(path)
    dependencies = "".join(
        '<dependency><groupId>local</groupId><artifactId>jar%d</artifactId>'
        '<version>1</version><scope>system</scope><systemPath>%s</systemPath></dependency>'
        % (i, path) for i, path in enumerate(jars)
    )
    pom = (fixture / "pom.xml").read_text().replace("</dependencies>", dependencies + "</dependencies>")
    (work / "pom.xml").write_text(pom)
    sdk = work / "offline-sdk"
    sdk.mkdir()
    for path in (m2 / "org/robolectric").glob("android-all*/*/*.jar"):
        (sdk / path.name).symlink_to(path.resolve())
    subprocess.check_call([
        mvn, "-o", "-q", "test", "-Dtest=StaleMediaStateTest", "-DfailIfNoTests=true",
        "-Dmaven.repo.local=" + str(m2), "-Drobolectric.offline=true",
        "-Drobolectric.dependency.dir=" + str(sdk),
    ], cwd=work)
    for report in (work / "target/surefire-reports").glob("*.txt"):
        print(report.read_text())
