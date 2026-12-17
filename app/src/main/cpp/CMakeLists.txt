cmake_minimum_required(VERSION 3.22.1)
project(bgbeat_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Build options for BG Media
option(BEYGRAM_VIDEO_NOTE_PILOT "Read completed video notes via BG Video" OFF)
# Keep the BG Media target in sync on both ON->OFF and OFF->ON reconfigurations.
# A cached ON must never silently enable native video in a normal Android build.
set(BGMEDIA_BUILD_VIDEO ${BEYGRAM_VIDEO_NOTE_PILOT} CACHE BOOL "Build BG Video for video note pilot" FORCE)
set(BGMEDIA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(BGMEDIA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(BGMEDIA_BUILD_MINIAUDIO ON CACHE BOOL "" FORCE)
set(BGMEDIA_BUILD_DESKTOP OFF CACHE BOOL "" FORCE)
set(BGMEDIA_WARNINGS_AS_ERRORS OFF CACHE BOOL "" FORCE)

# Pinned commit of BG Media dev (fallback when the submodule is absent). Keep equal to the third_party/bg-media pointer.
set(BGMEDIA_PINNED_COMMIT "70c994a6f5d4c33e0b496e47150ce3758ec20425")

if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/bg-media/CMakeLists.txt")
    set(BGMEDIA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/bg-media")
    set(HAVE_BGMEDIA TRUE)
elseif(DEFINED BGMEDIA_ROOT AND EXISTS "${BGMEDIA_ROOT}/CMakeLists.txt")
    set(BGMEDIA_DIR "${BGMEDIA_ROOT}")
    set(HAVE_BGMEDIA TRUE)
else()
    set(BGMEDIA_AUTH_TOKEN "$ENV{GH_TOCKEN}")
    if(NOT BGMEDIA_AUTH_TOKEN)
        set(BGMEDIA_AUTH_TOKEN "$ENV{GH_TOKEN}")
    endif()
    if(NOT BGMEDIA_AUTH_TOKEN)
        set(BGMEDIA_AUTH_TOKEN "$ENV{BG_MEDIA_TOKEN}")
    endif()

    if(BGMEDIA_AUTH_TOKEN)
        include(FetchContent)
        # The token reaches git through an insteadOf rule in the environment. The repository URL that FetchContent
        # writes into the build tree stays free of it.
        set(ENV{GIT_CONFIG_COUNT} "1")
        set(ENV{GIT_CONFIG_KEY_0} "url.https://${BGMEDIA_AUTH_TOKEN}@github.com/.insteadOf")
        set(ENV{GIT_CONFIG_VALUE_0} "https://github.com/")
        FetchContent_Declare(
            bgmedia
            GIT_REPOSITORY "https://github.com/Beykus-Y/BG-Media.git"
            GIT_TAG        ${BGMEDIA_PINNED_COMMIT}
            GIT_SHALLOW    TRUE
        )
        FetchContent_MakeAvailable(bgmedia)
        set(BGMEDIA_DIR "${bgmedia_SOURCE_DIR}")
        set(HAVE_BGMEDIA TRUE)
    else()
        message(WARNING "BG Media submodule not found and no access token provided in secrets. Building stub bgbeat_jni.")
        set(HAVE_BGMEDIA FALSE)
    endif()
endif()

add_library(bgbeat_jni SHARED
    bgbeat_jni.cpp
    bgmix_jni.cpp
    bgvox_stream_jni.cpp
    bgwave_jni.cpp
    bgwave_session_jni.cpp
    bgmotion_jni.cpp
    bg_analysis_registry.cpp
)

target_compile_features(bgbeat_jni PRIVATE cxx_std_20)
target_compile_options(bgbeat_jni PRIVATE -fexceptions -frtti -Wall -Wextra)

if(HAVE_BGMEDIA)
    # BG Wave peer-to-peer adapters (libopus + libdatachannel).
    option(BEYGRAM_WAVE_P2P "Build the BG Wave Opus and WebRTC adapters" ON)
if(BEYGRAM_WAVE_P2P)
    # libdatachannel pulls in plog, whose cmake_minimum_required(VERSION < 3.5) the NDK CMake rejects.
    set(CMAKE_POLICY_VERSION_MINIMUM 3.5 CACHE STRING "" FORCE)
    set(BGMEDIA_BUILD_WAVE_OPUS ON CACHE BOOL "" FORCE)
    set(BGMEDIA_BUILD_WAVE_WEBRTC ON CACHE BOOL "" FORCE)

    # OpenSSL for libsrtp/libdatachannel (BG-Media BG_WAVE.md: OpenSSL on Android). Built once per ABI;
    # BEYGRAM_OPENSSL_CACHE, when set, is a directory CI can cache between runs.
    if(CMAKE_ANDROID_ARCH_ABI AND CMAKE_ANDROID_NDK)
        if(DEFINED ENV{BEYGRAM_OPENSSL_CACHE} AND NOT "$ENV{BEYGRAM_OPENSSL_CACHE}" STREQUAL "")
            set(BEYGRAM_OPENSSL_PREFIX "$ENV{BEYGRAM_OPENSSL_CACHE}/${CMAKE_ANDROID_ARCH_ABI}")
        else()
            set(BEYGRAM_OPENSSL_PREFIX "${CMAKE_BINARY_DIR}/openssl-${CMAKE_ANDROID_ARCH_ABI}")
        endif()
        execute_process(
            COMMAND bash "${CMAKE_CURRENT_SOURCE_DIR}/../../../../scripts/build-openssl-android.sh"
                    "${CMAKE_ANDROID_ARCH_ABI}" "${CMAKE_ANDROID_NDK}" "${BEYGRAM_OPENSSL_PREFIX}"
            RESULT_VARIABLE beygram_openssl_rc
            ERROR_VARIABLE beygram_openssl_err
        )
        if(NOT beygram_openssl_rc EQUAL 0)
            message(FATAL_ERROR "OpenSSL for Android failed (${beygram_openssl_rc}): ${beygram_openssl_err}")
        endif()
        # Cache entries, not normal variables: libdatachannel calls find_package(OpenSSL) in its own
        # subdirectory scope, where plain variables set here were not visible.
        set(OPENSSL_ROOT_DIR "${BEYGRAM_OPENSSL_PREFIX}" CACHE PATH "" FORCE)
        set(OPENSSL_USE_STATIC_LIBS TRUE CACHE BOOL "" FORCE)
        set(OPENSSL_INCLUDE_DIR "${BEYGRAM_OPENSSL_PREFIX}/include" CACHE PATH "" FORCE)
        set(OPENSSL_CRYPTO_LIBRARY "${BEYGRAM_OPENSSL_PREFIX}/lib/libcrypto.a" CACHE FILEPATH "" FORCE)
        set(OPENSSL_SSL_LIBRARY "${BEYGRAM_OPENSSL_PREFIX}/lib/libssl.a" CACHE FILEPATH "" FORCE)
    endif()
endif()

if(NOT TARGET bgmedia_core)
        # bgmedia_miniaudio keeps miniaudio device IO enabled: MiniaudioMixDevice.cpp needs ma_device,
        # which MA_NO_DEVICE_IO removes. bgbeat_jni.cpp still defines it for its own translation unit.
        add_subdirectory("${BGMEDIA_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/bgmedia" EXCLUDE_FROM_ALL)
    endif()

    target_include_directories(bgbeat_jni PRIVATE
        "${BGMEDIA_DIR}/include"
        "${BGMEDIA_DIR}/adapters/miniaudio/include"
        "${BGMEDIA_DIR}/third_party/miniaudio"
    )

    # MusicalTimeline (timeline loudness and the analysed flag) lives in bgmedia_rig, not bgmedia_core.
    target_link_libraries(bgbeat_jni PRIVATE
        bgmedia_core
        bgmedia_rig
        bgmedia_miniaudio
        android
        log
    )
    target_compile_definitions(bgbeat_jni PRIVATE HAVE_BGMEDIA=1 MA_NO_DEVICE_IO)
    if(TARGET BGMedia::Vox AND EXISTS "${BGMEDIA_DIR}/include/bgmedia/vox/vox_stream_capi.h")
        # A local BGMEDIA_ROOT may provide an older stream API without denoise.
        file(STRINGS "${BGMEDIA_DIR}/include/bgmedia/vox/vox_stream_capi.h"
            BGMEDIA_VOX_DENOISE_DECL LIMIT_COUNT 1 REGEX "BGM_VOX_STREAM_DENOISE[ \t]*=")
        if(BGMEDIA_VOX_DENOISE_DECL)
            # Its own prefixed KissFFT cannot collide with BG Media core.
            set_target_properties(bgmedia_vox PROPERTIES POSITION_INDEPENDENT_CODE ON)
            target_link_libraries(bgbeat_jni PRIVATE BGMedia::Vox)
            target_compile_definitions(bgbeat_jni PRIVATE HAVE_BGVOX_STREAM=1)
        endif()
    endif()
    if(BEYGRAM_WAVE_P2P)
        # Real P2P session layer: BG-Media pipeline + Opus + libdatachannel WebRTC.
        target_compile_definitions(bgbeat_jni PRIVATE BGWAVE_P2P=1)
        target_link_libraries(bgbeat_jni PRIVATE bgmedia_wave_opus bgmedia_wave_webrtc)
        if(ANDROID)
            # Keep static OpenSSL symbols private to libbgbeat_jni.so so they cannot collide with libtdjni.so.
            target_link_options(bgbeat_jni PRIVATE "-Wl,--exclude-libs,libssl.a" "-Wl,--exclude-libs,libcrypto.a")
        endif()
    endif()
else()
    target_link_libraries(bgbeat_jni PRIVATE
        android
        log
    )
    target_compile_definitions(bgbeat_jni PRIVATE HAVE_BGMEDIA=0)
endif()


if(BEYGRAM_VIDEO_NOTE_PILOT)
    if(NOT TARGET bgmedia_video)
        message(FATAL_ERROR "The video note pilot requires the BG Media video library")
    endif()
    add_library(bgvideo_note_jni SHARED bgvideo_note_jni.cpp)
    target_link_libraries(bgvideo_note_jni PRIVATE bgmedia_video)
    set_target_properties(bgmedia_video PROPERTIES POSITION_INDEPENDENT_CODE ON)
endif()

include(cmake/BgSpeech.cmake)
