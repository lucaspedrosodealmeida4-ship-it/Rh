package com.chessai

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import org.json.JSONArray
import org.json.JSONObject
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var web: WebView
    private val captureRequestCode = 7401

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.allowContentAccess = true
        web.addJavascriptInterface(AppBridge(), "ChessNative")
        web.webViewClient = WebViewClient()
        web.webChromeClient = WebChromeClient()
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    inner class AppBridge {
        @JavascriptInterface
        fun enableFloatingBubble(): String {
            if (!Settings.canDrawOverlays(this@MainActivity)) {
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Permita 'Sobrepor a outros apps' para ativar a bolinha.", Toast.LENGTH_LONG).show()
                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    startActivity(intent)
                }
                return "permission"
            }
            runOnUiThread {
                startService(Intent(this@MainActivity, FloatingBubbleService::class.java))
                Toast.makeText(this@MainActivity, "Bolinha flutuante ativada.", Toast.LENGTH_SHORT).show()
            }
            return "started"
        }

        @JavascriptInterface
        fun disableFloatingBubble(): String {
            runOnUiThread {
                stopService(Intent(this@MainActivity, FloatingBubbleService::class.java))
                Toast.makeText(this@MainActivity, "Bolinha desativada.", Toast.LENGTH_SHORT).show()
            }
            return "stopped"
        }

        @JavascriptInterface
        fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this@MainActivity)

        @JavascriptInterface
        fun getInstalledApps(): String {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = if (Build.VERSION.SDK_INT >= 33) {
                packageManager.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(launcher, 0)
            }
            val result = JSONArray()
            apps.sortedBy { it.loadLabel(packageManager).toString().lowercase() }.forEach { info ->
                val item = JSONObject()
                item.put("name", info.loadLabel(packageManager).toString())
                item.put("package", info.activityInfo.packageName)
                result.put(item)
            }
            return result.toString()
        }

        @JavascriptInterface
        fun openInstalledApp(packageName: String): Boolean {
            return try {
                val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return false
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                true
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun requestScreenCapture(): String {
            runOnUiThread {
                val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(manager.createScreenCaptureIntent(), captureRequestCode)
            }
            return "requested"
        }

        @JavascriptInterface
        fun stopScreenCapture(): String {
            runOnUiThread {
                val stop = Intent(this@MainActivity, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP)
                startService(stop)
            }
            return "stopping"
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequestCode) {
            if (resultCode == RESULT_OK && data != null) {
                val service = Intent(this, ScreenCaptureService::class.java).apply {
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(ScreenCaptureService.EXTRA_DATA, data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service) else startService(service)
                Toast.makeText(this, "Captura autorizada. A notificação permite parar.", Toast.LENGTH_LONG).show()
                web.evaluateJavascript("captureStatus('Captura da tela ativa. Próxima etapa: reconhecer o tabuleiro.');", null)
            } else {
                web.evaluateJavascript("captureStatus('Permissão de captura cancelada.');", null)
            }
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}