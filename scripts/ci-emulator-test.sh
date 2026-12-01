#!/usr/bin/env bash
# Chạy instrumented test trên emulator. Khi lỗi, lưu logcat để chẩn đoán.
set -u
chmod +x ./gradlew
mkdir -p app/build/ci-logs

./gradlew connectedDebugAndroidTest --no-daemon --stacktrace
status=$?

if [ "$status" -ne 0 ]; then
  adb logcat -d -v time > app/build/ci-logs/logcat.txt
  grep -E "knmusic|AndroidRuntime|FATAL|ANR|GrantPermission|permissioncontroller|ActivityTaskManager" app/build/ci-logs/logcat.txt | tail -300 || true
fi
exit "$status"
