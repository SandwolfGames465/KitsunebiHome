#!/usr/bin/env python3
"""Real recycled-guide key/viewport/edge/focus tests, replacing obsolete ScrollView doubles."""
import os,runpy
from pathlib import Path
os.environ["GUIDE_TEST_METHODS"]="pageKeysArePairedAndBoundariesRemainReachable+continuousDpadAcrossOldCapsBothWays+recycledBindingClickTimeAxisAndBoundaryPaging+nativeRoutingKeysAndLifecycleGates"
runpy.run_path(str(Path(__file__).with_name("guide_recycler_test.py")),run_name="__main__")
src=Path(__file__).resolve().parents[1]/"src/com/android/cts/kitsunebihome"
routes=(src/"RemoteActions.java").read_text()
assert 'p.go(1)' in routes and 'p.go(-1)' in routes
assert 'p.mp.setTime' in routes and 'guide.page(' in routes
assert '&& p == null && GuidePager.current() != null' in routes
assert 'if (GuidePager.dispatch(e)) return true;' in (src/"MainActivity.java").read_text()
assert 'new GuidePager(a, a.dp(64) + 2)' in (src/"LiveGuide.java").read_text()
print("Native and learned/service routes verified; player zap/transport routes preserved")
