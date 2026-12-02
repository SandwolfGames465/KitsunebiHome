#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
javac -source 8 -target 8 -d "$work" src-temp/com/android/cts/kitsunebihome/PerformanceIntervals.java src-temp/com/android/cts/kitsunebihome/PerformanceProcess.java tests/performance_report/PerformancePureTest.java
cc -std=c11 -D_GNU_SOURCE -Wall -Wextra -Werror -pthread tests/performance_report/native_diagnostics.c -o "$work/native-diagnostics"
"$work/native-diagnostics"
java -cp "$work" com.android.cts.kitsunebihome.PerformancePureTest
javac -source 8 -target 8 -d "$work" src/com/android/cts/kitsunebihome/VlcLogRedaction.java src/com/android/cts/kitsunebihome/VlcLogSpool.java tests/performance_report/VlcFullLogTest.java
java -cp "$work" com.android.cts.kitsunebihome.VlcFullLogTest "$work"
python3 tests/performance_report/contracts.py
