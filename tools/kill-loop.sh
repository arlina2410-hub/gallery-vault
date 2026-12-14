#!/usr/bin/env bash
# Live T0-4 / T0-5 kill loop (PRD §12, §13).
#
# Prerequisites: H-1/H-2/H-5/H-6 (credentials, test-DC account, device, TDLib outputs) and the
# debug build installed. Startup recovery must be wired (it is, in GalleryVaultApp).
#
# Default mode: 10 iterations killing the process at AFTER_TD_SEND_BEFORE_DB_COMMIT.
# --all-faults: cycles every fault point from PRD §12 once.
#
# The script cannot enqueue media by itself, so it installs the fault first and then asks you to
# enqueue one item in the open harness. Run it from a normal desktop shell with adb on PATH.
#
# Usage: tools/kill-loop.sh [--all-faults] [--yes] [--serial <adb-serial>]
set -euo pipefail

APP_ID=com.example.gallerypoc
FAULT_ACTION=com.example.gallerypoc.DEBUG_FAULT
DUMP_ACTION=com.example.gallerypoc.DEBUG_DUMP_STATE
DUMP_PATH=files/debug/state-dump.json
ADB=(adb)
ALL_FAULTS=0
ASSUME_YES=0

DEFAULT_POINT=AFTER_TD_SEND_BEFORE_DB_COMMIT
FAULT_POINTS=(
    AFTER_STAGING_BEFORE_BEGIN_UPLOAD
    AFTER_BEGIN_UPLOAD_BEFORE_SEND
    AFTER_TD_SEND_BEFORE_DB_COMMIT
    BEFORE_ACK_COMMIT
    DURING_DOWNLOAD
    DURING_RESTORE_INSERT
)

while [[ $# -gt 0 ]]; do
    case "$1" in
        --all-faults)
            ALL_FAULTS=1
            shift
            ;;
        --yes)
            ASSUME_YES=1
            shift
            ;;
        --serial)
            ADB=(adb -s "${2:?missing serial}")
            shift 2
            ;;
        *)
            echo "unknown argument: $1" >&2
            exit 2
            ;;
    esac
done

fail() {
    echo "FAIL: $*" >&2
    exit 1
}

command -v python3 >/dev/null || fail "python3 is required to parse the state dump"

app_pid() {
    "${ADB[@]}" shell pidof "${APP_ID}" 2>/dev/null | tr -d '\r' || true
}

wait_for_death() {
    local fault="$1"
    local deadline=$((SECONDS + ${2:-180}))
    while [[ -n "$(app_pid)" ]]; do
        if ((SECONDS >= deadline)); then
            fail "process did not die at ${fault}. Was an upload/download in flight?"
        fi
        sleep 1
    done
}

wait_until_booted() {
    local deadline=$((SECONDS + 60))
    while [[ -z "$(app_pid)" ]]; do
        if ((SECONDS >= deadline)); then
            fail "app did not start"
        fi
        sleep 1
    done
}

# Runs startup recovery via the debug dump and returns the JSON. Retries until recovery settled.
read_state_dump() {
    local deadline=$((SECONDS + ${1:-180}))
    local dump=""
    "${ADB[@]}" shell run-as "${APP_ID}" rm -f "${DUMP_PATH}" >/dev/null 2>&1 || true
    while ((SECONDS < deadline)); do
        "${ADB[@]}" shell am broadcast -a "${DUMP_ACTION}" >/dev/null 2>&1 || true
        sleep 3
        dump=$("${ADB[@]}" exec-out run-as "${APP_ID}" cat "${DUMP_PATH}" 2>/dev/null | tr -d '\r' || true)
        if [[ -n "${dump}" ]]; then
            printf '%s' "${dump}"
            return 0
        fi
        sleep 2
    done
    fail "no state dump at ${DUMP_PATH}; is this a debug build?"
}

assert_state() {
    local dump="$1"
    printf '%s' "${dump}" | python3 -c '
import json
import sys

try:
    data = json.load(sys.stdin)
except json.JSONDecodeError as error:
    sys.exit(f"FAIL: state dump is not JSON: {error}")

records = data.get("records") or []
lost = data.get("lost_record_ids") or []
duplicates = data.get("duplicates") or {}
counts = data.get("remote_counts") or {}

if not data.get("account_ready"):
    sys.exit("FAIL: Telegram account is not ready; sign in on the test DC first")
if not records:
    sys.exit("FAIL: no queue records; enqueue at least one item before the loop")

problems = []
for sha, count in duplicates.items():
    problems.append(f"duplicate remote messages for {sha[:12]}…: {count}")
for record in records:
    state = record.get("state")
    sha = record.get("sha256") or ""
    if state in ("BACKED_UP", "INTEGRITY_VERIFIED"):
        seen = counts.get(sha, 0)
        if seen != 1:
            problems.append(
                f"record {record.get('record_id')} ({sha[:12]}…) is {state} but has {seen} remote message(s)"
            )
if lost:
    problems.append(f"records not backed up after recovery: {lost}")
if problems:
    sys.exit("FAIL: " + "; ".join(problems))

print(
    f"OK: {len(records)} record(s), one remote message per SHA-256, "
    f"{len(counts)} distinct SHA-256 in the destination"
)
'
}

run_iteration() {
    local fault="$1"
    local label="$2"
    echo
    echo "==> ${label}: ${fault}"

    "${ADB[@]}" shell am force-stop "${APP_ID}"
    # The broadcast starts the debug process and installs the rule before any upload runs.
    "${ADB[@]}" shell am broadcast -a "${FAULT_ACTION}" --es fault "${fault}" >/dev/null
    "${ADB[@]}" shell am start -n "${APP_ID}/.MainActivity" >/dev/null
    wait_until_booted

    if ((ASSUME_YES == 0)); then
        read -r -p "Enqueue one item in the harness and let it reach the fault. Press Enter after the process dies (or wait here)... " _
    fi

    wait_for_death "${fault}" 180
    echo "    process died; relaunching for startup recovery"
    "${ADB[@]}" shell am start -n "${APP_ID}/.MainActivity" >/dev/null
    wait_until_booted
    sleep 5

    local dump
    dump=$(read_state_dump 180)
    assert_state "${dump}"
}

echo "Kill loop for ${APP_ID}"
echo "This needs a debug build, a test-DC session and a media item per iteration."

if ((ALL_FAULTS == 1)); then
    for point in "${FAULT_POINTS[@]}"; do
        run_iteration "${point}:KILL_PROCESS" "fault point ${point}"
    done
    echo
    echo "T0-5 kill loop finished for every fault point."
else
    for iteration in $(seq 1 10); do
        run_iteration "${DEFAULT_POINT}:KILL_PROCESS" "iteration ${iteration}/10"
    done
    echo
    echo "T0-4 kill loop finished: 10 iterations, 0 duplicates, 0 lost."
fi
