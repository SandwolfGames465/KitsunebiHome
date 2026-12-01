#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
javac -source 8 -target 8 -d "$work" src/com/android/cts/kitsunebihome/PerformanceIntervals.java src/com/android/cts/kitsunebihome/PerformanceProcess.java tests/performance_report/PerformancePureTest.java
java -cp "$work" com.android.cts.kitsunebihome.PerformancePureTest
python3 tests/performance_report/contracts.py
