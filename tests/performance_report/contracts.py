from pathlib import Path
import re
src=Path("src/com/android/cts/kitsunebihome"); tmp=Path("src-temp/com/android/cts/kitsunebihome")
report=(tmp/"PerformanceReport.java").read_text()
post=(tmp/"PerformanceReportPost.java").read_text()
joy=(src/"CursorJoystick.java").read_text()
assert 'if (enabled() && awake && hasController()) s.h.postDelayed(watch,250);' in joy
assert 'prefs.unregisterOnSharedPreferenceChangeListener(settings)' in joy
assert 's.unregisterReceiver(screenEvents)' in joy
assert 'if (running) return;' in joy
assert 'if (!running) return;' in joy
assert 'if (!interactive) stop(null);' in report
assert '!screenInteractive' in report
frame=report.split('public void doFrame(long ns)')[1].split('private void schedule')[0]
for forbidden in ('new ', 'save(', 'isInteractive(', 'send(', '.write(', 'requestLayout(', '.sort('):
    assert forbidden not in frame, forbidden
assert 'state.edit().remove("deadline")' in report
assert 'cancelJobs();' in report
assert 'if (periodic && (finalizing || remainingForUpload() <= 0)) break;' in report
assert 'attempt < 2' in report
assert 'getprop' not in report.replace('send a getprop of', '')
for forbidden in ('Build.SERIAL','ANDROID_ID','getDeviceId(', 'getSubscriberId(', 'getInstalledPackages('):
    assert forbidden not in report
assert 'setInstanceFollowRedirects(false)' in post
assert 'https' in post and 'disconnect' in post
for name in ('DataWidgetIp','StatusIp','LiveClock','MainActivity'):
    assert 'VisibleWork.interactive(' in (src/(name+'.java')).read_text()
assert 'PowerManager' not in (tmp/"PerformanceProcess.java").read_text()
assert 'newWakeLock' not in report
print('Privacy, frame hot-path, screen-off and lifecycle contracts passed')
