"""Inspect the packaged artifact, not the source, for the temporary endpoint."""
from pathlib import Path
import sys, zipfile
endpoint="https://punctually-lastly-preeminent-armadillo.kitten.space/"
expected=sys.argv[2]=="1"
hits=[]
with zipfile.ZipFile(sys.argv[1]) as apk:
    for entry in apk.infolist():
        data=apk.read(entry)
        if endpoint.encode() in data or endpoint.encode("utf-16-le") in data:
            hits.append(entry.filename)
assert bool(hits)==expected,(expected,hits)
if expected: assert hits==["resources.arsc"],hits
print("Artifact temporary-endpoint presence verified:",expected)
