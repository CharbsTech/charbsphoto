#!/bin/bash
set -eu
.tools/testenv/bin/python tests/fixture.py
PYTHONPATH=build .tools/testenv/bin/python tests/server.py >build/server.log 2>&1 &
server=$!
trap 'kill "$server" || true; adb reverse --remove tcp:1445' EXIT
adb reverse tcp:1445 tcp:1445
adb install -r build/Probe.apk
adb shell am instrument -w photo.charbs.check/photo.charbs.Probe
