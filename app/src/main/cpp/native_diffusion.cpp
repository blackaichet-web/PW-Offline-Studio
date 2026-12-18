#include <jni.h>
#include <android/log.h>
#include <memory>
#include <string>
#include <exception>
#include "diffusion/diffusion.hpp"

using MNN::DIFFUSION::Diffusion;
using MNN::DIFFUSION::DiffusionModelType;

namespace {
struct PWDiffusionSession { std::unique_ptr<Diffusion> engine; };
constexpr const char* TAG = "PWOfflineMNN";
void logError(const char* msg) { __android_log_print(ANDROID_LOG_ERROR, TAG, "%s", msg); }
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeCreate(JNIEnv* env, jobject,
                                                        jstring modelPath, jint memoryMode) {
    const char* chars = env->GetStringUTFChars(modelPath, nullptr);
    if (!chars) return 0;
    const std::string path(chars);
    env->ReleaseStringUTFChars(modelPath, chars);
    try {
        auto session = std::make_unique<PWDiffusionSession>();
        session->engine.reset(Diffusion::createDiffusion(
            path, DiffusionModelType::STABLE_DIFFUSION_1_5,
            MNNForwardType::MNN_FORWARD_OPENCL, static_cast<int>(memoryMode)));
        if (!session->engine) { logError("MNN createDiffusion returned null"); return 0; }
        if (!session->engine->load()) { logError("MNN model load failed"); return 0; }
        return reinterpret_cast<jlong>(session.release());
    } catch (const std::exception& e) { logError(e.what()); return 0; }
      catch (...) { logError("Unknown native initialization error"); return 0; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeGenerate(JNIEnv* env, jobject, jlong handle,
    jstring prompt, jstring outputPath, jint steps, jint seed) {
    auto* session = reinterpret_cast<PWDiffusionSession*>(handle);
    if (!session || !session->engine) return JNI_FALSE;
    const char* promptChars = env->GetStringUTFChars(prompt, nullptr);
    const char* outputChars = env->GetStringUTFChars(outputPath, nullptr);
    if (!promptChars || !outputChars) {
        if (promptChars) env->ReleaseStringUTFChars(prompt, promptChars);
        if (outputChars) env->ReleaseStringUTFChars(outputPath, outputChars);
        return JNI_FALSE;
    }
    const std::string promptText(promptChars), outputFile(outputChars);
    env->ReleaseStringUTFChars(prompt, promptChars);
    env->ReleaseStringUTFChars(outputPath, outputChars);
    try {
        const bool ok = session->engine->run(promptText, outputFile, steps, seed, [](int) {});
        return ok ? JNI_TRUE : JNI_FALSE;
    } catch (const std::exception& e) { logError(e.what()); return JNI_FALSE; }
      catch (...) { logError("Unknown native generation error"); return JNI_FALSE; }
}

extern "C" JNIEXPORT void JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeRelease(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<PWDiffusionSession*>(handle);
}
