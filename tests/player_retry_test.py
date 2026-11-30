
import re,subprocess,sys
from pathlib import Path
r=Path(__file__).resolve().parents[1]/"src/com/android/cts/kitsunebihome"
p=(r/"PlayerActivity.java").read_text(); d=(r/"DebugOverlay.java").read_text()
assert "boolean retryFailed()" in p
assert "if (live && error) { retryFailed(); }" in p
assert "case KeyEvent.KEYCODE_MEDIA_PLAY: if (error) { retryFailed(); }" in p
assert "if (debug) return error && !text.contains(\"Press Play to retry\")" in d
assert "if (error) return \"Unable to play. Press Play to retry.\"" in d
print("player retry source checks pass")
