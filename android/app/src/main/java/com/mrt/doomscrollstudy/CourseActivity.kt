package com.mrt.doomscrollstudy

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.util.Rational
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Course browser for the Autism Partnership Foundation 40-hour RBT training.
 *
 * The course stays on APF's own site: the student signs in with their own APF account inside this browser,
 * and APF keeps tracking their hours and certificate. Nothing from the course is copied into the app.
 * What this screen adds is a phone-friendly way to use it:
 *  - Phone fit: a mobile browser identity plus a small style sheet that keeps pages, players and tables
 *    inside the screen width. Desktop: the full desktop site, zoomed out to fit, for pages that need it.
 *  - Full-screen video (rotates to landscape), text size, rotation lock, screen stays on.
 *  - Stays signed in (cookies are kept) and reopens where you left off.
 *  - Pop-out video (picture-in-picture): the video keeps playing in a small window while you take notes in the
 *    study app or answer messages. The page stays open and visible in the window, so the course page keeps
 *    running (its timers and video progress continue). It runs in its own task, so the study app stays usable.
 */
class CourseActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private lateinit var bar: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var modeBtn: TextView
    private lateinit var rotateBtn: TextView
    private var fullView: View? = null
    private var fullCallback: WebChromeClient.CustomViewCallback? = null
    private val prefs by lazy { getSharedPreferences("course", Context.MODE_PRIVATE) }
    private var mobileUa = ""

    companion object {
        const val EXTRA_URL = "url"
        const val DEFAULT_URL = "https://courses.autismpartnershipfoundation.org/library"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

        /** Only APF course pages can be opened from the study app. */
        fun isCourseUrl(url: String?): Boolean {
            val u = try { Uri.parse(url ?: return false) } catch (_: Exception) { return false }
            val h = (u.host ?: "").lowercase()
            return u.scheme == "https" && (h == "autismpartnershipfoundation.org" || h.endsWith(".autismpartnershipfoundation.org"))
        }

        /** Keeps the course inside the phone's width without changing what it says. */
        private const val FIT_JS = """
(function(){
  if(!document.querySelector('meta[name=viewport]')){var m=document.createElement('meta');m.name='viewport';
    m.content='width=device-width, initial-scale=1';document.head&&document.head.appendChild(m);}
  if(document.getElementById('rbt-fit'))return;
  var s=document.createElement('style');s.id='rbt-fit';s.textContent=[
   'html,body{max-width:100vw!important;overflow-x:hidden!important;-webkit-text-size-adjust:100%!important}',
   'img,svg,canvas,video{max-width:100%!important;height:auto!important}',
   'iframe,embed,object{max-width:100%!important}',
   'iframe[src*="vimeo"],iframe[src*="youtube"],iframe[src*="wistia"],iframe[src*="player"],iframe[src*="video"]{width:100%!important;height:auto!important;aspect-ratio:16/9}',
   'table{display:block!important;overflow-x:auto!important;max-width:100%!important}',
   'pre,code{white-space:pre-wrap!important;word-break:break-word!important}',
   '[style*="width:"][style*="px"]{max-width:100%!important}',
   'button,a[role=button],input[type=submit],input[type=button]{min-height:44px}',
   'input,select,textarea{font-size:16px!important}'
  ].join('');
  (document.head||document.documentElement).appendChild(s);
})();"""
    }

    private val phoneMode get() = prefs.getBoolean("phone", true)

    /** Finds the biggest video on the page (a <video>, or a player iframe) and makes it fill the window.
     *  A player inside another site's iframe can't be reached by script, but its frame can be resized. */
    private val VIDEO_FILL_JS = """
(function(){
  var best=null,area=0;
  document.querySelectorAll('video,iframe,embed').forEach(function(el){
    var r=el.getBoundingClientRect(),a=r.width*r.height;
    var src=(el.currentSrc||el.src||'')+'';
    var isPlayer=el.tagName==='VIDEO'||/vimeo|youtube|wistia|player|video|kaltura|jwplayer|brightcove|loom/i.test(src);
    if(isPlayer&&a>area){area=a;best=el}
  });
  if(!best)return 'none';
  var s=document.getElementById('rbt-pip');
  if(!s){s=document.createElement('style');s.id='rbt-pip';(document.head||document.documentElement).appendChild(s)}
  s.textContent='.rbt-pip-video{position:fixed!important;inset:0!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;margin:0!important;z-index:2147483647!important;background:#000!important;object-fit:contain!important;transform:none!important}html.rbt-pip,html.rbt-pip body{overflow:hidden!important}';
  best.classList.add('rbt-pip-video');document.documentElement.classList.add('rbt-pip');
  if(best.tagName==='VIDEO'&&best.paused){try{best.play()}catch(e){}}
  return best.tagName;
})();"""
    private val VIDEO_UNFILL_JS = """
(function(){
  document.querySelectorAll('.rbt-pip-video').forEach(function(el){el.classList.remove('rbt-pip-video')});
  document.documentElement.classList.remove('rbt-pip');
})();"""

    private fun pipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        // Android 12+: going Home while the course is open pops the video out on its own.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setAutoEnterEnabled(prefs.getBoolean("autoPip", true)).setSeamlessResizeEnabled(true)
        return b.build()
    }

    private fun canPip() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun popOut() {
        if (!canPip()) {
            android.widget.Toast.makeText(this, "This phone doesn't support pop-out video.", android.widget.Toast.LENGTH_LONG).show(); return
        }
        val p = pipParams() ?: return
        try { enterPictureInPictureMode(p) } catch (_: Exception) {
            android.widget.Toast.makeText(this, "Turn on picture-in-picture for RBT Study in Android settings.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 8–11 have no auto-enter, so pop out here when leaving with Home.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && canPip() && prefs.getBoolean("autoPip", true)) popOut()
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(inPip, newConfig)
        if (inPip) {
            bar.visibility = View.GONE; progress.visibility = View.GONE
            if (fullView == null) web.evaluateJavascript(VIDEO_FILL_JS, null)
        } else {
            bar.visibility = if (fullView == null) View.VISIBLE else View.GONE
            web.evaluateJavascript(VIDEO_UNFILL_JS, null)
            web.onResume()
        }
    }

    private val inPip get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Report.installCrashHandler(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)   // lectures are long

        web = WebView(this)
        mobileUa = web.settings.userAgentString
        CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(web, true) }
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            loadsImagesAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            textZoom = prefs.getInt("textZoom", 100)
        }
        applyMode()
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                // Web pages (course, sign-in, video players) stay here; mail, phone and app links go out.
                if (u.scheme == "http" || u.scheme == "https") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
                return true
            }
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { progress.visibility = View.VISIBLE }
            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.GONE
                if (phoneMode) view.evaluateJavascript(FIT_JS, null)
                if (isCourseUrl(url)) prefs.edit().putString("last", url).apply()
                CookieManager.getInstance().flush()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progress.progress = p
                if (p > 60 && phoneMode) view.evaluateJavascript(FIT_JS, null)
            }
            override fun onShowCustomView(view: View, cb: CustomViewCallback) {   // full-screen video
                if (fullView != null) { cb.onCustomViewHidden(); return }
                fullView = view; fullCallback = cb
                root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                bar.visibility = View.GONE; web.visibility = View.GONE
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
            override fun onHideCustomView() { exitFullscreen() }
        }

        bar = toolbar()
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@CourseActivity, 4)))
            addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        root = FrameLayout(this).apply { addView(column) }
        setContentView(root)
        applyRotation()
        if (canPip()) pipParams()?.let { try { setPictureInPictureParams(it) } catch (_: Exception) {} }

        if (b != null) web.restoreState(b)
        else {
            val asked = intent.getStringExtra(EXTRA_URL)
            val last = prefs.getString("last", null)
            web.loadUrl(when {
                isCourseUrl(last) && (asked == null || asked == DEFAULT_URL) -> last!!   // pick up where you left off
                isCourseUrl(asked) -> asked!!
                else -> DEFAULT_URL
            })
        }
    }

    private fun toolbar(): LinearLayout {
        val c = this
        fun tb(label: String, desc: String, onClick: () -> Unit) = TextView(c).apply {
            text = label; textSize = 15f; setTextColor(Ui.INK); gravity = Gravity.CENTER
            minHeight = Ui.dp(c, 44); minWidth = Ui.dp(c, 44)
            setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6))
            background = Ui.round(c, Ui.P2, 12); contentDescription = desc
            isClickable = true; isFocusable = true; setOnClickListener { onClick() }
        }
        modeBtn = tb("", "Switch between phone fit and the desktop site") { togglePhone() }
        rotateBtn = tb("", "Lock the screen to landscape or let it turn") { toggleRotate() }
        updateLabels()
        val items = listOf(
            tb("✕ Close", "Back to studying") { finish() },
            tb("‹", "Back") { if (web.canGoBack()) web.goBack() },
            tb("⌂ Course", "My courses") { web.loadUrl(DEFAULT_URL) },
            tb("↻", "Reload") { web.reload() },
            tb("⧉ Pop out", "Pop the video out into a small window") { popOut() },
            modeBtn,
            tb("A−", "Smaller text") { zoom(-10) },
            tb("A+", "Bigger text") { zoom(10) },
            rotateBtn,
        )
        val strip = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6))
            items.forEachIndexed { i, v ->
                addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { if (i > 0) leftMargin = Ui.dp(c, 6) })
            }
        }
        return LinearLayout(c).apply {
            setBackgroundColor(Ui.BG)
            addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        }
    }

    private fun updateLabels() {
        modeBtn.text = if (phoneMode) "📱 Phone fit" else "🖥 Desktop"
        rotateBtn.text = if (prefs.getBoolean("landscape", false)) "⟲ Landscape" else "⟲ Auto"
    }

    private fun applyMode() {
        web.settings.apply {
            userAgentString = if (phoneMode) mobileUa else DESKTOP_UA
            useWideViewPort = !phoneMode       // desktop: lay out at full width, then zoom out to fit
            loadWithOverviewMode = !phoneMode
        }
    }

    private fun togglePhone() {
        prefs.edit().putBoolean("phone", !phoneMode).apply()
        applyMode(); updateLabels(); web.reload()
    }

    private fun zoom(step: Int) {
        val z = (web.settings.textZoom + step).coerceIn(70, 200)
        web.settings.textZoom = z
        prefs.edit().putInt("textZoom", z).apply()
    }

    private fun applyRotation() {
        requestedOrientation = if (prefs.getBoolean("landscape", false)) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun toggleRotate() {
        prefs.edit().putBoolean("landscape", !prefs.getBoolean("landscape", false)).apply()
        applyRotation(); updateLabels()
    }

    private fun exitFullscreen() {
        val v = fullView ?: return
        root.removeView(v); fullView = null
        fullCallback?.onCustomViewHidden(); fullCallback = null
        bar.visibility = View.VISIBLE; web.visibility = View.VISIBLE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        applyRotation()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); web.saveState(out) }
    // In the pop-out window the activity is "paused" but still on screen: keep the page and video running
    // (web.onPause() would stop the video). Timers are never paused (no pauseTimers()), so the course page's
    // own counter keeps going whenever the page is on screen, full size or popped out.
    override fun onPause() { super.onPause(); if (!inPip) web.onPause(); CookieManager.getInstance().flush() }
    override fun onResume() { super.onResume(); web.onResume() }
    override fun onStop() {
        super.onStop()
        // Closing the pop-out window (swiping it away) stops the activity: pause the video like leaving a page.
        web.onPause(); CookieManager.getInstance().flush()
    }
    override fun onStart() { super.onStart(); web.onResume() }
    override fun onDestroy() { web.destroy(); super.onDestroy() }

    @Deprecated("Back leaves full-screen video, then goes back a page")
    override fun onBackPressed() {
        when {
            fullView != null -> exitFullscreen()
            web.canGoBack() -> web.goBack()
            else -> super.onBackPressed()
        }
    }
}
