package com.phoenix.dualcore

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var modelFile: File? = null
    private var isModelLoaded = false

    private val pickGgufLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        importAndLoadModel(uri)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            addJavascriptInterface(PhoenixBridge(), "PhoenixAndroid")
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(webView)
    }

    private fun importAndLoadModel(uri: Uri) {
        sendStatus("Model fayli tayyorlanmoqda (1.07 GB)...")
        ioExecutor.execute {
            try {
                val modelsDir = File(filesDir, "models").apply { mkdirs() }
                val targetFile = File(modelsDir, "active_model.gguf")

                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(1024 * 256)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                } ?: throw IllegalStateException("Fayl oqimi ochilmadi")

                val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
                val ok = LlamaBridge.loadModel(targetFile, cores)
                modelFile = targetFile
                isModelLoaded = ok

                if (ok) {
                    sendStatus("OFFLINE READY: ${targetFile.length() / (1024 * 1024)} MB")
                } else {
                    sendStatus("Xato: GGUF model yuklanmadi.")
                }
            } catch (e: Exception) {
                isModelLoaded = false
                sendStatus("Xato: ${e.message ?: "Noma'lum xatolik"}")
            }
        }
    }

    private fun sendStatus(msg: String) {
        val safe = msg.replace("\\", "\\\\").replace("'", "\\'")
        runOnUiThread {
            webView.evaluateJavascript("window.onPhoenixStatus('$safe');", null)
        }
    }

    private fun sendReply(msg: String) {
        val safe = msg.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        runOnUiThread {
            webView.evaluateJavascript("window.onPhoenixReply('$safe');", null)
        }
    }

    inner class PhoenixBridge {
        @JavascriptInterface
        fun pickModel() {
            runOnUiThread {
                pickGgufLauncher.launch(arrayOf("*/*"))
            }
        }

        @JavascriptInterface
        fun askOffline(prompt: String) {
            if (!isModelLoaded) {
                sendReply("Avval GGUF model faylini tanlang (qwen2.5-1.5b-instruct-q4_0.gguf).")
                return
            }
            sendStatus("Oflayn yadro o‘ylamoqda...")
            ioExecutor.execute {
                val reply = LlamaBridge.generate(prompt, 256)
                sendStatus("OFFLINE READY")
                sendReply(reply)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.execute {
            LlamaBridge.unload()
        }
        ioExecutor.shutdown()
    }
}
