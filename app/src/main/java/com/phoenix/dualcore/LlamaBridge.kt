package com.phoenix.dualcore

import java.io.File

object LlamaBridge {
    private var loaded = false

    init {
        try {
            System.loadLibrary("phoenix_llama")
            loaded = true
        } catch (_: UnsatisfiedLinkError) {
            loaded = false
        }
    }

    fun isLibraryReady(): Boolean = loaded

    fun loadModel(file: File, threads: Int = 4): Boolean {
        if (!loaded || !file.exists()) return false
        return nativeLoadModel(file.absolutePath, threads)
    }

    fun generate(prompt: String, maxTokens: Int = 256): String {
        if (!loaded) return "Xato: Native kutubxona yuklanmadi."
        return nativeGenerate(prompt, maxTokens)
    }

    fun unload() {
        if (loaded) nativeUnload()
    }

    private external fun nativeLoadModel(modelPath: String, threads: Int): Boolean
    private external fun nativeGenerate(prompt: String, maxTokens: Int): String
    private external fun nativeUnload()
}
