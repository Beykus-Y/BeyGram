// BG Mix bridge for the experimental music playback path.
//
// Wraps bgmedia::mix::MixEngine + MixSession (BG Mix 0.3) for Kotlin. The host
// owns the queue and transport from the control thread; a separate Java thread
// pulls interleaved stereo float frames through nativeRender() and writes them
// to AudioTrack. Nothing here touches voice messages, video notes or the
// ExoPlayer path.
//
// Strings cross the boundary as UTF-8 byte arrays, not jstring: NewStringUTF
// expects "modified" UTF-8 and breaks on 4-byte sequences such as emoji in
// track titles or file names.

#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <filesystem>
#include <functional>
#include <iomanip>
#include <memory>
#include <mutex>
#include <optional>
#include <sstream>
#include <string>
#include <string_view>
#include <unordered_map>
#include <utility>
#include <vector>

#define BGMIX_LOG_TAG "BgMixJNI"
#define BGMIX_LOGW(...) __android_log_print(ANDROID_LOG_WARN, BGMIX_LOG_TAG, __VA_ARGS__)

#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
#include "bgmedia/audio/MiniaudioMixLoader.hpp"
#include "bgmedia/mix/MixEngine.hpp"
#include "bgmedia/mix/MixSession.hpp"
#endif

#include "bgwave_session.h"

namespace {

constexpr std::uint32_t kMixSampleRate = 48000;
constexpr std::uint64_t kMiB = 1024ull * 1024ull;
constexpr std::uint64_t kMaxTrackPcmBytes = 128 * kMiB;
// A current deck plus one source/output or reallocating decoder, with PCM scratch headroom.
constexpr std::uint64_t kPreparationPcmReserve = 272 * kMiB;
constexpr std::uint64_t kSessionPcmBudget = kMaxTrackPcmBytes + kPreparationPcmReserve;

jbyteArray stringToBytes(JNIEnv* env, std::string_view text) {
    jbyteArray out = env->NewByteArray(static_cast<jsize>(text.size()));
    if (out && !text.empty()) {
        env->SetByteArrayRegion(out, 0, static_cast<jsize>(text.size()),
                                reinterpret_cast<const jbyte*>(text.data()));
    }
    return out;
}

#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA

std::string bytesToString(JNIEnv* env, jbyteArray bytes) {
    if (!bytes) return {};
    const jsize size = env->GetArrayLength(bytes);
    std::string out(static_cast<std::size_t>(size), '\0');
    if (size > 0) {
        env->GetByteArrayRegion(bytes, 0, size, reinterpret_cast<jbyte*>(out.data()));
    }
    return out;
}

// Exact JNI wire shape: expected original duration, then four independent optional
// start/stop pairs in source seconds. The planner verifies bounds against PCM.
bgmedia::mix::MixCueHints readSourceCues(JNIEnv* env, jdoubleArray sourceCues) {
    constexpr jsize kValueCount = 9;
    if (!sourceCues || env->GetArrayLength(sourceCues) != kValueCount) return {};
    std::array<jdouble, kValueCount> values{};
    env->GetDoubleArrayRegion(sourceCues, 0, kValueCount, values.data());
    const auto window = [&](std::size_t offset) -> std::optional<bgmedia::mix::MixCueWindow> {
        const double start = values[offset];
        const double stop = values[offset + 1];
        if (!std::isfinite(start) || !std::isfinite(stop) || start < 0.0 || stop <= start) return {};
        return bgmedia::mix::MixCueWindow{start, stop};
    };
    return bgmedia::mix::MixCueHints{values[0], window(1), window(3), window(5), window(7)};
}

// Escapes control characters and quotes. Valid UTF-8 above 0x7f is copied as is.
std::string escapeJson(std::string_view s) {
    std::ostringstream o;
    for (char c : s) {
        switch (c) {
            case '"': o << "\\\""; break;
            case '\\': o << "\\\\"; break;
            case '\b': o << "\\b"; break;
            case '\f': o << "\\f"; break;
            case '\n': o << "\\n"; break;
            case '\r': o << "\\r"; break;
            case '\t': o << "\\t"; break;
            default:
                if (static_cast<unsigned char>(c) < 0x20) {
                    o << "\\u" << std::hex << std::setw(4) << std::setfill('0')
                      << static_cast<int>(static_cast<unsigned char>(c)) << std::dec << std::setfill(' ');
                } else {
                    o << c;
                }
        }
    }
    return o.str();
}

using bgmedia::mix::MixSessionSnapshot;
using bgmedia::mix::QueueItemStatus;
using bgmedia::mix::QueueState;

const char* queueStateName(QueueState state) {
    switch (state) {
        case QueueState::Pending: return "pending";
        case QueueState::Preparing: return "preparing";
        case QueueState::Ready: return "ready";
        case QueueState::Failed: return "failed";
        case QueueState::Playing: return "playing";
        case QueueState::Played: return "played";
    }
    return "pending";
}

// A server tempo hint for one file: the local analyzer searches this narrow window but still builds its own phase,
// beat grid, downbeats and confidence. 0 is not a hint.
struct TempoPrior {
    double minBpm = 0.0;
    double maxBpm = 0.0;
    double preferredBpm = 0.0;
};

// A hint outside this range is a broken answer, not a tempo: the full local search runs instead.
constexpr double kMinPlausibleBpm = 20.0;
constexpr double kMaxPlausibleBpm = 400.0;
constexpr double kTempoPriorSpread = 0.03;
// Below this local confidence the narrow search is not trusted and the full one runs once as a fallback.
constexpr float kMinConfidentBpm = 0.5f;

// Host state behind the Java handle. The control mutex serialises every call
// that touches the session (queue, transport, update, status). nativeRender()
// takes no lock: MixEngine::render() is designed to be pumped from one audio
// thread while the control thread runs.
struct MixHost {
private:
    // Declared before [session]: its destructor joins the preparation worker, which reads these maps under [priors].
    // Destruction is reverse order, so the worker stops before the maps go away.
    std::mutex priors;
    std::unordered_map<std::string, TempoPrior> tempoPriors;

public:
    std::mutex control;
    bgmedia::mix::MixEngine engine{kMixSampleRate};
    std::unique_ptr<bgmedia::mix::MixSession> session;

    explicit MixHost(std::filesystem::path cacheDirectory) {
        session = std::make_unique<bgmedia::mix::MixSession>(
            engine,
            [this, cacheDirectory](const std::filesystem::path& path,
                                   bgmedia::mix::PreparedMixTrack& out, std::string& error,
                                   std::function<void(float, std::string_view)> progress) {
                bgmedia::MixTrackLoadOptions options;
                options.cacheDirectory = cacheDirectory;
                options.targetSampleRate = kMixSampleRate;
                // Bound each full source/output buffer on mobile; oversized tracks stay on ExoPlayer.
                options.maxPcmBytes = kMaxTrackPcmBytes;
                const std::optional<TempoPrior> prior = priorFor(path);
                if (prior) {
                    options.analysis.minBpm = prior->minBpm;
                    options.analysis.maxBpm = prior->maxBpm;
                    options.analysis.preferredBpm = prior->preferredBpm;
                }
                if (!bgmedia::prepareMixTrack(path, options, out, error, progress)) return false;
                if (!prior) return true;
                const auto* analysis = out.analysis.get();
                const bool uncertain = analysis == nullptr ||
                    analysis->bpmConfidence < kMinConfidentBpm ||
                    analysis->octaveAmbiguous ||
                    analysis->hasTempoChange();
                if (!uncertain) return true;

                // The narrow window did not produce a trustworthy tempo (or the track changes tempo): search the whole
                // range once. A failed fallback keeps the first result, so a playable track never becomes an error.
                bgmedia::MixTrackLoadOptions fallback = options;
                fallback.analysis.minBpm = 55.0;
                fallback.analysis.maxBpm = 200.0;
                fallback.analysis.preferredBpm = 120.0;
                bgmedia::mix::PreparedMixTrack retried;
                std::string retryError;
                if (!bgmedia::prepareMixTrack(path, fallback, retried, retryError, progress)) return true;
                out = std::move(retried);
                return true;
            }, bgmedia::mix::MixPlanner{}, bgmedia::mix::MixPcmBudget{
                kMaxTrackPcmBytes, kPreparationPcmReserve, kSessionPcmBudget});
    }

    /** Remembers the server BPM for [path]; a value outside the plausible range removes any previous hint. */
    void setTempoPrior(const std::string& path, double bpm) {
        std::lock_guard lock(priors);
        if (bpm >= kMinPlausibleBpm && bpm <= kMaxPlausibleBpm) {
            tempoPriors[path] = TempoPrior{
                bpm * (1.0 - kTempoPriorSpread), bpm * (1.0 + kTempoPriorSpread), bpm};
        } else {
            tempoPriors.erase(path);
        }
    }

    [[nodiscard]] std::optional<TempoPrior> priorFor(const std::filesystem::path& path) {
        std::lock_guard lock(priors);
        const auto it = tempoPriors.find(path.string());
        if (it == tempoPriors.end()) return std::nullopt;
        return it->second;
    }
};

MixHost* hostFrom(jlong handle) {
    return reinterpret_cast<MixHost*>(static_cast<std::intptr_t>(handle));
}

std::string statusJson(const MixSessionSnapshot& s, bool paused) {
    std::ostringstream json;
    json << std::setprecision(6) << std::fixed;
    json << "{";
    json << "\"paused\":" << (paused ? "true" : "false") << ",";
    json << "\"master\":" << bgmedia::mix::deckIndex(s.engine.master) << ",";
    json << "\"transitionActive\":" << (s.engine.phase == bgmedia::mix::TransitionPhase::Running ? "true" : "false") << ",";
    json << "\"transitionAvailable\":" << (s.transitionAvailable ? "true" : "false") << ",";
    json << "\"transitionType\":\"" << escapeJson(bgmedia::mix::transitionTypeShortName(s.engine.transitionType)) << "\",";
    json << "\"transitionProgress\":" << s.engine.transitionProgress << ",";
    json << "\"preparedPcmBytes\":" << s.preparedPcmBytes << ",";
    json << "\"retiredPcmBytes\":" << s.retiredPcmBytes << ",";
    json << "\"preparationReservedBytes\":" << s.preparationReservedBytes << ",";
    json << "\"pcmBudgetBytes\":" << s.pcmBudgetBytes << ",";
    json << "\"preparedCount\":" << s.preparedCount << ",";
    json << "\"preparingCount\":" << s.preparingCount << ",";
    json << "\"preparingNext\":" << (s.preparingNext ? "true" : "false") << ",";
    json << "\"preparingName\":\"" << escapeJson(s.preparingName) << "\",";
    json << "\"preparingProgress\":" << s.preparingProgress << ",";
    json << "\"lastError\":\"" << escapeJson(s.lastError) << "\",";
    json << "\"status\":\"" << escapeJson(s.status) << "\",";
    json << "\"decks\":[";
    for (int i = 0; i < 2; ++i) {
        const auto& deck = s.engine.decks[i];
        if (i > 0) json << ",";
        json << "{\"loaded\":" << (deck.loaded ? "true" : "false")
             << ",\"trackId\":" << deck.trackId
             << ",\"playing\":" << (deck.playing ? "true" : "false")
             << ",\"ended\":" << (deck.ended ? "true" : "false")
             << ",\"positionSeconds\":" << deck.positionSeconds
             << ",\"durationSeconds\":" << deck.durationSeconds
             << ",\"bpm\":" << deck.bpm << "}";
    }
    json << "],\"queue\":[";
    for (std::size_t i = 0; i < s.queue.size(); ++i) {
        const QueueItemStatus& item = s.queue[i];
        if (i > 0) json << ",";
        json << "{\"id\":" << item.id
             << ",\"name\":\"" << escapeJson(item.displayName) << "\""
             << ",\"state\":\"" << queueStateName(item.state) << "\""
             << ",\"progress\":" << item.progress
             << ",\"bpm\":" << item.bpm
             << ",\"durationSeconds\":" << item.durationSeconds
             << ",\"error\":\"" << escapeJson(item.error) << "\"}";
    }
    json << "]}";
    return json.str();
}

#endif  // HAVE_BGMEDIA

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeIsAvailable(JNIEnv*, jclass) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jlong JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeCreate(JNIEnv* env, jclass, jbyteArray cacheDir) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    try {
        auto* host = new MixHost(std::filesystem::path(bytesToString(env, cacheDir)));
        return static_cast<jlong>(reinterpret_cast<std::intptr_t>(host));
    } catch (const std::exception& e) {
        BGMIX_LOGW("nativeCreate failed: %s", e.what());
        return 0;
    }
#else
    (void)env;
    (void)cacheDir;
    return 0;
#endif
}

JNIEXPORT void JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeDestroy(JNIEnv*, jclass, jlong handle) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    // Kotlin stops the render thread before calling this, so no render() is in flight.
    delete hostFrom(handle);
#else
    (void)handle;
#endif
}

JNIEXPORT jlong JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeAddTrack(
        JNIEnv* env, jclass, jlong handle, jbyteArray path, jdouble bpm, jdoubleArray sourceCues) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return 0;
    std::lock_guard lock(host->control);
    const std::string file = bytesToString(env, path);
    host->setTempoPrior(file, static_cast<double>(bpm));
    return static_cast<jlong>(host->session->addTrack(std::filesystem::path(file), readSourceCues(env, sourceCues)));
#else
    (void)env;
    (void)handle;
    (void)path;
    (void)bpm;
    (void)sourceCues;
    return 0;
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeRemoveTrack(JNIEnv*, jclass, jlong handle, jlong id) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return JNI_FALSE;
    std::lock_guard lock(host->control);
    return host->session->removeTrack(static_cast<std::uint64_t>(id)) ? JNI_TRUE : JNI_FALSE;
#else
    (void)handle;
    (void)id;
    return JNI_FALSE;
#endif
}

JNIEXPORT void JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeClearQueue(JNIEnv*, jclass, jlong handle) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return;
    std::lock_guard lock(host->control);
    host->session->clearQueue();
#else
    (void)handle;
#endif
}

// Manual navigation: an immediate switch without crossfade. Result: 0 accepted, 1 not found, 2 not ready
// (the caller plays the track on its own player). Without BG Media every call reports not found.
JNIEXPORT jint JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeManualSelect(JNIEnv*, jclass, jlong handle, jlong queueItemId) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return 1;
    std::lock_guard lock(host->control);
    return static_cast<jint>(host->session->manualSelect(static_cast<std::uint64_t>(queueItemId)));
#else
    (void)handle;
    (void)queueItemId;
    return 1;
#endif
}

JNIEXPORT jint JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeManualNext(JNIEnv*, jclass, jlong handle) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return 1;
    std::lock_guard lock(host->control);
    return static_cast<jint>(host->session->manualNext());
#else
    (void)handle;
    return 1;
#endif
}

// Transport: play, pause, next (planned smooth transition), stop.
JNIEXPORT void JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeTransport(JNIEnv*, jclass, jlong handle, jint action) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return;
    std::lock_guard lock(host->control);
    switch (action) {
        case 0: host->session->play(); break;
        case 1: host->session->pause(); break;
        case 2: host->session->next(); break;
        case 3: host->session->stopAll(); break;
        default: break;
    }
#else
    (void)handle;
    (void)action;
#endif
}

// Seeks the master deck to seconds. Returns false while a transition is running or nothing is loaded.
JNIEXPORT jboolean JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeSeek(JNIEnv*, jclass, jlong handle, jdouble seconds) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return JNI_FALSE;
    std::lock_guard lock(host->control);
    const auto snap = host->session->snapshot();
    return host->session->seekDeck(snap.engine.master, seconds) ? JNI_TRUE : JNI_FALSE;
#else
    (void)handle;
    (void)seconds;
    return JNI_FALSE;
#endif
}

// Control tick. Must run regularly (about every 50 ms) from a non-audio thread.
JNIEXPORT void JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeUpdate(JNIEnv*, jclass, jlong handle) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return;
    std::lock_guard lock(host->control);
    host->session->update();
#else
    (void)handle;
#endif
}


// Attaches the live BG Wave session as the host PCM tap, or detaches it when sessionHandle is 0.
// The engine then feeds the session's pipeline from its audio thread; no second pipeline is created.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeSetWaveTap(JNIEnv*, jclass, jlong handle,
                                                                 jlong sessionHandle) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    try {
        MixHost* host = hostFrom(handle);
        if (!host) return JNI_FALSE;
        std::lock_guard lock(host->control);
        if (sessionHandle == 0) {
            host->engine.setPcmTap(nullptr);
            return JNI_TRUE;
        }
#if defined(BGWAVE_P2P) && BGWAVE_P2P
        auto pipeline = bgWaveSessionPipeline(sessionHandle);
        if (!pipeline) return JNI_FALSE;
        host->engine.setPcmTap(pipeline);
        return JNI_TRUE;
#else
        (void)sessionHandle;
        return JNI_FALSE;
#endif
    } catch (const std::exception& e) {
        BGMIX_LOGW("nativeSetWaveTap failed: %s", e.what());
        return JNI_FALSE;
    } catch (...) {
        BGMIX_LOGW("nativeSetWaveTap failed: unknown exception");
        return JNI_FALSE;
    }
#else
    (void)handle;
    (void)sessionHandle;
    return JNI_FALSE;
#endif
}

// Fills `out` with interleaved stereo float frames. Returns the number of frames written.
JNIEXPORT jint JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeRender(JNIEnv* env, jclass, jlong handle,
                                                             jfloatArray out, jint frames) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host || !out || frames <= 0) return 0;
    const jsize capacityFrames = env->GetArrayLength(out) / 2;
    const jsize wanted = std::min<jsize>(frames, capacityFrames);
    if (wanted <= 0) return 0;
    jfloat* data = env->GetFloatArrayElements(out, nullptr);
    if (!data) return 0;
    host->engine.render(data, static_cast<std::size_t>(wanted));
    env->ReleaseFloatArrayElements(out, data, 0);
    return wanted;
#else
    (void)env;
    (void)handle;
    (void)out;
    (void)frames;
    return 0;
#endif
}

// UTF-8 JSON with queue, deck and transition state (see statusJson()).
JNIEXPORT jbyteArray JNICALL
Java_com_beykus_beygram_media_bgmix_BgMixNative_nativeStatus(JNIEnv* env, jclass, jlong handle) {
#if defined(HAVE_BGMEDIA) && HAVE_BGMEDIA
    MixHost* host = hostFrom(handle);
    if (!host) return nullptr;
    std::lock_guard lock(host->control);
    const std::string json = statusJson(host->session->snapshot(), host->engine.paused());
    return stringToBytes(env, json);
#else
    (void)handle;
    return stringToBytes(env, R"({"unavailable":true})");
#endif
}

}  // extern "C"
