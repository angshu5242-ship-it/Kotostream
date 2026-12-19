package com.kotostream.tv

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {

  companion object {
    private const val SITE_URL = "https://kotostream.dpdns.org/?source=tv&tv=1"
    private const val SITE_HOST = "kotostream.dpdns.org"
  }

  private lateinit var rootLayout: FrameLayout
  private lateinit var webView: WebView
  private lateinit var fullscreenContainer: FrameLayout
  private lateinit var errorContainer: LinearLayout
  private lateinit var retryBtn: Button

  private var customView: View? = null
  private var customViewCallback: WebChromeClient.CustomViewCallback? = null
  private var lastBackPressMs = 0L

  @Volatile private var isWatching = false

  inner class KotoTvBridge {
    @JavascriptInterface
    fun isTv(): Boolean = true

    @JavascriptInterface
    fun setWatchingState(
      watching: Boolean,
      title: String?,
      epNumber: Int,
      hasPrev: Boolean,
      hasNext: Boolean
    ) {
      isWatching = watching
      runOnUiThread {
        if (watching) {
          window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
      }
    }

    @JavascriptInterface
    fun enterPip() {
      // Dedicated TV interface plays inline fullscreen rather than mobile PiP
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    WindowCompat.setDecorFitsSystemWindows(window, false)
    hideSystemBarsForTv()

    rootLayout = FrameLayout(this).apply {
      setBackgroundColor(Color.parseColor("#080A0F"))
    }

    webView = WebView(this).apply {
      setBackgroundColor(Color.parseColor("#080A0F"))
      isFocusable = true
      isFocusableInTouchMode = true
      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        mediaPlaybackRequiresUserGesture = false
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        useWideViewPort = true
        loadWithOverviewMode = true
        textZoom = 100
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_DEFAULT
        
        // Performance optimizations for TV
        setRenderPriority(WebSettings.RenderPriority.HIGH)
        layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
        offscreenPreRaster = true
      }
      setLayerType(View.LAYER_TYPE_HARDWARE, null)
    }

    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)

    val bridge = KotoTvBridge()
    webView.addJavascriptInterface(bridge, "KotoNative")
    webView.addJavascriptInterface(bridge, "KotoAndroid")

    fullscreenContainer = FrameLayout(this).apply {
      setBackgroundColor(Color.BLACK)
      visibility = View.GONE
      isFocusable = false
    }

    errorContainer = buildErrorView()

    rootLayout.addView(
      webView,
      FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    )
    rootLayout.addView(
      fullscreenContainer,
      FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    )
    rootLayout.addView(
      errorContainer,
      FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    )

    setContentView(rootLayout)

    configureWebViewClients()
    setupTvBackHandler()

    if (savedInstanceState != null) {
      webView.restoreState(savedInstanceState)
    } else {
      webView.loadUrl(SITE_URL)
    }
    webView.requestFocus()
  }

  private fun hideSystemBarsForTv() {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.isAppearanceLightStatusBars = false
    controller.isAppearanceLightNavigationBars = false
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.systemBars())
  }

  private fun buildErrorView(): LinearLayout {
    val container = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(Color.parseColor("#080A0F"))
      setPadding(96, 72, 96, 72)
      visibility = View.GONE
    }
    val title = TextView(this).apply {
      text = "Unable to connect to KotoStream TV"
      setTextColor(Color.parseColor("#F1F5F9"))
      textSize = 24f
      gravity = Gravity.CENTER
    }
    val sub = TextView(this).apply {
      text = "Check your TV network connection and press OK to retry."
      setTextColor(Color.parseColor("#94A3B8"))
      textSize = 16f
      gravity = Gravity.CENTER
      setPadding(0, 18, 0, 36)
    }
    retryBtn = Button(this).apply {
      text = "Retry Connection"
      textSize = 16f
      isFocusable = true
      isFocusableInTouchMode = true
      setBackgroundColor(Color.parseColor("#2DD4BF"))
      setTextColor(Color.parseColor("#051317"))
      setPadding(42, 20, 42, 20)
      setOnClickListener {
        errorContainer.visibility = View.GONE
        webView.loadUrl(SITE_URL)
        webView.requestFocus()
      }
    }
    container.addView(title)
    container.addView(sub)
    container.addView(retryBtn)
    return container
  }

  private fun configureWebViewClients() {
    webView.webViewClient = object : WebViewClient() {
      override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val req = request ?: return false
        if (!req.isForMainFrame) return false
        val host = req.url?.host?.lowercase() ?: return false
        return host != SITE_HOST
      }

      override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        errorContainer.visibility = View.GONE
        CookieManager.getInstance().flush()
        webView.requestFocus()
      }

      override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
      ) {
        if (request?.isForMainFrame == true) {
          errorContainer.visibility = View.VISIBLE
          retryBtn.requestFocus()
        }
      }
    }

    webView.webChromeClient = object : WebChromeClient() {
      override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (customView != null) {
          callback?.onCustomViewHidden()
          return
        }
        customView = view
        customViewCallback = callback
        fullscreenContainer.addView(
          view,
          FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        fullscreenContainer.visibility = View.VISIBLE
        hideSystemBarsForTv()
      }

      override fun onHideCustomView() {
        val view = customView ?: return
        fullscreenContainer.removeView(view)
        fullscreenContainer.visibility = View.GONE
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        hideSystemBarsForTv()
        webView.requestFocus()
      }
    }
  }

  private fun setupTvBackHandler() {
    onBackPressedDispatcher.addCallback(
      this,
      object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          if (customView != null) {
            webView.webChromeClient?.onHideCustomView()
            return
          }
          if (errorContainer.visibility == View.VISIBLE) {
            finish()
            return
          }
          webView.evaluateJavascript(
            "(function(){ try { return window.__kotoTvBack ? Boolean(window.__kotoTvBack()) : false; } catch(e){ return false; } })();"
          ) { result ->
            if (result == "true") return@evaluateJavascript
            if (webView.canGoBack()) {
              webView.goBack()
            } else {
              val now = System.currentTimeMillis()
              if (now - lastBackPressMs < 2200L) {
                finish()
              } else {
                lastBackPressMs = now
                Toast.makeText(this@MainActivity, "Press Back again to exit KotoStream TV", Toast.LENGTH_SHORT).show()
              }
            }
          }
        }
      }
    )
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (event.action == KeyEvent.ACTION_DOWN) {
      when (event.keyCode) {
        KeyEvent.KEYCODE_SEARCH -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'/',bubbles:true}));",
            null
          )
          return true
        }
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'MediaPlayPause',keyCode:179,bubbles:true}));",
            null
          )
          return true
        }
        KeyEvent.KEYCODE_MEDIA_PLAY -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'MediaPlay',keyCode:415,bubbles:true}));",
            null
          )
          return true
        }
        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'MediaPause',keyCode:19,bubbles:true}));",
            null
          )
          return true
        }
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'MediaFastForward',keyCode:417,bubbles:true}));",
            null
          )
          return true
        }
        KeyEvent.KEYCODE_MEDIA_REWIND -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'MediaRewind',keyCode:412,bubbles:true}));",
            null
          )
          return true
        }
        KeyEvent.KEYCODE_MEDIA_NEXT -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'MediaTrackNext',bubbles:true}));",
            null
          )
          return true
        }
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
          webView.evaluateJavascript(
            "window.dispatchEvent(new KeyboardEvent('keydown',{key:'MediaTrackPrevious',bubbles:true}));",
            null
          )
          return true
        }
      }
    }
    return super.dispatchKeyEvent(event)
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      hideSystemBarsForTv()
      if (errorContainer.visibility != View.VISIBLE) {
        webView.requestFocus()
      }
    }
  }

  override fun onPause() {
    super.onPause()
    CookieManager.getInstance().flush()
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    webView.saveState(outState)
  }

  override fun onDestroy() {
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    webView.destroy()
    super.onDestroy()
  }
}
