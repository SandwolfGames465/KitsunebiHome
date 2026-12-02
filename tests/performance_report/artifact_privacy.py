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

# Production gate: no collector, transport, consent or capture code may exist anywhere in the APK.
# DEX string tables hold every class, method and field name, so a byte scan covers references and definitions.
forbidden=[b"PlayerDiagnostics",b"PlayerTelemetryLog",b"SurfaceProbe$",b"observationDeadline",b"observationSnapshot",b"configureObservations",b"nativeDiagnosticsSnapshot",b"nativeDiagnosticsConfigure",b"nativeFullDrain",b"nativeFullEvent",b"PerformanceReport",b"PerformanceProcess",b"PerformanceIntervals",b"VlcFullLogs",b"performance_report_test",
  b"com.android.cts.kitsunebihome.performance",b"send a getprop",b"kitten.space",b"Choreographer$FrameCallback"]
native_forbidden=[b"diag_counts",b"diag_capture",b"diag_formats",b"diag_snapshot",b"PlayerTelemetryLog",b"nativeFullDrain",b"nativeDiagnostics",b"kitten.space",b"full_log",b"vlc_log_queue",b"FULL_VLC",b"full_config"]
if not expected:
    bad=[]
    with zipfile.ZipFile(sys.argv[1]) as apk:
        for entry in apk.infolist():
            data=apk.read(entry); name=entry.filename
            if name.startswith("classes") and name.endswith(".dex"):
                needles=forbidden[:-1]  # platform Choreographer use elsewhere is legitimate; the named collectors are not
            elif name=="AndroidManifest.xml":
                needles=[w.encode("utf-16-le") for w in ("PerformanceReport","performance")]
            elif name.endswith(".so"):
                needles=native_forbidden
            else:
                continue
            bad+=[(name,n) for n in needles if n in data]
    assert not bad,bad
    print("Production artifact contains no telemetry collector/transport/consent/capture code")
