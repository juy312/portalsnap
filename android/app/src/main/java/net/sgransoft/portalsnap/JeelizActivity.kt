
package net.sgransoft.portalsnap

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.os.Environment
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.webkit.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONTokener
import java.io.File
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

class JeelizActivity : Activity() {

    private val baseUrl =
        "https://juy312.github.io/jeelizFaceFilter/"

    private lateinit var webView: WebView
    private lateinit var filterRow: LinearLayout
    private lateinit var categoryRow: LinearLayout
    private lateinit var status: TextView
    private lateinit var shutter: TextView

    private var filters = JSONArray()
    private var category = "All"
    private var selectedId = ""
    private var selectedPath = ""
    private var syncing = false
    private var capturing = false
    private var paused = false

    private val purple = Color.rgb(112, 65, 205)
    private val dark = Color.rgb(30, 32, 43)

    private val prefs by lazy {
        getSharedPreferences("jeeliz", MODE_PRIVATE)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, radius: Int = 18) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun button(
        title: String,
        color: Int,
        size: Float = 20f,
        action: () -> Unit
    ) = TextView(this).apply {
        text = title
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(color)
        setPadding(dp(12), dp(4), dp(12), dp(4))
        setOnClickListener { action() }
    }

    private fun immersive() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        immersive()

        selectedId = prefs.getString("selected", "tiger") ?: "tiger"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val toolbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(dark)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        toolbar.addView(
            button("‹ Back", dark) { finish() },
            LinearLayout.LayoutParams(dp(110), dp(52))
        )

        status = TextView(this).apply {
            text = "JEELIZ AR"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }

        toolbar.addView(
            status,
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        toolbar.addView(
            button("↻ Sync", purple) { syncFilters() },
            LinearLayout.LayoutParams(dp(120), dp(52))
        )

        root.addView(toolbar)

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        root.addView(
            webView,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        categoryRow = LinearLayout(this).apply {
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }

        root.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                setBackgroundColor(dark)
                addView(categoryRow)
            }
        )

        val bottom = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(dark)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        filterRow = LinearLayout(this)

        bottom.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(filterRow)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        shutter = button("📸", Color.rgb(210, 55, 105), 38f) {
            capturePhoto()
        }

        shutter.background = rounded(
            Color.rgb(210, 55, 105), 48
        )

        bottom.addView(
            shutter,
            LinearLayout.LayoutParams(dp(96), dp(96)).apply {
                leftMargin = dp(12)
            }
        )

        root.addView(bottom)
        setContentView(root)

        setupWebView()

        val cached = prefs.getString("filters", null)

        if (cached != null) {
            try {
                filters = JSONArray(cached)
                rebuildCategories()
                rebuildFilters()
                openSelected()
            } catch (_: Exception) {}
        }

        syncFilters()
    }

    private fun setupWebView() {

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
    }

    private fun syncFilters() {

        if (syncing) return
        syncing = true
        status.text = "Syncing filters..."

        Thread {
            try {
                val connection = URL(
                    "${baseUrl}filters.json?t=${System.currentTimeMillis()}"
                ).openConnection() as HttpsURLConnection

                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.useCaches = false

                val data = try {
                    connection.inputStream.bufferedReader().use {
                        it.readText()
                    }
                } finally {
                    connection.disconnect()
                }

                val updated = JSONArray(data)

                require(updated.length() > 0)

                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread

                    syncing = false
                    filters = updated

                    prefs.edit()
                        .putString("filters", data)
                        .apply()

                    rebuildCategories()
                    rebuildFilters()
                    openSelected()

                    status.text = "JEELIZ · ${filters.length()} filters"
                }

            } catch (_: Exception) {

                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread

                    syncing = false
                    status.text = "Sync unavailable"
                    toast("Using cached filters if available")
                }
            }
        }.start()
    }

    private fun rebuildCategories() {

        categoryRow.removeAllViews()

        val categories = linkedSetOf("All")

        for (i in 0 until filters.length()) {
            categories.add(
                filters.getJSONObject(i)
                    .optString("category", "Other")
            )
        }

        if (category !in categories) category = "All"

        for (name in categories) {

            val item = button(
                name,
                if (name == category) purple else dark,
                18f
            ) {
                category = name
                rebuildCategories()
                rebuildFilters()
            }

            categoryRow.addView(
                item,
                LinearLayout.LayoutParams(-2, dp(42)).apply {
                    rightMargin = dp(8)
                }
            )
        }
    }

    private fun rebuildFilters() {

        filterRow.removeAllViews()

        for (i in 0 until filters.length()) {

            val f = filters.getJSONObject(i)
            val id = f.optString("id")
            val name = f.optString("name")
            val emoji = f.optString("emoji", "✨")
            val group = f.optString("category", "Other")
            val path = f.optString("path")

            if (category != "All" && category != group) continue

            val chip = button(
                "$emoji\n$name",
                if (id == selectedId) purple else Color.rgb(55, 58, 73),
                22f
            ) {
                selectFilter(id, path)
            }

            filterRow.addView(
                chip,
                LinearLayout.LayoutParams(dp(115), dp(96)).apply {
                    rightMargin = dp(10)
                }
            )
        }
    }

    private fun openSelected() {

        if (filters.length() == 0) return

        var index = 0

        for (i in 0 until filters.length()) {
            if (filters.getJSONObject(i).optString("id") == selectedId) {
                index = i
                break
            }
        }

        val f = filters.getJSONObject(index)

        selectFilter(
            f.optString("id"),
            f.optString("path")
        )
    }

    private fun selectFilter(id: String, path: String) {

        if (!path.startsWith("demos/") ||
            path.contains("..") ||
            path.contains(":") ||
            path.contains("\\")
        ) {
            toast("Invalid filter path")
            return
        }

        val changed = selectedPath != path

        selectedId = id
        selectedPath = path

        prefs.edit()
            .putString("selected", id)
            .apply()

        rebuildFilters()

        if (paused) return

        if (
            checkSelfPermission(Manifest.permission.CAMERA) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                100
            )
            return
        }

        if (changed || webView.url == null ||
            webView.url == "about:blank"
        ) {
            webView.loadUrl(baseUrl + path)
        }
    }

    private fun capturePhoto() {

        if (capturing) return

        if (
            checkSelfPermission(
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                101
            )
            return
        }

        capturing = true
        shutter.alpha = 0.5f

        webView.evaluateJavascript(
            """
            (function() {
                if (typeof window.portalCapture === 'function') {
                    return window.portalCapture();
                }
                return null;
            })();
            """.trimIndent()
        ) { result ->

            try {
                val decoded = JSONTokener(result).nextValue()

                if (decoded !is String ||
                    !decoded.startsWith("data:image/jpeg;base64,")
                ) {
                    finishCapture()
                    toast("Capture not supported by this filter yet")
                    return@evaluateJavascript
                }

                Thread {
                    try {
                        val bytes = Base64.decode(
                            decoded.substringAfter(","),
                            Base64.DEFAULT
                        )

                        val folder = File(
                            Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_PICTURES
                            ),
                            "PortalSnap"
                        )

                        folder.mkdirs()

                        val time = SimpleDateFormat(
                            "yyyyMMdd_HHmmss_SSS",
                            Locale.US
                        ).format(Date())

                        val file = File(
                            folder,
                            "Jeeliz_$time.jpg"
                        )

                        file.writeBytes(bytes)

                        MediaScannerConnection.scanFile(
                            this,
                            arrayOf(file.absolutePath),
                            arrayOf("image/jpeg"),
                            null
                        )

                        runOnUiThread {
                            finishCapture()
                            toast("Photo saved ✓")
                        }

                    } catch (_: Exception) {
                        runOnUiThread {
                            finishCapture()
                            toast("Could not save photo")
                        }
                    }
                }.start()

            } catch (_: Exception) {
                finishCapture()
                toast("Capture failed")
            }
        }
    }

    private fun finishCapture() {
        capturing = false
        shutter.alpha = 1f
    }

    private fun toast(message: String) {
        Toast.makeText(
            this, message, Toast.LENGTH_SHORT
        ).show()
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
            grantResults.firstOrNull() !=
                PackageManager.PERMISSION_GRANTED
        ) return

        when (requestCode) {
            100 -> {
                if (selectedPath.isNotEmpty()) {
                    webView.loadUrl(baseUrl + selectedPath)
                }
            }
            101 -> capturePhoto()
        }
    }

    override fun onResume() {
        super.onResume()
        paused = false
        immersive()
        webView.onResume()

        if (selectedPath.isNotEmpty() &&
            webView.url == "about:blank" &&
            checkSelfPermission(Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        ) {
            webView.loadUrl(baseUrl + selectedPath)
        }
    }

    override fun onPause() {
        paused = true
        webView.onPause()
        webView.loadUrl("about:blank")
        super.onPause()
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }
}
