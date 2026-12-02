set(BG_SPEECH_SOURCE "${CMAKE_CURRENT_LIST_DIR}/../../../../../third_party/tinyasr")
set(BG_SPEECH_RUST_VERSION "1.95.0")
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(BG_SPEECH_TARGET aarch64-linux-android)
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(BG_SPEECH_TARGET x86_64-linux-android)
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(BG_SPEECH_TARGET armv7-linux-androideabi)
elseif(ANDROID_ABI STREQUAL "x86")
    set(BG_SPEECH_TARGET i686-linux-android)
else()
    message(FATAL_ERROR "Unsupported BG Speech ABI: ${ANDROID_ABI}")
endif()

find_program(BG_SPEECH_CARGO cargo HINTS "$ENV{USERPROFILE}/.cargo/bin" "$ENV{HOME}/.cargo/bin" REQUIRED)
set(BG_SPEECH_BUILD "${CMAKE_CURRENT_BINARY_DIR}/bg-speech-rust")
set(BG_SPEECH_ARCHIVE "${BG_SPEECH_BUILD}/${BG_SPEECH_TARGET}/release/libtinyasr.a")
file(GLOB BG_SPEECH_RUST_SOURCES CONFIGURE_DEPENDS "${BG_SPEECH_SOURCE}/src/*.rs")
add_custom_command(
    OUTPUT "${BG_SPEECH_ARCHIVE}"
    COMMAND "${BG_SPEECH_CARGO}" "+${BG_SPEECH_RUST_VERSION}" build --release --locked --offline
        --manifest-path "${BG_SPEECH_SOURCE}/Cargo.toml" --features c-api
        --target "${BG_SPEECH_TARGET}" --target-dir "${BG_SPEECH_BUILD}"
    DEPENDS ${BG_SPEECH_RUST_SOURCES} "${BG_SPEECH_SOURCE}/Cargo.toml" "${BG_SPEECH_SOURCE}/Cargo.lock"
    VERBATIM
)
add_custom_target(bgspeech_rust DEPENDS "${BG_SPEECH_ARCHIVE}")
add_library(bgspeech_jni SHARED bgspeech_jni.cpp)
add_dependencies(bgspeech_jni bgspeech_rust)
target_include_directories(bgspeech_jni PRIVATE "${BG_SPEECH_SOURCE}/include")
target_compile_options(bgspeech_jni PRIVATE -Wall -Wextra -fvisibility=hidden)
target_link_options(bgspeech_jni PRIVATE -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
target_link_libraries(bgspeech_jni PRIVATE "${BG_SPEECH_ARCHIVE}" android log m dl)
