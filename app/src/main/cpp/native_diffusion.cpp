#include <jni.h>
#include <android/log.h>
#include <memory>
#include <string>
#include "diffusion/diffusion.hpp"

using MNN::DIFFUSION::Diffusion;
using MNN::DIFFUSION::DiffusionModelType;

namespace {
struct Session { std::unique_ptr<Diffusion> engine; };
constexpr const char* TAG = "PWOfflineMNN";
void logError(const char* msg) { __android_log_print(ANDROID_LOG_ERROR, TAG, "%s", msg); }
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeCreate(JNIEnv* env, jobject,
                                                        jstring modelPath, jint memoryMode) {
    const char* path = env->GetStringUTFChars(modelPath, nullptr);
    try {
        auto session = std::make_unique<Session>();
        session->engine.reset(Diffusion::createDiffusion(
            std::string(path), DiffusionModelType::STABLE_DIFFUSION_1_5,
            MNN_FORWARD_OPENCL, static_cast<int>(memoryMode)));
        env->ReleaseStringUTFChars(modelPath, path);
        if (!session->engine) { logError("MNN createDiffusion returned null"); return 0; }
        if (!session->engine->load()) { logError("MNN model load failed"); return 0; }
        return reinterpret_cast<jlong>(session.release());
    } catch (const std::exception& e) {
        env->ReleaseStringUTFChars(modelPath, path); logError(e.what()); return 0;
    } catch (...) {
        env->ReleaseStringUTFChars(modelPath, path); logError("Unknown native initialization error"); return 0;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeGenerate(JNIEnv* env, jobject, jlong handle,
    jstring prompt, jstring outputPath, jint steps, jint seed) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (!session || !session->engine) return JNI_FALSE;
    const char* p = env->GetStringUTFChars(prompt, nullptr);
    const char* out = env->GetStringUTFChars(outputPath, nullptr);
    bool ok = false;
    try { ok = session->engine->run(std::string(p), std::string(out), steps, seed, [](int){}); }
    catch (const std::exception& e) { logError(e.what()); }
    catch (...) { logError("Unknown native generation error"); }
    env->ReleaseStringUTFChars(prompt, p);
    env->ReleaseStringUTFChars(outputPath, out);
    return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeRelease(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<Session*>(handle);
}
