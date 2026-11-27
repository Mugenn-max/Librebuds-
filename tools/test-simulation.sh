#!/usr/bin/env bash
# Run against this script's own Android emulator and an isolated ADB server.
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"
sdk="${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
gradle="${LIBREBUDS_GRADLE:-gradle}"
abi="${LIBREBUDS_EMULATOR_ABI:-x86_64}"
image="system-images;android-35;${LIBREBUDS_EMULATOR_TAG:-default};$abi"
artifacts="${LIBREBUDS_SIM_ARTIFACTS:-$root/app/build/simulation-artifacts}"
adb_port="${LIBREBUDS_ADB_PORT:-5038}"
emulator_port="${LIBREBUDS_EMULATOR_PORT:-5580}"
adb="$sdk/platform-tools/adb"
emulator="$sdk/emulator/emulator"
avdmanager="${LIBREBUDS_AVDMANAGER:-$sdk/cmdline-tools/latest/bin/avdmanager}"
if [[ ! -x "$avdmanager" && -x "$sdk/cmdline-tools/cmdline-tools/bin/avdmanager" ]]; then
    avdmanager="$sdk/cmdline-tools/cmdline-tools/bin/avdmanager"
fi
avd_root="${LIBREBUDS_AVD_ROOT:-${TMPDIR:-/tmp}}"

accel="auto"
if [[ "$(uname -s)" == Linux && ! ( -r /dev/kvm && -w /dev/kvm ) ]]; then
    if [[ "${LIBREBUDS_ALLOW_SOFTWARE_EMULATION:-0}" != 1 ]]; then
        echo "KVM is inaccessible. Run on the host with /dev/kvm access or use the accelerated CI workflow." >&2
        exit 1
    fi
    accel="off"
    export ANDROID_I_WANT_MY_TCG=yes
fi

mkdir -p "$artifacts"
apk="${LIBREBUDS_PREBUILT_APK:-$root/app/build/outputs/apk/simulation/app-simulation.apk}"
if [[ -z "${LIBREBUDS_PREBUILT_APK:-}" ]]; then
    "$gradle" --no-daemon testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation assembleDebug assembleSimulation \
        2>&1 | tee "$artifacts/build.log"
fi
aapt="$sdk/build-tools/34.0.0/aapt"
"$sdk/build-tools/34.0.0/apksigner" verify "$apk"
permissions="$("$aapt" dump permissions "$apk")"
if [[ "$permissions" != "package: org.librebuds.simulation" ]]; then
    echo "Simulation APK has an unexpected package or permission" >&2
    exit 1
fi

mkdir -p "$avd_root"
run_dir="$(mktemp -d "$avd_root/librebuds-avd.XXXXXXXX")"
export ANDROID_AVD_HOME="$run_dir/avd"
export ANDROID_ADB_SERVER_PORT="$adb_port"
export ADB_SERVER_SOCKET="tcp:127.0.0.1:$adb_port"
export ANDROID_SDK_ROOT="$sdk"
unset ANDROID_SERIAL
mkdir -p "$ANDROID_AVD_HOME"

# Avoid sharing an existing ADB server or emulator console.
python3 - "$adb_port" "$emulator_port" <<'PY'
import socket
import sys
for port in [int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[2]) + 1]:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", port))
PY
cleanup() {
    if [[ -n "${emulator_pid:-}" ]]; then
        kill "$emulator_pid" 2>/dev/null || true
        wait "$emulator_pid" 2>/dev/null || true
    fi
    "$adb" -P "$adb_port" kill-server >/dev/null 2>&1 || true
    rm -rf -- "$run_dir"
}
trap cleanup EXIT

printf 'no\n' | "$avdmanager" create avd \
    --name librebuds-isolated --package "$image" --path "$ANDROID_AVD_HOME/librebuds.avd" \
    2>&1 | tee "$artifacts/avd.log"
# Only the simulation APK and temporary UI dumps need writable guest storage.
python3 - "$ANDROID_AVD_HOME/librebuds.avd/config.ini" <<'PYAVD'
from pathlib import Path
import sys
config = Path(sys.argv[1])
settings = [line for line in config.read_text().splitlines()
            if not line.startswith("disk.dataPartition.size=")]
settings.append("disk.dataPartition.size=1536M")
config.write_text("\n".join(settings) + "\n")
PYAVD
"$adb" -P "$adb_port" --one-device librebuds-no-physical-usb start-server
serial="emulator-$emulator_port"
"$emulator" -avd librebuds-isolated -port "$emulator_port" -no-window -no-audio \
    -no-boot-anim -no-snapshot -no-metrics -gpu swiftshader_indirect -accel "$accel" \
    >"$artifacts/emulator.log" 2>&1 &
emulator_pid=$!

boot_timeout="${LIBREBUDS_BOOT_TIMEOUT:-420}"
deadline=$((SECONDS + boot_timeout))
while [[ "$("$adb" -P "$adb_port" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != "1" ]]; do
    if (( SECONDS >= deadline )) || ! kill -0 "$emulator_pid" 2>/dev/null; then
        echo "The isolated emulator did not boot. See $artifacts/emulator.log." >&2
        exit 1
    fi
    sleep 2
done
"$adb" -P "$adb_port" -s "$serial" shell wm size 1080x1920
"$adb" -P "$adb_port" -s "$serial" shell wm density 360
python3 tools/ui_simulation.py --adb "$adb" --adb-port "$adb_port" --serial "$serial" \
    --apk "$apk" --artifacts "$artifacts" 2>&1 | tee "$artifacts/ui.log"
