#include <jni.h>
#include <cstring>
#include "tinyasr.h"

#define BG_SPEECH(name) Java_com_beykus_beygram_data_speech_NativeSpeech_##name

namespace {

jbyteArray utf8(JNIEnv* env, const char* text) {
    if (!text) return nullptr;
    auto length = static_cast<jsize>(std::strlen(text));
    auto result = env->NewByteArray(length);
    if (result) env->SetByteArrayRegion(result, 0, length, reinterpret_cast<const jbyte*>(text));
    return result;
}

class PcmArray {
public:
    PcmArray(JNIEnv* env, jfloatArray array)
        : env_(env), array_(array), samples_(env->GetFloatArrayElements(array, nullptr)) {}
    ~PcmArray() {
        if (samples_) env_->ReleaseFloatArrayElements(array_, samples_, JNI_ABORT);
    }
    const float* get() const { return samples_; }

private:
    JNIEnv* env_;
    jfloatArray array_;
    jfloat* samples_;
};

} // namespace

extern "C" {

JNIEXPORT jint JNICALL BG_SPEECH(version)(JNIEnv*, jobject) {
    return static_cast<jint>(tinyasr_version());
}

JNIEXPORT jlong JNICALL BG_SPEECH(openModel)(JNIEnv* env, jobject, jobject asr, jobject vad) {
    auto* asrBytes = static_cast<const uint8_t*>(env->GetDirectBufferAddress(asr));
    auto* vadBytes = static_cast<const uint8_t*>(env->GetDirectBufferAddress(vad));
    auto asrSize = env->GetDirectBufferCapacity(asr);
    auto vadSize = env->GetDirectBufferCapacity(vad);
    if (!asrBytes || !vadBytes || asrSize <= 0 || vadSize <= 0) return 0;
    char error[256] = {};
    auto* model = tinyasr_load(asrBytes, static_cast<size_t>(asrSize),
                              vadBytes, static_cast<size_t>(vadSize), error, sizeof(error));
    return reinterpret_cast<jlong>(model);
}

JNIEXPORT void JNICALL BG_SPEECH(closeModel)(JNIEnv*, jobject, jlong model) {
    tinyasr_free(reinterpret_cast<tinyasr_models*>(model));
}

JNIEXPORT jlong JNICALL BG_SPEECH(openStream)(JNIEnv* env, jobject, jlong model, jstring language) {
    auto* lang = env->GetStringUTFChars(language, nullptr);
    if (!lang) return 0;
    auto* session = tinyasr_session_new(reinterpret_cast<tinyasr_models*>(model), lang, lang, nullptr, 0);
    env->ReleaseStringUTFChars(language, lang);
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jbyteArray JNICALL BG_SPEECH(pushStream)(JNIEnv* env, jobject, jlong stream, jfloatArray pcm, jint count) {
    if (count < 0 || count > env->GetArrayLength(pcm)) return nullptr;
    PcmArray samples(env, pcm);
    if (!samples.get()) return nullptr;
    return utf8(env, tinyasr_session_push(reinterpret_cast<tinyasr_session*>(stream), samples.get(), count));
}

JNIEXPORT jbyteArray JNICALL BG_SPEECH(finishStream)(JNIEnv* env, jobject, jlong stream) {
    return utf8(env, tinyasr_session_finish(reinterpret_cast<tinyasr_session*>(stream)));
}

JNIEXPORT void JNICALL BG_SPEECH(closeStream)(JNIEnv*, jobject, jlong stream) {
    tinyasr_session_free(reinterpret_cast<tinyasr_session*>(stream));
}

JNIEXPORT jlong JNICALL BG_SPEECH(openFile)(JNIEnv* env, jobject, jlong model, jstring language,
                                          jfloatArray pcm, jint count) {
    if (count <= 0 || count > env->GetArrayLength(pcm)) return 0;
    PcmArray samples(env, pcm);
    if (!samples.get()) return 0;
    auto* lang = env->GetStringUTFChars(language, nullptr);
    if (!lang) return 0;
    auto* file = tinyasr_file_new(reinterpret_cast<tinyasr_models*>(model), samples.get(), count, lang, 0);
    env->ReleaseStringUTFChars(language, lang);
    return reinterpret_cast<jlong>(file);
}

JNIEXPORT jbyteArray JNICALL BG_SPEECH(nextFile)(JNIEnv* env, jobject, jlong file) {
    return utf8(env, tinyasr_file_next(reinterpret_cast<tinyasr_file*>(file)));
}

JNIEXPORT jfloat JNICALL BG_SPEECH(fileProgress)(JNIEnv*, jobject, jlong file) {
    return tinyasr_file_progress(reinterpret_cast<tinyasr_file*>(file));
}

JNIEXPORT void JNICALL BG_SPEECH(closeFile)(JNIEnv*, jobject, jlong file) {
    tinyasr_file_free(reinterpret_cast<tinyasr_file*>(file));
}

} // extern "C"
