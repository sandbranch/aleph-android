#!/bin/bash
# Builds the Rust core for Android into app/src/main/jniLibs. Gradle runs it.
#   rust/build-android.sh [abi ...]      all three with none named
# Needs the NDK (ANDROID_HOME) and Rust's Android targets:
#   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
set -euo pipefail
cd "$(dirname "$0")"
api=29
ndk=${ANDROID_NDK_HOME:-$(ls -d "${ANDROID_HOME:?where the Android SDK is}"/ndk/* | sort -V | tail -1)}
bin=$(ls -d "$ndk"/toolchains/llvm/prebuilt/*/bin)
# A distribution's own Rust has no Android targets; rustup's does.
if [ ! -d "$(rustc --print sysroot 2>/dev/null)/lib/rustlib/aarch64-linux-android" ]; then
  for t in "$HOME"/.rustup/toolchains/*/bin; do
    [ -d "$t/../lib/rustlib/aarch64-linux-android" ] && PATH="$t:$PATH"
  done
fi
# Where things lie on the computer that builds stays out of the library.
hide="--remap-path-prefix=${CARGO_HOME:-$HOME/.cargo}=cargo --remap-path-prefix=$(pwd -P)=aleph-phone"
[ $# -gt 0 ] || set -- arm64-v8a armeabi-v7a x86_64
for abi in "$@"; do
  case $abi in
    arm64-v8a) target=aarch64-linux-android; cc=$bin/aarch64-linux-android$api-clang ;;
    armeabi-v7a) target=armv7-linux-androideabi; cc=$bin/armv7a-linux-androideabi$api-clang ;;
    x86_64) target=x86_64-linux-android; cc=$bin/x86_64-linux-android$api-clang ;;
    *) echo "no such abi: $abi" >&2; exit 2 ;;
  esac
  up=$(echo "$target" | tr a-z- A-Z_)
  # 16 KB pages, which newer phones have.
  env "CARGO_TARGET_${up}_LINKER=$cc" "CC_${target//-/_}=$cc" "AR_${target//-/_}=$bin/llvm-ar" \
    "CARGO_TARGET_${up}_RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384 $hide" \
    cargo build --release --locked --lib --target "$target"
  install -D "target/$target/release/libaleph_phone.so" "../app/src/main/jniLibs/$abi/libaleph_phone.so"
done
