package com.phoenix.dualcore

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Environment
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.*
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
        }
        webView.webViewClient = WebViewClient()
        webView.addJavascriptInterface(DualCoreBridge(), "DualCore")
        webView.loadUrl("file:///android_asset/index.html")
    }

    inner class DualCoreBridge {

        // 1-YADRO (Lokal LLM) + 2-YADRO (Sculta 3D) boshqaruvchisi
        @JavascriptInterface
        fun askDualCore(userPrompt: String, mode: String) {
            scope.launch {
                val nativeDir = applicationInfo.nativeLibraryDir
                val llamaBin = File(nativeDir, "libllama_cli.so")
                val scultaBin = File(nativeDir, "libsculta.so")

                // Model faylini tekshirish (Download papkasida yoki ilova ichida)
                val modelFile = findGgufModel()
                if (modelFile == null) {
                    sendToWeb("onError", "Oflayn model (.gguf) topilmadi! Telefondagi Download papkasiga istalgan .gguf model (masalan qwen2.5-1.5b.gguf) tashlang.")
                    return@launch
                }

                try {
                    if (mode == "3d") {
                        // 1-YADRO: So'rovdan Sculta 3D buyruqlarini generatsiya qiladi
                        val systemInstruction = """
                            You are a 3D CAD generator for Sculta engine.
                            Output ONLY valid Sculta scene script without markdown or explanation.
                            Use primitives (box, sphere, cylinder, cone, union, difference) to build: $userPrompt
                        """.trimIndent()

                        val scultaScript = runLlama(llamaBin, modelFile, systemInstruction)
                        val scriptFile = File(cacheDir, "scene.sculta")
                        val outGlb = File(cacheDir, "model.glb")
                        scriptFile.writeText(scultaScript)

                        // 2-YADRO: Sculta Rust dvigateli scriptni .glb 3D modelga aylantiradi
                        if (scultaBin.exists()) {
                            val proc = ProcessBuilder(
                                scultaBin.absolutePath,
                                "build",
                                scriptFile.absolutePath,
                                "-o",
                                outGlb.absolutePath
                            ).redirectErrorStream(true).start()
                            proc.waitFor()
                        }

                        if (outGlb.exists()) {
                            val glbBase64 = Base64.encodeToString(outGlb.readBytes(), Base64.NO_WRAP)
                            sendToWeb("on3DReady", glbBase64)
                        } else {
                            sendToWeb("onTextReply", "1-yadro kodi:\n$scultaScript\n\n(Eslatma: Sculta binary CLI parametrlari tekshirilmoqda)")
                        }
                    } else {
                        // Oddiy 100% oflayn suhbat / kod yozish rejimi
                        val reply = runLlama(llamaBin, modelFile, userPrompt)
                        sendToWeb("onTextReply", reply)
                    }
                } catch (e: Exception) {
                    sendToWeb("onError", "Xatolik: ${e.message}")
                }
            }
        }

        private fun runLlama(bin: File, model: File, prompt: String): String {
            if (!bin.exists()) return "libllama_cli.so topilmadi."
            val pb = ProcessBuilder(
                bin.absolutePath,
                "-m", model.absolutePath,
                "-p", prompt,
                "-n", "512",
                "--temp", "0.6",
                "-no-cnv"
            )
            pb.redirectErrorStream(true)
            val process = pb.start()
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor()
            return output.substringAfter(prompt).trim().ifEmpty { output.trim() }
        }

        private fun findGgufModel(): File? {
            val dirs = listOf(
                filesDir,
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            )
            for (dir in dirs) {
                val found = dir?.listFiles()?.firstOrNull { it.name.endsWith(".gguf", ignoreCase = true) }
                if (found != null) return found
            }
            return null
        }

        private fun sendToWeb(callback: String, payload: String) {
            val escaped = payload
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "")
            runOnUiThread {
                webView.evaluateJavascript("window.$callback(\"$escaped\")", null)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
