#include <jni.h>
#include <android/log.h>
#include <memory>
#include <string>
#include <exception>
#include <fstream>
#include <sstream>
#include <atomic>
#include <chrono>
#include <thread>
#include <mutex>
#include "diffusion/diffusion.hpp"

using MNN::DIFFUSION::Diffusion;
using MNN::DIFFUSION::DiffusionModelType;

namespace {
struct PWDiffusionSession { std::unique_ptr<Diffusion> engine; };
constexpr const char* TAG = "PWOfflineMNN";
std::mutex diagnosticMutex;
void logInfo(const char* msg) { __android_log_print(ANDROID_LOG_INFO, TAG, "%s", msg); }
void logError(const char* msg) { __android_log_print(ANDROID_LOG_ERROR, TAG, "%s", msg); }
void writeNativeStage(const std::string& path, const std::string& stage) {
    if (path.empty()) return;
    std::ofstream out(path, std::ios::trunc);
    if (out.good()) out << stage << std::endl;
    __android_log_print(ANDROID_LOG_INFO, TAG, "native stage: %s", stage.c_str());
}
void resetDiagnostic(const std::string& path) {
    std::lock_guard<std::mutex> lock(diagnosticMutex);
    std::ofstream out(path, std::ios::trunc);
    out << "MNN diagnostic session started" << std::endl;
}
void writeDiagnostic(const std::string& path, const std::string& stage, int sample = -1) {
    std::lock_guard<std::mutex> lock(diagnosticMutex);
    std::ofstream out(path, std::ios::app);
    if (out.good()) {
        out << stage;
        if (sample >= 0) out << " | sample=" << sample;
        out << std::endl;
        // Append every checkpoint so a later write cannot erase earlier samples.
        std::ifstream proc("/proc/self/status");
        std::string line;
        while (std::getline(proc, line)) {
            if (line.rfind("VmPeak:", 0) == 0 || line.rfind("VmSize:", 0) == 0 ||
                line.rfind("VmRSS:", 0) == 0 || line.rfind("VmHWM:", 0) == 0 ||
                line.rfind("Threads:", 0) == 0) out << line << std::endl;
        }
        std::ifstream mem("/proc/meminfo");
        while (std::getline(mem, line)) {
            if (line.rfind("MemAvailable:", 0) == 0) { out << line << std::endl; break; }
        }
        out.flush();
    }
    __android_log_print(ANDROID_LOG_INFO, TAG, "diagnostic: %s", stage.c_str());
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeCreate(JNIEnv* env, jobject,
                                                        jstring modelPath, jint memoryMode, jstring diagnosticPath) {
    const char* chars = env->GetStringUTFChars(modelPath, nullptr);
    if (!chars) return 0;
    const std::string path(chars);
    env->ReleaseStringUTFChars(modelPath, chars);
    try {
        logInfo("nativeCreate: creating Stable Diffusion 1.5 engine with CPU backend (OpenCL disabled for diagnosis)");
        auto session = std::make_unique<PWDiffusionSession>();
        session->engine.reset(Diffusion::createDiffusion(
            path, DiffusionModelType::STABLE_DIFFUSION_1_5,
            MNNForwardType::MNN_FORWARD_CPU, static_cast<int>(memoryMode)));
        if (!session->engine) { logError("MNN createDiffusion returned null"); return 0; }
        logInfo("nativeCreate: CPU engine created; loading model files");
        if (!session->engine->load()) { logError("MNN model load returned false"); return 0; }
        logInfo("nativeCreate: model loaded successfully on CPU");
        return reinterpret_cast<jlong>(session.release());
    } catch (const std::exception& e) { __android_log_print(ANDROID_LOG_ERROR, TAG, "nativeCreate exception: %s", e.what()); return 0; }
      catch (...) { logError("nativeCreate: unknown native initialization error"); return 0; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeGenerate(JNIEnv* env, jobject, jlong handle,
    jstring prompt, jstring outputPath, jint steps, jint seed, jstring diagnosticPath) {
    auto* session = reinterpret_cast<PWDiffusionSession*>(handle);
    if (!session || !session->engine) return JNI_FALSE;
    const char* diagnosticChars = env->GetStringUTFChars(diagnosticPath, nullptr);
    if (!diagnosticChars) return JNI_FALSE;
    const std::string diagnosticFile(diagnosticChars);
    env->ReleaseStringUTFChars(diagnosticPath, diagnosticChars);
    resetDiagnostic(diagnosticFile);
    writeDiagnostic(diagnosticFile, "JNI nativeGenerate: entered");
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
        writeDiagnostic(diagnosticFile, "JNI nativeGenerate: immediately before Diffusion::run");
        logInfo("nativeGenerate: starting CPU inference");

        // Persist memory snapshots every 2 seconds during inference.
        // If Android kills the process, the last completed snapshot remains.
        std::atomic<bool> monitorRunning{true};
        std::thread memoryMonitor([&]() {
            int sample = 0;
            while (monitorRunning.load()) {
                std::this_thread::sleep_for(std::chrono::milliseconds(500));
                if (!monitorRunning.load()) break;
                ++sample;
                writeDiagnostic(diagnosticFile, "INFERENCE_RUNNING: memory monitor", sample);
            }
        });

        // A joinable std::thread calls std::terminate() when destroyed.
        // Keep this guard alive across Diffusion::run so exceptions also stop
        // and join the diagnostic worker before stack unwinding destroys it.
        struct MemoryMonitorGuard {
            std::atomic<bool>& running;
            std::thread& worker;
            ~MemoryMonitorGuard() {
                running.store(false);
                if (worker.joinable()) worker.join();
            }
        } memoryMonitorGuard{monitorRunning, memoryMonitor};

        const bool ok = session->engine->run(promptText, outputFile, steps, seed, [](int) {});
        monitorRunning.store(false);
        if (memoryMonitor.joinable()) memoryMonitor.join();
        writeDiagnostic(diagnosticFile, ok ? "JNI nativeGenerate: Diffusion::run returned true" : "JNI nativeGenerate: Diffusion::run returned false");
        logInfo(ok ? "nativeGenerate: CPU inference completed" : "nativeGenerate: CPU inference returned false");
        return ok ? JNI_TRUE : JNI_FALSE;
    } catch (const std::exception& e) { writeDiagnostic(diagnosticFile, "JNI nativeGenerate: caught C++ exception"); __android_log_print(ANDROID_LOG_ERROR, TAG, "nativeGenerate exception: %s", e.what()); return JNI_FALSE; }
      catch (...) { writeDiagnostic(diagnosticFile, "JNI nativeGenerate: caught unknown C++ exception"); logError("nativeGenerate: unknown CPU inference error"); return JNI_FALSE; }
}

extern "C" JNIEXPORT void JNICALL
Java_com_pwoffline_studio_NativeDiffusion_nativeRelease(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<PWDiffusionSession*>(handle);
}
