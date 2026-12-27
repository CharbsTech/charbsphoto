#!/bin/bash
set -eu
adb reboot
adb wait-for-device
for i in $(seq 1 36); do
    if adb shell getprop sys.boot_completed | grep -q 1; then break; fi
    sleep 3
done
for i in $(seq 1 19); do
    adb shell cat /proc/uptime
    adb shell dumpsys window windows | grep mCurrentFocus || true
    sleep 5
done
adb logcat -d -v time CharbsPhoto:I ActivityManager:I AndroidRuntime:E '*:S' | grep -E 'CharbsPhoto|photo.charbs|Displayed com.zeasn.frame|FATAL EXCEPTION' | tail -30
