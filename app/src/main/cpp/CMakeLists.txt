cmake_minimum_required(VERSION 3.22.1)
project(kothon_tinyasr)

if(NOT CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")
    message(FATAL_ERROR "TinyASR is currently configured for arm64-v8a only")
endif()

set(RUST_TARGET "aarch64-linux-android")
set(RUST_PROJECT "${CMAKE_CURRENT_SOURCE_DIR}/tinyasr")
set(RUST_LIBRARY "${RUST_PROJECT}/target/${RUST_TARGET}/release/libtinyasr.a")
if(WIN32)
    set(NDK_PREBUILT "windows-x86_64")
    set(NDK_CLANG "${CMAKE_ANDROID_NDK}/toolchains/llvm/prebuilt/${NDK_PREBUILT}/bin/aarch64-linux-android29-clang.cmd")
elseif(APPLE)
    set(NDK_PREBUILT "darwin-x86_64")
    set(NDK_CLANG "${CMAKE_ANDROID_NDK}/toolchains/llvm/prebuilt/${NDK_PREBUILT}/bin/aarch64-linux-android29-clang")
else()
    set(NDK_PREBUILT "linux-x86_64")
    set(NDK_CLANG "${CMAKE_ANDROID_NDK}/toolchains/llvm/prebuilt/${NDK_PREBUILT}/bin/aarch64-linux-android29-clang")
endif()

execute_process(
    COMMAND "${CMAKE_COMMAND}" -E env "CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=${NDK_CLANG}"
            cargo build --manifest-path "${RUST_PROJECT}/Cargo.toml" --release
            --target "${RUST_TARGET}" --features c-api
    WORKING_DIRECTORY "${RUST_PROJECT}"
    RESULT_VARIABLE CARGO_RESULT
)
if(NOT CARGO_RESULT EQUAL 0)
    message(FATAL_ERROR "Building TinyASR for Android failed (cargo exit ${CARGO_RESULT})")
endif()

add_library(tinyasr STATIC IMPORTED GLOBAL)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION "${RUST_LIBRARY}")

add_library(kothon_tinyasr SHARED tinyasr_jni.cpp)
target_include_directories(kothon_tinyasr PRIVATE "${RUST_PROJECT}/include")
target_compile_features(kothon_tinyasr PRIVATE cxx_std_17)
target_link_libraries(kothon_tinyasr PRIVATE tinyasr log android z)
