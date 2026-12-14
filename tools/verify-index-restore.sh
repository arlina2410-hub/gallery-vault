#!/usr/bin/env bash
# Live T0-7(a)/(b) helper: install, walk the harness, then SHA-256 the restored files.
#
# Prerequisites: H-1/H-2/H-5 (credentials, test-DC account, device) and a debug build.
# The upload engine is a separate Phase 0 step, so uploading media before the wipe is manual.
# Usage: tools/verify-index-restore.sh [--expected-sha <hex>] [--serial <adb-serial>]
set -euo pipefail

APP_ID=com.example.gallerypoc
EXPECTED_SHA=""
ADB=(adb)

while [[ $# -gt 0 ]]; do
    case "$1" in
        --expected-sha)
            EXPECTED_SHA="${2:-}"
            shift 2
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

if [[ -z "${EXPECTED_SHA}" ]]; then
    echo "note: --expected-sha not given; the script only prints the restored digest." >&2
fi

echo "==> Installing the debug build"
./gradlew :app:installDebug

echo "==> Launching the harness"
"${ADB[@]}" shell am force-stop "${APP_ID}"
"${ADB[@]}" shell monkey -p "${APP_ID}" -c android.intent.category.LAUNCHER 1 >/dev/null

cat <<'STEPS'
Manual harness steps (T0-7a):
  1. Sign in on the test DC (H-1/H-2), pick one photo and wait for its upload step to finish.
  2. Tap "Wipe Room only". The queue should become empty while the TDLib session stays Ready.
  3. Tap "Rebuild index" and wait for the "Index: ..." status.
  4. Optional: tap "Load cloud thumbnails" (only thumbnails are downloaded).
  5. Tap "Audit existence": expect every rebuilt record to stay BACKED_UP.
  6. Tap "Download + verify" and wait for "Restore state: COMPLETED".

T0-7b additionally requires: "Wipe everything" (the app exits), relaunch,
sign in again, then repeat steps 3, 5 and 6.
STEPS
read -r -p "Press Enter after the restore state is COMPLETED... " _

echo "==> Listing app-private restored files"
"${ADB[@]}" shell run-as "${APP_ID}" ls -1 files/restored

status=0
matched=0
while IFS= read -r name; do
    [[ -z "${name}" ]] && continue
    target="${TMPDIR:-/tmp}/gallery-vault-restored-${name}"
    "${ADB[@]}" exec-out run-as "${APP_ID}" cat "files/restored/${name}" > "${target}"
    digest=$(sha256sum "${target}" | awk '{print $1}')
    echo "restored ${name}: ${digest}"
    if [[ -n "${EXPECTED_SHA}" && "${digest}" == "${EXPECTED_SHA}" ]]; then
        matched=1
    fi
    rm -f "${target}"
done < <("${ADB[@]}" shell run-as "${APP_ID}" ls -1 files/restored | tr -d '\r')

if [[ -n "${EXPECTED_SHA}" && ${matched} -eq 0 ]]; then
    echo "MISMATCH: no restored file matched ${EXPECTED_SHA}" >&2
    status=1
fi
if [[ -n "${EXPECTED_SHA}" && ${status} -eq 0 ]]; then
    echo "T0-7 digest check passed."
fi
exit ${status}
