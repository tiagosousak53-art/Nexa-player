package com.nexa.play

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private var chooser: ValueCallback<Array<Uri>>? = null

    // Recebe posição/duração do PlayerActivity e repassa ao JavaScript (Continuar Assistindo)
    private val playerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val d = r.data ?: return@registerForActivityResult
            val pos = d.getLongExtra("pos", 0L)
            val dur = d.getLongExtra("dur", 0L)
            web.evaluateJavascript("window.nativeProgress&&nativeProgress($pos,$dur)", null)
        }

    // Seletor de arquivo para o botão "Arquivo M3U"
    private val picker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            chooser?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
            chooser = null
        }

    @Suppress("DEPRECATION")
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.setBackgroundColor(Color.parseColor("#0B0D14"))

        val st = web.settings
        st.javaScriptEnabled = true
        st.domStorageEnabled = true
        st.databaseEnabled = true
        st.allowFileAccess = true
        st.allowContentAccess = true
        st.allowFileAccessFromFileURLs = true
        st.allowUniversalAccessFromFileURLs = true
        st.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        st.mediaPlaybackRequiresUserGesture = false

        web.addJavascriptInterface(Bridge(), "AndroidPlayer")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url.toString()
                if (u.startsWith("file:///android_asset")) return false
                try {
                    val i = if (u.startsWith("intent:")) Intent.parseUri(u, Intent.URI_INTENT_SCHEME)
                    else Intent(Intent.ACTION_VIEW, request.url)
                    startActivity(i)
                } catch (_: Exception) {
                }
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                chooser?.onReceiveValue(null)
                chooser = callback
                picker.launch("*/*")
                return true
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("(window.nexaBack&&nexaBack())?'1':'0'") { r ->
                    if (r != "\"1\"") {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        if (savedInstanceState == null) web.loadUrl("file:///android_asset/index.html")
        else web.restoreState(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        web.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    private fun openNative(url: String, title: String, startMs: Long) {
        runOnUiThread {
            val i = Intent(this, PlayerActivity::class.java)
                .putExtra("url", url)
                .putExtra("title", title)
                .putExtra("start", startMs)
            playerLauncher.launch(i)
        }
    }

    // Interface chamada pelo JavaScript: window.AndroidPlayer.*
    inner class Bridge {
        @JavascriptInterface
        fun playVideo(url: String, title: String) {
            openNative(url, title, 0L)
        }

        @JavascriptInterface
        fun playVideoAt(url: String, title: String, startMs: Long) {
            openNative(url, title, startMs)
        }

        @JavascriptInterface
        fun playExternal(url: String) {
            runOnUiThread {
                try {
                    val v = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
                    startActivity(Intent.createChooser(v, "Abrir com"))
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Nenhum player externo encontrado", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
