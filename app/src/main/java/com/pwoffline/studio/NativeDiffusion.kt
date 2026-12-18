package com.pwoffline.studio

internal class NativeDiffusion {
    companion object { init { System.loadLibrary("pw_mnn") } }
    external fun nativeCreate(modelPath: String, memoryMode: Int, diagnosticPath: String): Long
    external fun nativeGenerate(handle: Long, prompt: String, outputPath: String, steps: Int, seed: Int, diagnosticPath: String): Boolean
    external fun nativeRelease(handle: Long)
}
