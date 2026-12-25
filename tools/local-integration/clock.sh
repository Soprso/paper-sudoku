#!/usr/bin/env bash
set -euo pipefail

# Operator-only, local clock advancement. This script never contacts Firebase.
# Usage: clock.sh <state-file> <Saturday YYYY-MM-DD> <registration|competition|validation|publication>

state=${1:?state file required}
event=${2:?Saturday event date required}
phase=${3:?phase required}

case "$phase" in
  registration|competition|validation|publication) ;;
  *) echo "invalid phase: $phase" >&2; exit 2 ;;
esac

python3 - "$state" "$event" "$phase" <<'PY'
import datetime as dt
import os
import sys
import tempfile
from zoneinfo import ZoneInfo

path, event, phase = sys.argv[1:]
day = dt.date.fromisoformat(event)
if day.weekday() != 5:
    raise SystemExit("event date must be a Saturday")
india = ZoneInfo("Asia/Kolkata")
times = {
    "registration": dt.datetime.combine(day - dt.timedelta(days=5), dt.time(8), india),
    "competition": dt.datetime.combine(day, dt.time(8), india),
    "validation": dt.datetime.combine(day, dt.time(22), india),
    "publication": dt.datetime.combine(day + dt.timedelta(days=2), dt.time(8), india),
}
target = int(times[phase].timestamp() * 1000)
now = int(dt.datetime.now(dt.timezone.utc).timestamp() * 1000)

try:
    with open(path, encoding="ascii") as source:
        values = [int(line.strip()) for line in source if line.strip()]
    if len(values) != 3:
        raise ValueError
    old_target, old_written, floor = values
    current = max(old_target, old_target + max(0, now - old_written))
    floor = max(floor, current)
except FileNotFoundError:
    old_target = floor = -2**63
except (ValueError, OSError):
    raise SystemExit("invalid clock state file")

if target < floor:
    raise SystemExit(f"refusing backward clock movement: target={target} floor={floor}")

directory = os.path.dirname(os.path.abspath(path)) or "."
fd, temporary = tempfile.mkstemp(prefix=".clock-", dir=directory, text=True)
try:
    with os.fdopen(fd, "w", encoding="ascii") as output:
        output.write(f"{target}\n{now}\n{target}\n")
        output.flush()
        os.fsync(output.fileno())
    os.replace(temporary, path)
finally:
    if os.path.exists(temporary):
        os.unlink(temporary)
print(f"clock advanced to {phase}: {target}")
PY
