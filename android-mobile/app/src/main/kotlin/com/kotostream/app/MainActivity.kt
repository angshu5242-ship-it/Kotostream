package com.kotostream.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {

  companion object {
    private const val SITE_URL = "https://kotostream.dpdns.org"
    private const val SITE_HOST = "kotostream.dpdns.org"
    private const val ACTION_PIP_CONTROL = "com.kotostream.app.PIP_CONTROL"
    private const val EXTRA_CONTROL_TYPE = "control_type"
    private const val CONTROL_PREV = 1
    private const val CONTROL_NEXT = 2
  }

  private lateinit var rootLayout: FrameLayout
  private lateinit var webView: WebView
  private lateinit var fullscreenContainer: FrameLayout
  private lateinit var errorContainer: LinearLayout

  private var customView: View? = null
  private var customViewCallback: WebChromeClient.CustomViewCallback? = null

  @Volatile private var isWatching = false
  @Volatile private var watchingTitle = "KotoStream"
  @Volatile private var watchingEpisode = 1
  @Volatile private var hasPrevEp = false
  @Volatile private var hasNextEp = false

  private var topInset = 0
  private var bottomInset = 0
  private var leftInset = 0
  private var rightInset = 0

  private val pipReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (intent?.action != ACTION_PIP_CONTROL) return
      when (intent.getIntExtra(EXTRA_CONTROL_TYPE, 0)) {
        CONTROL_PREV -> {
          webView.evaluateJavascript("window.__kotoNativeAction && window.__kotoNativeAction('prev');", null)
        }
        CONTROL_NEXT -> {
          webView.evaluateJavascript("window.__kotoNativeAction && window.__kotoNativeAction('next');", null)
        }
      }
    }
  }

  inner class KotoJsBridge {
    @JavascriptInterface
    fun setWatchingState(
      watching: Boolean,
      title: String?,
      epNumber: Int,
      hasPrev: Boolean,
      hasNext: Boolean
    ) {
      isWatching = watching
      watchingTitle = title?.takeIf { it.isNotBlank() } ?: "KotoStream"
      watchingEpisode = epNumber
      hasPrevEp = hasPrev
      hasNextEp = hasNext
      runOnUiThread { updatePipParamsSafely() }
    }

    @JavascriptInterface
    fun enterPip() {
      runOnUiThread { enterPipMode() }
    }

    @JavascriptInterface
    fun isTv(): Boolean {
      val uiMode = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
      if (uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
      return packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    WindowCompat.setDecorFitsSystemWindows(window, false)
    val insetsController = WindowCompat.getInsetsController(window, window.decorView)
    insetsController.isAppearanceLightStatusBars = false
    insetsController.isAppearanceLightNavigationBars = false

    rootLayout = FrameLayout(this).apply {
      setBackgroundColor(Color.parseColor("#080A0F"))
    }

    webView = WebView(this).apply {
      setBackgroundColor(Color.parseColor("#080A0F"))
      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        mediaPlaybackRequiresUserGesture = false
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        useWideViewPort = true
        loadWithOverviewMode = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_DEFAULT
      }
    }

    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)

    val bridge = KotoJsBridge()
    webView.addJavascriptInterface(bridge, "KotoAndroid")
    webView.addJavascriptInterface(bridge, "KotoNative")

    fullscreenContainer = FrameLayout(this).apply {
      setBackgroundColor(Color.BLACK)
      visibility = View.GONE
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

    ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
      val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
      topInset = bars.top
      bottomInset = bars.bottom
      leftInset = bars.left
      rightInset = bars.right
      applyWebViewMargins()
      insets
    }

    rootLayout.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
      if (isInPictureInPictureMode && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) {
        notifyPipMetricsToWeb(true)
      }
    }

    configureWebViewClients()
    registerPipReceiver()
    setupBackHandler()

    if (savedInstanceState != null) {
      webView.restoreState(savedInstanceState)
    } else {
      webView.loadUrl(SITE_URL)
    }
  }

  private fun buildErrorView(): LinearLayout {
    val container = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(Color.parseColor("#080A0F"))
      setPadding(64, 64, 64, 64)
      visibility = View.GONE
    }
    val title = TextView(this).apply {
      text = "Unable to connect to KotoStream"
      setTextColor(Color.parseColor("#F1F5F9"))
      textSize = 18f
      gravity = Gravity.CENTER
    }
    val sub = TextView(this).apply {
      text = "Check your internet connection and tap Retry."
      setTextColor(Color.parseColor("#94A3B8"))
      textSize = 14f
      gravity = Gravity.CENTER
      setPadding(0, 16, 0, 32)
    }
    val retryBtn = Button(this).apply {
      text = "Retry"
      setBackgroundColor(Color.parseColor("#2DD4BF"))
      setTextColor(Color.parseColor("#051317"))
      setOnClickListener {
        errorContainer.visibility = View.GONE
        webView.reload()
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
        // Keep KotoStream app navigation inside WebView and block popup redirects in main frame
        return host != SITE_HOST
      }

      override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        errorContainer.visibility = View.GONE
        CookieManager.getInstance().flush()
        // Auto-detect watch pages even before React calls setWatchingState
        val isWatchRoute = Uri.parse(url ?: "").path?.startsWith("/watch/") == true
        if (!isWatchRoute && !isInPictureInPictureMode) {
          isWatching = false
          updatePipParamsSafely()
        }
      }

      override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
      ) {
        if (request?.isForMainFrame == true) {
          errorContainer.visibility = View.VISIBLE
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
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
      }

      override fun onHideCustomView() {
        val view = customView ?: return
        fullscreenContainer.removeView(view)
        fullscreenContainer.visibility = View.GONE
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
      }
    }
  }

  private fun setupBackHandler() {
    onBackPressedDispatcher.addCallback(
      this,
      object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          if (customView != null) {
            webView.webChromeClient?.onHideCustomView()
          } else if (webView.canGoBack()) {
            webView.goBack()
          } else {
            isEnabled = false
            onBackPressedDispatcher.onBackPressed()
          }
        }
      }
    )
  }

  private fun registerPipReceiver() {
    ContextCompat.registerReceiver(
      this,
      pipReceiver,
      IntentFilter(ACTION_PIP_CONTROL),
      ContextCompat.RECEIVER_NOT_EXPORTED
    )
  }

  private fun buildPipParams(): PictureInPictureParams {
    val prevIntent = PendingIntent.getBroadcast(
      this,
      CONTROL_PREV,
      Intent(ACTION_PIP_CONTROL).setPackage(packageName).putExtra(EXTRA_CONTROL_TYPE, CONTROL_PREV),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val nextIntent = PendingIntent.getBroadcast(
      this,
      CONTROL_NEXT,
      Intent(ACTION_PIP_CONTROL).setPackage(packageName).putExtra(EXTRA_CONTROL_TYPE, CONTROL_NEXT),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val prevAction = RemoteAction(
      Icon.createWithResource(this, android.R.drawable.ic_media_previous),
      "Prev Ep",
      "Previous Episode",
      prevIntent
    ).apply {
      isEnabled = hasPrevEp
    }

    val nextAction = RemoteAction(
      Icon.createWithResource(this, android.R.drawable.ic_media_next),
      "Next Ep",
      "Next Episode",
      nextIntent
    ).apply {
      isEnabled = hasNextEp
    }

    val builder = PictureInPictureParams.Builder()
      .setAspectRatio(Rational(16, 9))
      .setActions(listOf(prevAction, nextAction))

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      builder.setAutoEnterEnabled(isWatching)
      builder.setSeamlessResizeEnabled(true)
    }

    return builder.build()
  }

  private fun updatePipParamsSafely() {
    try {
      setPictureInPictureParams(buildPipParams())
    } catch (_: Exception) {
      // Ignore on unsupported devices
    }
  }

  private fun enterPipMode() {
    if (isInPictureInPictureMode) return
    try {
      enterPictureInPictureMode(buildPipParams())
    } catch (_: Exception) {
      // Ignore if device restricts PiP
    }
  }

  private fun applyWebViewMargins() {
    val lp = webView.layoutParams as? FrameLayout.LayoutParams ?: return
    if (isInPictureInPictureMode || customView != null) {
      lp.setMargins(0, 0, 0, 0)
    } else {
      lp.setMargins(leftInset, topInset, rightInset, bottomInset)
    }
    webView.layoutParams = lp
  }

  private fun notifyPipMetricsToWeb(inPip: Boolean) {
    rootLayout.post {
      val density = resources.displayMetrics.density.coerceAtLeast(1f)
      val dpW = rootLayout.width / density
      val dpH = rootLayout.height / density
      if (inPip) {
        webView.scrollTo(0, 0)
      }
      webView.evaluateJavascript(
        "window.__kotoNativePipChanged && window.__kotoNativePipChanged($inPip, $dpW, $dpH);",
        null
      )
    }
  }

  override fun onUserLeaveHint() {
    super.onUserLeaveHint()
    if (isWatching && !isInPictureInPictureMode) {
      enterPipMode()
    }
  }

  override fun onPictureInPictureModeChanged(
    isInPictureInPictureMode: Boolean,
    newConfig: Configuration
  ) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    applyWebViewMargins()
    notifyPipMetricsToWeb(isInPictureInPictureMode)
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
    try {
      unregisterReceiver(pipReceiver)
    } catch (_: Exception) {
      // Ignore
    }
    webView.destroy()
    super.onDestroy()
  }
}
