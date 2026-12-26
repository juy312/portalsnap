
package net.sgransoft.portalsnap

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.webkit.*
import android.widget.*

class JeelizActivity : Activity() {

    private lateinit var webView: WebView

    private val baseUrl =
        "https://juy312.github.io/jeelizFaceFilter/demos/threejs/"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        webView = WebView(this)

        fun addButton(name: String, action: () -> Unit) {
            val button = Button(this).apply {
                text = name
                isAllCaps = false
                setOnClickListener { action() }
            }
            toolbar.addView(
                button,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

        addButton("Back") { finish() }
        addButton("Tiger") { loadFilter("tiger") }
        addButton("Dog") { loadFilter("dog_face") }
        addButton("Funny Face") { loadFilter("faceDeform") }

        layout.addView(toolbar)
        layout.addView(
            webView,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(layout)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode =
                WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                return url.scheme != "https" ||
                    url.host != "juy312.github.io" ||
                    !url.path.orEmpty()
                        .startsWith("/jeelizFaceFilter/")
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(
                request: PermissionRequest
            ) {
                runOnUiThread {
                    val origin = request.origin

                    if (
                        origin.scheme == "https" &&
                        origin.host == "juy312.github.io" &&
                        checkSelfPermission(Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED &&
                        request.resources.contains(
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE
                        )
                    ) {
                        request.grant(
                            arrayOf(
                                PermissionRequest.RESOURCE_VIDEO_CAPTURE
                            )
                        )
                    } else {
                        request.deny()
                    }
                }
            }
        }

        if (
            checkSelfPermission(Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            loadFilter("tiger")
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                100
            )
        }
    }

    private fun loadFilter(name: String) {
        webView.loadUrl("$baseUrl$name/")
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )

        if (
            requestCode == 100 &&
            grantResults.firstOrNull() ==
                PackageManager.PERMISSION_GRANTED
        ) {
            loadFilter("tiger")
        }
    }

    override fun onPause() {
        webView.onPause()
        webView.loadUrl("about:blank")
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()

        if (
            webView.url == "about:blank" &&
            checkSelfPermission(Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        ) {
            loadFilter("tiger")
        }
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }
}
