#!/usr/bin/env bash
# Fail unless every LOAD segment in each packaged libtdjni.so is 16 KB aligned.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PIN="$ROOT/third_party/tdlib.pin"
LIBS_DIR="${1:-$ROOT/third_party/tdlib/libs}"
MIN_ALIGN=$((16 * 1024))

READELF="${LLVM_READELF:-}"
if [[ -z "$READELF" ]]; then
  if command -v llvm-readelf >/dev/null 2>&1; then
    READELF="$(command -v llvm-readelf)"
  else
    NDK_VERSION=""
    if [[ -f "$PIN" ]]; then
      # shellcheck disable=SC1090
      NDK_VERSION="$(source "$PIN"; printf '%s' "$NDK_VERSION")"
    fi
    for root in \
      "${ANDROID_NDK_ROOT:-}" \
      "${ANDROID_NDK_HOME:-}" \
      "${ANDROID_SDK_ROOT:-}/ndk/${NDK_VERSION}" \
      "${ANDROID_HOME:-}/ndk/${NDK_VERSION}" \
      "$HOME/build/galleryvault-tdlib/android-sdk/ndk/${NDK_VERSION}" \
      "$HOME/Android/Sdk/ndk/${NDK_VERSION}" \
      "/usr/local/lib/android/sdk/ndk/${NDK_VERSION}"; do
      if [[ -n "$root" && -x "$root/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" ]]; then
        READELF="$root/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
        break
      fi
    done
  fi
fi

if [[ -z "$READELF" || ! -x "$READELF" ]]; then
  echo "ERROR: llvm-readelf not found. Set LLVM_READELF or ANDROID_NDK_ROOT/ANDROID_NDK_HOME." >&2
  exit 1
fi

shopt -s nullglob
files=("$LIBS_DIR"/*/libtdjni.so)
if [[ ${#files[@]} -eq 0 ]]; then
  echo "ERROR: no libtdjni.so under $LIBS_DIR. Run tools/build-tdlib.sh first." >&2
  exit 1
fi

failed=0
for file in "${files[@]}"; do
  abi="$(basename "$(dirname "$file")")"
  segments="$("$READELF" -lW "$file" | awk '$1 == "LOAD" { print $NF }')"
  if [[ -z "$segments" ]]; then
    echo "FAIL $abi: no LOAD segments found in $file"
    failed=1
    continue
  fi
  bad=0
  while IFS= read -r align; do
    if [[ ! "$align" =~ ^0x[0-9a-fA-F]+$ ]] || (( align < MIN_ALIGN )); then
      bad=1
      echo "FAIL $abi: LOAD alignment $align < 0x4000 ($file)"
    fi
  done <<< "$segments"
  if [[ $bad -eq 0 ]]; then
    echo "OK   $abi: all LOAD segments aligned >= 0x4000"
  else
    failed=1
  fi
done

if [[ $failed -ne 0 ]]; then
  echo "ERROR: 16 KB alignment check failed. Rebuild with NDK r28+ or add -Wl,-z,max-page-size=16384." >&2
  exit 1
fi
