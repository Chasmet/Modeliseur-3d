#!/usr/bin/env bash
set -euo pipefail
abi=${1:-arm64-v8a}
ndk=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}
root="$PWD"
dest="$root/app/src/main/jniLibs/$abi"
mkdir -p "$dest" "$root/app/build/action"
cd "$root/app/build/action"
if [ ! -e src/.git ]; then
  git init -q src
  git -C src remote add origin https://github.com/leejet/stable-diffusion.cpp.git
fi
rev=a2888750bff19666862652574cec0f10e15ec888
git -C src fetch --depth 1 origin "$rev"
git -C src checkout --detach -f "$rev"
git -C src submodule update --init --depth 1 ggml
sed -i '/^add_subdirectory(server)/d' src/examples/CMakeLists.txt
cmake -S src -B "out-$abi" -G Ninja -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
 -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
 -DCMAKE_BUILD_TYPE=MinSizeRel -DCMAKE_CXX_FLAGS_MINSIZEREL="-Os -DNDEBUG -ffunction-sections -fdata-sections" \
 -DCMAKE_EXE_LINKER_FLAGS="-Wl,--gc-sections,-z,max-page-size=16384" -DSD_BUILD_EXAMPLES=ON -DSD_BUILD_PCH=OFF -DSD_OPENSSL=OFF -DSD_WEBP=OFF -DSD_WEBM=OFF -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF -DGGML_BACKEND_DL=OFF -DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_FMA=OFF -DGGML_F16C=OFF -DGGML_CPU_KLEIDIAI=OFF -DGGML_CPU_ARM_ARCH=armv8-a -DBUILD_SHARED_LIBS=OFF
cmake --build "out-$abi" --target sd-cli -j 3
bin=$(find "out-$abi" -type f -name sd-cli |head -1)
"$ndk"/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip "$bin" -o "$dest/libsyncaction.so"
ls -lh "$dest/libsyncaction.so"
readelf -d "$dest/libsyncaction.so"|grep NEEDED
gzip -c "$dest/libsyncaction.so"|wc -c
