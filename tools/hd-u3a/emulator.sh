#!/usr/bin/env bash
set -euo pipefail
./gradlew --stop
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
test -c /dev/kvm
sudo chown "$(id -un)" /dev/kvm
# Ubuntu 26.04 no longer preinstalls the QEMU audio and display runtime.
sudo apt-get update -qq
sudo apt-get install -y --no-install-recommends libpulse0 libasound2t64 libx11-xcb1 libxkbcommon0 libxcomposite1 libxcursor1 libxi6 libxtst6 libxrandr2 libgl1 libegl1
image='system-images;android-35;google_apis;x86_64'
sdkmanager --install platform-tools emulator "$image"
emulator -no-window -version
emulator -accel-check
export ANDROID_AVD_HOME="$RUNNER_TEMP/u3-avds"
mkdir -p "$ANDROID_AVD_HOME"
avd="$ANDROID_AVD_HOME/hd_u3a.avd"
echo no | avdmanager create avd -n hd_u3a -k "$image" --device pixel_6 --path "$avd"
config="$avd/config.ini"
test -f "$config"
avdmanager list avd
emulator -list-avds | grep -Fx hd_u3a
sed -i -e '/^vm.heapSize/d' -e '/^disk.dataPartition.size/d' "$config"
printf 'vm.heapSize=1024\ndisk.dataPartition.size=8192M\n' >>"$config"
adb start-server
emulator -avd hd_u3a -no-window -no-snapshot -wipe-data -noaudio -no-boot-anim \
  -gpu swiftshader -memory 4096 -cores 2 -accel on -camera-back none -camera-front none \
  >"$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'adb emu kill >/dev/null 2>&1 || true; tail -25 "$RUNNER_TEMP/emulator.log"' EXIT
for i in {1..120}; do
  kill -0 "$pid"
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 2
done
test "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1
for key in ro.build.version.sdk ro.product.cpu.abi ro.hardware dalvik.vm.heapgrowthlimit; do
  echo "$key=$(adb shell getprop "$key")"
done
adb shell df -h /data
adb shell cmd connectivity airplane-mode enable
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm list instrumentation
runner=me.rerere.rikkahub.huadeng.debug.test/androidx.test.runner.AndroidJUnitRunner
failed=0
# Only rerun changed suites on the diagnostic follow-up. Keep the full matrix available.
suites=(repository.HistoryIntegrityRoomTest sync.DatabaseBackupTest sync.BackupManagerTest
  db.migrations.Migration_11_12_Test db.migrations.Migration_30_31_Test
  repository.U3IntegrationTest repository.U3PerformanceTest)
if [[ "${1:-}" == followup ]]; then
  suites=(repository.U3IntegrationTest sync.BackupManagerTest db.migrations.Migration_30_31_Test)
fi
if [[ "${1:-}" == u22 ]]; then
  suites=(repository.HistoryIntegrityRoomTest sync.DatabaseBackupTest sync.BackupManagerTest repository.U3IntegrationTest)
fi
if [[ "${1:-}" == u23 ]]; then
  suites=(repository.HistoryIntegrityRoomTest sync.DatabaseBackupTest sync.BackupManagerTest repository.U3IntegrationTest repository.U3PerformanceTest)
fi
if [[ "${1:-}" == window ]]; then suites=(repository.U3IntegrationTest); fi
if [[ "${1:-}" == f06 ]]; then suites=(repository.F06AndroidTest repository.HistoryIntegrityRoomTest repository.U3IntegrationTest); fi
for suite in "${suites[@]}"; do
  echo "=== $suite ==="
  adb logcat -c
  log="$RUNNER_TEMP/$suite.log"
  adb logcat -v brief -s HD-U3A:I AndroidRuntime:E libc:F > "$log.events" &
  recorder=$!
  if ! timeout 1150 adb shell am instrument -w -r -e u3a fresh-avd -e class "me.rerere.rikkahub.data.$suite" "$runner" | tee "$log"; then
    failed=1
  fi
  kill "$recorder" || true
  wait "$recorder" || true
  cat "$log.events"
  if ! grep -Eq 'OK \([1-9][0-9]* tests?\)' "$log" || grep -Eq 'INSTRUMENTATION_FAILED|FAILURES!!!|Process crashed|INSTRUMENTATION_STATUS_CODE: -' "$log"; then
    failed=1
  fi
done
exit "$failed"
