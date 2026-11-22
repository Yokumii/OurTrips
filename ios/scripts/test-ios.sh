#!/bin/bash
set -euo pipefail

skip_build=0
keep_simulator=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-build)
      skip_build=1
      shift
      ;;
    --keep-simulator)
      keep_simulator=1
      shift
      ;;
    --help)
      echo 'Usage: bash ios/scripts/test-ios.sh [--skip-build] [--keep-simulator] [xcodebuild test filters]'
      echo 'IOS_BUILD_JOBS defaults to 2; IOS_TEST_DEVICE_ID optionally selects a simulator.'
      echo '--keep-simulator leaves a simulator started by this script running for the next invocation.'
      exit 0
      ;;
    *) break ;;
  esac
done

ios_dir="$(cd "$(dirname "$0")/.." && pwd)"
derived_data="$ios_dir/DerivedData/UITests"
jobs="${IOS_BUILD_JOBS:-2}"
if [[ ! "$jobs" =~ ^[1-9][0-9]*$ ]]; then
  echo 'error: IOS_BUILD_JOBS must be a positive integer.' >&2
  exit 1
fi

mkdir -p "$derived_data" "$ios_dir/build"
lock="$derived_data/test.lock"
if ! mkdir "$lock"; then
  echo "error: Another test run is using $derived_data. If it was forcibly killed, remove $lock before retrying." >&2
  exit 1
fi

started_simulator=0
simulator_id=''
cleanup() {
  local status=$?
  trap - EXIT
  if [[ "$started_simulator" == 1 && "$keep_simulator" == 0 ]]; then
    if ! xcrun simctl shutdown "$simulator_id"; then
      echo "error: Could not shut down test simulator $simulator_id." >&2
      if [[ "$status" == 0 ]]; then status=1; fi
    fi
  elif [[ "$started_simulator" == 1 ]]; then
    echo "Simulator kept running. When finished: xcrun simctl shutdown $simulator_id"
  fi
  if ! rmdir "$lock"; then
    if [[ "$status" == 0 ]]; then status=1; fi
  fi
  exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

device_info="$(xcrun simctl list devices available --json | python3 -c '
import json, os, sys
requested = os.environ.get("IOS_TEST_DEVICE_ID")
devices = [d for runtime, items in json.load(sys.stdin)["devices"].items()
           if ".iOS-" in runtime for d in items if d.get("isAvailable")]
if requested:
    devices = [d for d in devices if d["udid"] == requested]
else:
    devices = [d for d in devices if d["name"].startswith("iPhone")]
    # Reuse a running device, otherwise prefer one that has already been used.
    devices.sort(key=lambda d: d.get("lastUsedAt", ""), reverse=True)
    devices.sort(key=lambda d: d["state"] != "Booted")
if not devices:
    sys.exit("error: No matching iOS simulator. Install an iOS runtime or set IOS_TEST_DEVICE_ID.")
device = devices[0]
print(device["udid"] + "\t" + device["state"])
')"
IFS=$'\t' read -r simulator_id initial_state <<< "$device_info"

common=(
  -project "$ios_dir/OurTrips.xcodeproj"
  -scheme OurTrips
  -configuration Debug
  -derivedDataPath "$derived_data"
  -onlyUsePackageVersionsFromResolvedFile
)

if [[ "$skip_build" == 0 ]]; then
  # Compile before booting the simulator, keeping compiler and runtime peaks apart.
  xcodebuild build-for-testing -quiet "${common[@]}" \
    -destination 'generic/platform=iOS Simulator' \
    -jobs "$jobs" \
    ARCHS="$(uname -m)" \
    OURTRIPS_SWIFT_JOBS="$jobs" \
    COMPILER_INDEX_STORE_ENABLE=NO \
    CODE_SIGNING_ALLOWED=NO
fi

if [[ "$initial_state" == Shutdown ]]; then
  xcrun simctl boot "$simulator_id"
  started_simulator=1
fi
xcrun simctl bootstatus "$simulator_id" -b

result_bundle="$ios_dir/build/UITests-$(date +%Y%m%d-%H%M%S)-$$.xcresult"
echo "Running tests on $simulator_id; results: $result_bundle"
xcodebuild test-without-building -quiet "${common[@]}" \
  -destination "platform=iOS Simulator,id=$simulator_id" \
  -parallel-testing-enabled NO \
  -maximum-concurrent-test-simulator-destinations 1 \
  -resultBundlePath "$result_bundle" \
  "$@"
