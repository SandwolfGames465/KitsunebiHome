"""Static staging checks only. No JVM, build, git, network or live-tree writes."""
from pathlib import Path
import ast, re, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
src=root/'src/com/android/cts/kitsunebihome'
checks=0
def require(value, message):
    global checks
    assert value,message
    checks+=1
def read(name): return (src/name).read_text()
for p in root.rglob('*.java'):
    if 'baseline' in p.parts or 'baseline-pre-fourmode' in p.parts: continue
    text=p.read_text()
    require(not re.search(r'^(<<<<<<<|=======|>>>>>>>)',text,re.M),str(p)+' conflict')
    require(text.startswith('package com.android.cts.kitsunebihome;'),str(p)+' package')
for p in (root/'tests').glob('*.py'): ast.parse(p.read_text())
manifest=ET.parse(root/'AndroidManifest.xml')
ns='{http://schemas.android.com/apk/res/android}'
providers=manifest.findall('./application/provider')
require(any(x.get(ns+'name')=='.UpdaterAvailabilityProvider' and x.get(ns+'exported')=='false' for x in providers),'private signal provider')
jobs=manifest.findall('./application/service')
require(any(x.get(ns+'name')=='.UpdaterAvailabilityJob' and x.get(ns+'permission')=='android.permission.BIND_JOB_SERVICE' and x.get(ns+'exported')=='false' for x in jobs),'private constrained JobService')
ET.parse(root/'res/drawable/ic_update_warning.xml')
core=read('UpdaterAvailability.java')
for forbidden in ['sources.download(', 'UpdaterCandidate.verify(', 'new UpdaterInstaller(', 'PackageInstaller', 'setNightlyEnabled(', 'setAutomaticMode(', 'automaticUpdateMode', 'automaticUpdatesAcknowledged', 'nightlyEnabled()']:
    require(forbidden not in core,'availability capability '+forbidden)
for needed in ['UpdaterRunner.PassGate.acquire', 'Thread.currentThread().isInterrupted()', '.read().busy()', 'installed.play', 'Type.DIRECT', 'Boolean.FALSE.equals(available)&&e.updatePending', 'refreshVersion', 'reconcileInstalled', 'releaseOrder', 'e.updatePending']:
    require(needed in core,'core '+needed)
metadata=read('UpdaterMetadata.java')
for needed in ['new UpdaterSources(http,state.budget).github(', 'current.budget=state.budget', 'new UpdaterFdroidSource(http).check(', 'e.approvedPin', 'result.timestamp', 'Math.max(', 'metadataSucceededAt', 'final boolean success=succeeded', '3*60*60*1000L', 'fresh.github.sourceKey']:
    require(needed in metadata,'shared source '+needed)
require('.download(' not in metadata,'metadata cannot fetch candidate bytes')
runner=read('UpdaterRunner.java')
require(runner.count('!manual&&!automaticAllowed(c,store,entry,deps)')==2,'both fresh automatic install guards retained')
require('if(!manual&&!store.nightlyEnabled())break;' in runner,'Off install gate retained')
require('source=UpdaterMetadata.forInstall(' in runner,'shared accepted-source handoff')
require('File download=sources.download(' in runner,'existing separate install pipeline retained')
require('candidate.recheck();' in runner,'exact install recheck retained')
for name in ['UpdaterStore.java','UpdaterController.java','UpdaterSettings.java']:
    require('UpdaterAutomaticPolicy.Mode' in read(name),'four-mode merge '+name)
schedule=read('UpdaterAvailabilitySchedule.java')
for needed in ['NETWORK_TYPE_ANY', '.setPersisted(false)', 'RebootSchedule.next(now,zone,1,0,127']:
    require(needed in schedule,'scheduler '+needed)
for forbidden in ['nightlyEnabled', 'automaticUpdateMode', 'automaticUpdatesAcknowledged', 'setOverrideDeadline', 'newWakeLock', 'setRequiresCharging']:
    require(forbidden not in schedule,'metadata scheduling independent '+forbidden)
badge=read('UpdaterBadge.java')
for forbidden in ['new UpdaterStore', 'getPackageManager(', 'new UpdaterHttp', 'setOnKeyListener', 'setOnTouchListener', 'setFocusable(']:
    require(forbidden not in badge,'UI cache only '+forbidden)
require('getCompoundDrawables' not in core,'core no rendering')
require('if(registered)' in badge and 'ACTIVE.remove(this)' in badge,'observer cleanup')
require('updates available' in badge,'accessibility warning')
require('setCompoundDrawablesRelative' in badge,'in-place entry badge')
require('UpdateWarningDrawable.drawBadge' in read('LauncherControls.java'),'hamburger overlay')
require('UpdaterBadge.bindEntry' in read('GlobalOsd.java'),'rendered control panel entry')
require(not (src/'MainActivity.java').exists(),'no MainActivity/Home edit')
test=(root/'tests/fixtures/real_home_recycler/UpdaterAvailabilityTest.java').read_text()
for needed in ['Mode.values()', 'metadataSucceededAt', 'fdroidUsesPinnedSignedChainAndRealVersionCodeWithoutApk', 'candidate or untrusted URL', 'sourceReplacementDuringRequestRejectsOldObservation', 'countdownReservationDefersAllMetadata', 'networkErrorsNeverClearKnownPending']:
    require(needed in test,'real tests '+needed)
require(test.count('@Test')>=35,'meaningful real production cases')
ui=(root/'tests/fixtures/real_home_recycler/UpdaterAvailabilityUiTest.java').read_text()
for needed in ['NATIVE', 'getPixel', 'renderedControlPanelMarksUpdaterEntryInPlace', 'dispatchKeyEvent', 'performClick', 'updates available']:
    require(needed in ui,'native UI tests '+needed)
print('PASS static-only availability staging contract, %d checks. JVM tests/build NOT run.'%checks)
