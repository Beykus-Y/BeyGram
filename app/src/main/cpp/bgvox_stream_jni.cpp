#include <jni.h>

#if defined(HAVE_BGVOX_STREAM)
#include "bgmedia/vox/vox_stream_capi.h"

#include <array>
#include <cstdint>

namespace {

constexpr jsize kMaxFrame = 480;

bgm_vox_stream* stream(jlong handle) {
    return reinterpret_cast<bgm_vox_stream*>(static_cast<std::uintptr_t>(handle));
}

// Avoid pinning a Java array across the DSP call; the largest frame is 960 bytes.
bool readFrame(JNIEnv* env, jshortArray input, std::array<jshort, kMaxFrame>& tmp, jsize& count) {
    if (input == nullptr) return false;
    count = env->GetArrayLength(input);
    if (count != 160 && count != 480) return false;
    env->GetShortArrayRegion(input, 0, count, tmp.data());
    return !env->ExceptionCheck();
}

} // namespace
#endif

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_beykus_beygram_media_bgmedia_BgVoxStreamNative_nativeOpen(
    JNIEnv*, jobject, jint sampleRate) {
#if defined(HAVE_BGVOX_STREAM)
    bgm_vox_stream* opened = nullptr;
    if (bgm_vox_stream_create(static_cast<std::uint32_t>(sampleRate),
                              BGM_VOX_STREAM_DENOISE, &opened) != BGM_VOX_STREAM_OK) {
        return 0;
    }
    return static_cast<jlong>(reinterpret_cast<std::uintptr_t>(opened));
#else
    (void)sampleRate;
    return 0;
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_beykus_beygram_media_bgmedia_BgVoxStreamNative_nativeProcess(
    JNIEnv* env, jobject, jlong handle, jshortArray input, jshortArray output) {
#if defined(HAVE_BGVOX_STREAM)
    if (handle == 0 || output == nullptr) return JNI_FALSE;
    std::array<jshort, kMaxFrame> pcm;
    jsize count;
    if (!readFrame(env, input, pcm, count) || env->GetArrayLength(output) < count) return JNI_FALSE;
    const auto size = static_cast<std::size_t>(count);
    if (bgm_vox_stream_process_s16(stream(handle), pcm.data(), size, pcm.data(), size,
                                   nullptr) != BGM_VOX_STREAM_OK) {
        return JNI_FALSE;
    }
    env->SetShortArrayRegion(output, 0, count, pcm.data());
    return env->ExceptionCheck() ? JNI_FALSE : JNI_TRUE;
#else
    (void)env;
    (void)handle;
    (void)input;
    (void)output;
    return JNI_FALSE;
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_beykus_beygram_media_bgmedia_BgVoxStreamNative_nativeLearnNoise(
    JNIEnv* env, jobject, jlong handle, jshortArray noise) {
#if defined(HAVE_BGVOX_STREAM)
    if (handle == 0) return JNI_FALSE;
    std::array<jshort, kMaxFrame> pcm;
    jsize count;
    if (!readFrame(env, noise, pcm, count)) return JNI_FALSE;
    return bgm_vox_stream_learn_noise_s16(stream(handle), pcm.data(),
                                          static_cast<std::size_t>(count)) == BGM_VOX_STREAM_OK
        ? JNI_TRUE : JNI_FALSE;
#else
    (void)env;
    (void)handle;
    (void)noise;
    return JNI_FALSE;
#endif
}

JNIEXPORT void JNICALL
Java_com_beykus_beygram_media_bgmedia_BgVoxStreamNative_nativeReset(
    JNIEnv*, jobject, jlong handle) {
#if defined(HAVE_BGVOX_STREAM)
    bgm_vox_stream_reset(stream(handle));
#else
    (void)handle;
#endif
}

JNIEXPORT void JNICALL
Java_com_beykus_beygram_media_bgmedia_BgVoxStreamNative_nativeClose(
    JNIEnv*, jobject, jlong handle) {
#if defined(HAVE_BGVOX_STREAM)
    bgm_vox_stream_destroy(stream(handle));
#else
    (void)handle;
#endif
}

} // extern "C"
