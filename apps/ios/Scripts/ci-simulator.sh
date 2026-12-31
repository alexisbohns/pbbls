#!/bin/sh
# Prints the UDID of the simulator the self-hosted runner tests on (#1989), and
# creates it the first time. A simulator of its own, so a run never fights a
# session that is driving "iPhone 17" by hand.
#   sh Scripts/ci-simulator.sh            the simulator named pbbls-ci
#   sh Scripts/ci-simulator.sh some-name  another name
# SIM_DEVICE_TYPE picks the model of a new one (default: iPhone 17); it gets the
# newest runtime the selected Xcode carries.
set -eu
name="${1:-pbbls-ci}"
type="${SIM_DEVICE_TYPE:-iPhone 17}"

udid=$(xcrun simctl list devices available --json | SIM_NAME="$name" python3 -c '
import json, os, sys
runtimes = json.load(sys.stdin)["devices"]
match = [d["udid"] for devices in runtimes.values() for d in devices if d["name"] == os.environ["SIM_NAME"]]
print(match[0] if match else "")
')

if [ -z "$udid" ]; then
  udid=$(xcrun simctl create "$name" "$type")
  echo "Created the simulator $name ($type)." >&2
fi
echo "$udid"
