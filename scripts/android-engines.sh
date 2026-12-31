#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to NDK r29}"
export ANDROID_NDK="$ANDROID_NDK_HOME" ANDROID_NDK_ROOT="$ANDROID_NDK_HOME"
mkdir -p build/engines app/libs app/src/main/jniLibs/arm64-v8a
cd build/engines
checkout() {
  if [ ! -d "$2/.git" ]; then git init -q "$2"; fi
  git -C "$2" fetch --depth 1 "https://github.com/$1/$2.git" "$3"
  git -C "$2" checkout --detach "$3"
  git -C "$2" submodule update --init --recursive
}
checkout neuphonic neutts dfd1c3c88297c190f69ca6b7f7b3431373a211fa
checkout gradium-ai xn-ptts c2d75f79c0febf383d2c371cc0b326510c5c77df
NEUTTS_TELEMETRY_URL='' NEUTTS_TELEMETRY_DEFAULT=0 bash neutts/runtime/scripts/build_android.sh
cp neutts/runtime/dist/android/neutts.aar "$root/app/libs/"
dest="$root/app/src/main/assets/mini-voices"
mkdir -p "$dest"
cp neutts/neutts/voices/* neutts/LICENSE neutts/THIRD_PARTY_NOTICES.md "$dest/"
cp xn-ptts/LICENSE-MIT "$dest/phonon-license.txt"
command -v cargo-ndk >/dev/null || cargo install cargo-ndk --locked
cd xn-ptts
CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C target-cpu=generic -C strip=symbols -C link-arg=-Wl,-z,max-page-size=16384" cargo ndk -t arm64-v8a -o "$root/app/src/main/jniLibs" build --locked --release -p ptts-ffi
cp "$root/build/engines/neutts/runtime/dist/android/libs/arm64-v8a/libneutts.so" "$root/app/src/main/jniLibs/arm64-v8a/"
cd "$root/build/engines"
checkout The-unknown-Shadowman PocketTTS-Android-Engine 90b4bcc9e7eae7cd61a9200955425c61513bc9a9
cd PocketTTS-Android-Engine
bash scripts/prepare_android_native_deps.sh
cmake -S app/src/main/cpp -B build-arm64 -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-24 -DANDROID_STL=c++_static
cmake --build build-arm64 --target pockettts_jni --parallel 2
cp build-arm64/libpockettts_jni.so "$root/app/src/main/jniLibs/arm64-v8a/"
cp THIRD_PARTY_NOTICES.md "$dest/pocket-notices.md"
cp LICENSE "$dest/pocket-license.txt"
