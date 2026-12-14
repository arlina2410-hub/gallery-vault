#!/usr/bin/env bash
# Reproducible TDLib Android build. All inputs come from third_party/tdlib.pin.
# Run from WSL2/Linux (Windows: wsl -d Ubuntu -- bash tools/build-tdlib.sh).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PIN="$ROOT/third_party/tdlib.pin"
OUT="$ROOT/third_party/tdlib"

if [[ ! -f "$PIN" ]]; then
  echo "ERROR: $PIN is missing." >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
source "$PIN"
set +a

: "${TDLIB_REPO:?TDLIB_REPO missing in $PIN}"
: "${TDLIB_COMMIT:?TDLIB_COMMIT missing in $PIN}"
: "${NDK_VERSION:?NDK_VERSION missing in $PIN}"
: "${OPENSSL_VERSION:?OPENSSL_VERSION missing in $PIN}"
: "${ANDROID_API_LEVEL:?ANDROID_API_LEVEL missing in $PIN}"
: "${ABIS:?ABIS missing in $PIN}"

BUILD_ROOT="${TDLIB_BUILD_ROOT:-$HOME/build/galleryvault-tdlib}"
TD_SRC="$BUILD_ROOT/td"
SDK="$BUILD_ROOT/android-sdk"
OPENSSL_DIR="$BUILD_ROOT/openssl"

for tool in git cmake ninja gperf php perl java javadoc make; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "ERROR: missing '$tool'. Install it and retry (see example/android/README.md)." >&2
    exit 1
  fi
done

if [[ ! "$TDLIB_COMMIT" =~ ^[0-9a-f]{40}$ ]]; then
  echo "ERROR: TDLIB_COMMIT must be a full 40-character lowercase SHA, got '$TDLIB_COMMIT'." >&2
  exit 1
fi

echo "TDLib $TDLIB_VERSION @ $TDLIB_COMMIT"
echo "NDK $NDK_VERSION, OpenSSL $OPENSSL_VERSION, API $ANDROID_API_LEVEL, ABIs: $ABIS"

if [[ -d "$TD_SRC/.git" ]]; then
  git -C "$TD_SRC" fetch --quiet origin
else
  mkdir -p "$BUILD_ROOT"
  git clone --quiet "$TDLIB_REPO" "$TD_SRC"
fi
git -C "$TD_SRC" checkout --quiet --force "$TDLIB_COMMIT"

ACTUAL="$(git -C "$TD_SRC" rev-parse HEAD)"
if [[ "$ACTUAL" != "$TDLIB_COMMIT" ]]; then
  echo "ERROR: TDLib checkout is $ACTUAL, expected $TDLIB_COMMIT." >&2
  exit 1
fi

cd "$TD_SRC/example/android"
# example/android/CMakeLists.txt hardcodes -flto -Oz. BUILD_FLAGS=...LTO=OFF
# removes it so the build fits low-RAM hosts (the tree is reset by checkout next run).
if [[ "$BUILD_FLAGS" == *"-DTD_ENABLE_LTO=OFF"* ]]; then
  sed -i 's|string(APPEND CMAKE_CXX_FLAGS_RELWITHDEBINFO " -flto -Oz")|# -flto -Oz removed: TD_ENABLE_LTO=OFF|' CMakeLists.txt
fi
# NDK r28 still links armeabi-v7a LOAD segments at 4 KB by default.
# Make the packaged JNI library use 16 KB pages so the alignment check passes.
if ! grep -Fq 'target_link_options(tdjni PRIVATE "-Wl,-z,max-page-size=16384")' CMakeLists.txt; then
  if ! grep -Fq '  add_library(tdjni SHARED "${TD_DIR}/example/java/td_jni.cpp")' CMakeLists.txt; then
    echo "ERROR: could not find the TDLib JNI target in example/android/CMakeLists.txt." >&2
    exit 1
  fi
  sed -i '/^  add_library(tdjni SHARED "${TD_DIR}\/example\/java\/td_jni.cpp")$/a\
  if(ANDROID_ABI STREQUAL "armeabi-v7a")\
    target_link_options(tdjni PRIVATE "-Wl,-z,max-page-size=16384")\
  endif()' CMakeLists.txt
fi
export CMAKE_BUILD_PARALLEL_LEVEL="${CMAKE_BUILD_PARALLEL_LEVEL:-2}"

if [[ ! -x "$SDK/ndk/$NDK_VERSION/ndk-build" ]]; then
  echo "==> Installing Android SDK + NDK $NDK_VERSION into $SDK"
  rm -rf "$SDK"
  ./fetch-sdk.sh "$SDK" "$NDK_VERSION"
fi

if [[ ! -d "$OPENSSL_DIR/arm64-v8a" ]]; then
  echo "==> Building OpenSSL $OPENSSL_VERSION into $OPENSSL_DIR"
  rm -rf "$OPENSSL_DIR"
  ./build-openssl.sh "$SDK" "$NDK_VERSION" "$OPENSSL_DIR" "$OPENSSL_VERSION"
fi

echo "==> Building TDLib (Java interface)"
./build-tdlib.sh "$SDK" "$NDK_VERSION" "$OPENSSL_DIR" c++_static Java "$ANDROID_API_LEVEL" "$ABIS"

rm -rf "$OUT"
mkdir -p "$OUT/libs" "$OUT/java" "$ROOT/docs/tdlib"
for abi in $ABIS; do
  src="$TD_SRC/example/android/tdlib/libs/$abi/libtdjni.so"
  if [[ ! -f "$src" ]]; then
    echo "ERROR: build did not produce $src" >&2
    exit 1
  fi
  mkdir -p "$OUT/libs/$abi"
  cp "$src" "$OUT/libs/$abi/libtdjni.so"
done
cp -R "$TD_SRC/example/android/tdlib/java/." "$OUT/java/"
for java_file in Client.java TdApi.java; do
  if [[ ! -f "$OUT/java/org/drinkless/tdlib/$java_file" ]]; then
    echo "ERROR: missing generated $java_file in $OUT/java" >&2
    exit 1
  fi
done
cp "$TD_SRC/td/generate/scheme/td_api.tl" "$ROOT/docs/tdlib/td_api.tl"

{
  echo "TDLIB_COMMIT=$TDLIB_COMMIT"
  echo "TDLIB_VERSION=$TDLIB_VERSION"
  echo "NDK_VERSION=$NDK_VERSION"
  echo "OPENSSL_VERSION=$OPENSSL_VERSION"
  echo "ANDROID_API_LEVEL=$ANDROID_API_LEVEL"
  echo "ABIS=$ABIS"
  echo "BUILD_FLAGS=$BUILD_FLAGS"
  echo "BUILD_DATE_UTC=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
} > "$OUT/.build-info"
cp "$OUT/.build-info" "$OUT/.commit"

export ANDROID_NDK_ROOT="$SDK/ndk/$NDK_VERSION"
echo "==> Checking 16 KB LOAD alignment"
"$ROOT/tools/check-16kb.sh"

echo "Done: $OUT"
