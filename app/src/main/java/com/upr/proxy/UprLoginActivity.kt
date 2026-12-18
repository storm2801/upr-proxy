package com.upr.proxy

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class UprLoginActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var txtStatus: TextView
    private var user: String = ""
    private var pass: String = ""
    private var loginDetected = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_upr_login)

        val prefs: SharedPreferences = SecurePrefs.get(this)
        user = prefs.getString("user", "") ?: ""
        pass = prefs.getString("password", "") ?: ""

        webView = findViewById(R.id.webView)
        progress = findViewById(R.id.progressLogin)
        txtStatus = findViewById(R.id.txtLoginStatus)

        findViewById<View>(R.id.btnCloseLogin).setOnClickListener { finish() }
        findViewById<View>(R.id.btnBackLogin).setOnClickListener { finish() }

        if (user.isEmpty() || pass.isEmpty()) {
            txtStatus.text = "⚠️ Faltan credenciales"
            Toast.makeText(this, "Guarda tu usuario y contraseña en la pantalla principal primero", Toast.LENGTH_LONG).show()
            return
        }

        // Configurar WebView
        val s: WebSettings = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

        // Cookies persistentes para mantener la sesión
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(v: WebView, url: String, icon: Bitmap?) {
                progress.visibility = View.VISIBLE
                L.i(TAG, "Cargando: $url")
            }

            override fun onPageFinished(v: WebView, url: String) {
                progress.visibility = View.GONE
                L.i(TAG, "Página cargada: $url")

                // Detectar login exitoso: la URL ya no es del portal
                if (!loginDetected && "upr-wifi.upr.edu.cu" !in url && "index.php?zone" !in url) {
                    loginDetected = true
                    txtStatus.text = "✅ Sesión iniciada"
                    Toast.makeText(this@UprLoginActivity, "✅ Sesión iniciada en la UPR", Toast.LENGTH_SHORT).show()
                    webView.postDelayed({
                        setResult(RESULT_OK)
                        finish()
                    }, 2000)
                    return
                }
                autofillCredentials()
            }

            override fun onReceivedSslError(v: WebView, handler: SslErrorHandler, error: SslError) {
                val url = error.url
                // Aceptar solo certificados de dominios .upr.edu.cu
                if (url != null && "upr.edu.cu" in url) {
                    handler.proceed()
                    L.w(TAG, "SSL aceptado (UPR): $url")
                } else {
                    handler.cancel()
                    L.e(TAG, "SSL rechazado: $url")
                }
            }
        }

        txtStatus.text = "Iniciar sesión UPR"
        webView.loadUrl(PORTAL_URL)
    }

    private fun autofillCredentials() {
        val u = jsEscape(user)
        val p = jsEscape(pass)

        val js = """
            (function() {
              function setVal(selectors, val) {
                for (var i = 0; i < selectors.length; i++) {
                  var el = document.querySelector(selectors[i]);
                  if (el && !el.value) {
                    el.value = val;
                    el.dispatchEvent(new Event('input', {bubbles: true}));
                    el.dispatchEvent(new Event('change', {bubbles: true}));
                    return true;
                  }
                }
                return false;
              }
              var userSel = ['input[name="auth_user"]','input[name="username"]','input[name="user"]','input[id="username"]','input[type="text"]'];
              var passSel = ['input[name="auth_pass"]','input[name="password"]','input[name="pass"]','input[id="password"]','input[type="password"]'];
              var uOk = setVal(userSel, $u);
              var pOk = setVal(passSel, $p);
              console.log('[UprLogin] user=' + uOk + ' pass=' + pOk);
              return uOk && pOk;
            })()
        """.trimIndent()

        webView.evaluateJavascript(js) { result -> L.i(TAG, "Autofill: $result") }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (this::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    companion object {
        private const val TAG = "UprLogin"
        private const val PORTAL_URL =
            "https://upr-wifi.upr.edu.cu:8003/index.php?zone=upr_wifi&redirurl=" +
            "http%3A%2F%2Fintranet.upr.edu.cu%2F"

        private fun jsEscape(s: String?): String {
            if (s == null) return "''"
            return "'" + s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029") + "'"
        }
    }
}
