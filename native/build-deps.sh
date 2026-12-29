#!/usr/bin/env bash
# Builds FreeRDP and OpenSSL for Android as static libraries, into
# native/deps/<abi>. The app links them into libplainrdp.so.
#
#   native/build-deps.sh [abi...]     default: arm64-v8a x86_64
#
# Needs the NDK and CMake from the Android SDK, perl, make and patch.
# ANDROID_HOME defaults to ~/Android/Sdk, JOBS to the number of CPUs.
set -euo pipefail

FREERDP=3.35.1
FREERDP_SHA256=c9d237918f6ddb0823710ecb9e1e4ff3a4ccf6d0125a444dbf4dac7f0f20fbdb
OPENSSL=4.1.1
OPENSSL_SHA256=cb6a1080edd2f71fd0cf785d57df479fe67998aa166151f407cb50e50db8fc62
# Keep these the same as in app/build.gradle.kts.
NDK=30.0.16248370
CMAKE=4.4.5
API=30

here=$(cd "$(dirname "$0")" && pwd)
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
export ANDROID_NDK_ROOT="$sdk/ndk/$NDK"
cmake="$sdk/cmake/$CMAKE/bin"
export PATH="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin:$cmake:$PATH"
jobs=${JOBS:-$(nproc)}
work="$here/.build"

[ -d "$ANDROID_NDK_ROOT" ] || { echo "NDK $NDK isn't installed in $sdk" >&2; exit 1; }
[ -x "$cmake/cmake" ] || { echo "CMake $CMAKE isn't installed in $sdk" >&2; exit 1; }

# fetch <url> <sha256>: downloads into $work once, checked.
fetch() {
    local file="$work/${1##*/}"
    if [ ! -f "$file" ]; then
        curl -fsSL -o "$file.part.$$" "$1"
        mv "$file.part.$$" "$file"
    fi
    echo "$2  $file" | sha256sum -c --quiet
}

build() {
    local abi=$1 target
    case $abi in
        arm64-v8a) target=android-arm64 ;;
        x86_64) target=android-x86_64 ;;
        *) echo "unknown ABI: $abi" >&2; exit 1 ;;
    esac
    local dir="$work/$abi" out="$here/deps/$abi"
    rm -rf "$dir" "$out"
    mkdir -p "$dir" "$out"
    tar xzf "$work/openssl-$OPENSSL.tar.gz" -C "$dir"
    tar xzf "$work/freerdp-$FREERDP.tar.gz" -C "$dir"
    patch -s -p1 -d "$dir/freerdp-$FREERDP" <"$here/freerdp.patch"

    echo "== $abi: OpenSSL $OPENSSL"
    (
        cd "$dir/openssl-$OPENSSL"
        CC=clang ./Configure "$target" no-shared no-tests no-apps no-docs no-engine \
            -U__ANDROID_API__ -D__ANDROID_API__=$API \
            --prefix="$out" --libdir=lib --openssldir=/nonexistent
        make -j"$jobs" build_libs
        make install_dev
    ) >"$dir/openssl.log" 2>&1 || { tail -40 "$dir/openssl.log" >&2; exit 1; }

    echo "== $abi: FreeRDP $FREERDP"
    (
        cmake -S "$dir/freerdp-$FREERDP" -B "$dir/freerdp" -G Ninja \
            --toolchain "$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake" \
            -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-$API \
            -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
            -DCMAKE_INTERPROCEDURAL_OPTIMIZATION=OFF \
            -DCMAKE_INSTALL_PREFIX="$out" -DCMAKE_INSTALL_LIBDIR=lib \
            -DCMAKE_FIND_ROOT_PATH="$out" -DOPENSSL_ROOT_DIR="$out" \
            -DOPENSSL_USE_STATIC_LIBS=ON \
            -DWITH_CLIENT_COMMON=ON -DWITH_CLIENT=OFF -DWITH_CLIENT_SDL=OFF \
            -DWITH_SERVER=OFF -DWITH_SAMPLE=OFF -DWITH_MANPAGES=OFF \
            -DWITH_WINPR_TOOLS=OFF -DBUILD_TESTING=OFF \
            -DWITH_X11=OFF -DWITH_WAYLAND=OFF -DWITH_FUSE=OFF -DWITH_KRB5=OFF \
            -DWITH_PCSC=OFF -DWITH_SMARTCARD_EMULATE=OFF -DWITH_JSON_DISABLED=ON \
            -DWITH_FFMPEG=OFF -DWITH_SWSCALE=OFF -DWITH_OPENH264=OFF \
            -DWITH_MEDIACODEC=ON \
            -DWITH_INTERNAL_RC4=ON -DWITH_INTERNAL_MD4=ON -DWITH_INTERNAL_MD5=ON \
            -DCHANNEL_URBDRC=OFF -DCHANNEL_RDPECAM=OFF -DCHANNEL_PRINTER=OFF \
            -DCHANNEL_SMARTCARD=OFF -DCHANNEL_TSMF=OFF -DCHANNEL_REMDESK=OFF \
            -DWITH_VERBOSE_WINPR_ASSERT=OFF -DCMAKE_VERBOSE_MAKEFILE=OFF
        cmake --build "$dir/freerdp" --parallel "$jobs"
        cmake --install "$dir/freerdp"
        # WinPR has a JNI_OnLoad of its own, which jni.c calls from the app's.
        llvm-objcopy --redefine-sym JNI_OnLoad=winpr_JNI_OnLoad \
            --redefine-sym JNI_OnUnload=winpr_JNI_OnUnload "$out/lib/libwinpr3.a"
    ) >"$dir/freerdp.log" 2>&1 || { grep -nE 'error|Error' "$dir/freerdp.log" | head -20 >&2; tail -40 "$dir/freerdp.log" >&2; exit 1; }
    echo "== $abi: done"
}

mkdir -p "$work"
fetch "https://github.com/openssl/openssl/releases/download/openssl-$OPENSSL/openssl-$OPENSSL.tar.gz" $OPENSSL_SHA256
fetch "https://github.com/FreeRDP/FreeRDP/releases/download/$FREERDP/freerdp-$FREERDP.tar.gz" $FREERDP_SHA256
[ $# -gt 0 ] || set -- arm64-v8a x86_64
for abi in "$@"; do build "$abi"; done
