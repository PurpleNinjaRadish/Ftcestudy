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
import android.webkit.WebResourceResponse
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
 *  - Video mode: the video fills the screen and everything else on the page (ads included) is hidden;
 *    Pop out always goes through it, and full-screen video has its own Pop out button.
 *  - Ad and pop-up blocking for well-known ad networks (can be turned off), so pages load faster.
 *  - Audio keeps playing with the screen locked (CourseAudioService), with a notification to stop it.
 */
class CourseActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private lateinit var bar: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var modeBtn: TextView
    private lateinit var rotateBtn: TextView
    private lateinit var adsBtn: TextView
    private lateinit var lockBtn: TextView
    private lateinit var overlay: LinearLayout
    private var videoMode = false
    @Volatile private var blockAds = true
    private var fullView: View? = null
    private var fullCallback: WebChromeClient.CustomViewCallback? = null
    private val prefs by lazy { getSharedPreferences("course", Context.MODE_PRIVATE) }
    private var mobileUa = ""

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_STOP_AUDIO = "stopAudio"

        /** Well-known ad, pop-up and ad-tracking networks. Video players and the course itself are never listed. */
        private val AD_HOSTS = setOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
            "pagead2.googlesyndication.com", "imasdk.googleapis.com", "googletagservices.com",
            "amazon-adsystem.com", "adnxs.com", "rubiconproject.com", "pubmatic.com", "openx.net", "criteo.com",
            "criteo.net", "taboola.com", "outbrain.com", "moatads.com", "adsrvr.org", "casalemedia.com",
            "indexww.com", "3lift.com", "sharethrough.com", "smartadserver.com", "teads.tv", "media.net",
            "yieldmo.com", "gumgum.com", "adform.net", "bidswitch.net", "lijit.com", "sovrn.com", "33across.com",
            "spotxchange.com", "springserve.com", "revcontent.com", "mgid.com", "propellerads.com", "popads.net",
            "popcash.net", "exoclick.com", "adcash.com", "zedo.com", "adsterra.com", "hilltopads.net",
            "onclickads.net", "trafficjunky.net", "advertising.com", "adroll.com", "quantserve.com",
            "scorecardresearch.com", "serving-sys.com", "flashtalking.com", "contextweb.com", "yieldlab.net",
            "adtech.de", "admixer.net", "undertone.com", "inmobi.com", "applovin.com", "unityads.unity3d.com",
        )
        fun isAdHost(host: String?): Boolean {
            var h = (host ?: return false).lowercase()
            while (true) {
                if (h in AD_HOSTS) return true
                val dot = h.indexOf('.'); if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false
                h = h.substring(dot + 1)
            }
        }

        /** Hides the boxes ad networks leave behind on a page. */
        private const val AD_CSS_JS = """
(function(){
  if(document.getElementById('rbt-ads'))return;
  var s=document.createElement('style');s.id='rbt-ads';s.textContent=[
   'ins.adsbygoogle','.adsbygoogle','[id^="google_ads"]','[id^="div-gpt-ad"]','[id*="taboola"]','[class*="taboola"]',
   '[id*="outbrain"]','[class*="OUTBRAIN"]','iframe[src*="doubleclick"]','iframe[src*="googlesyndication"]',
   'iframe[src*="amazon-adsystem"]','[aria-label="Advertisement"]','[data-ad-slot]','[data-google-query-id]'
  ].join(',')+'{display:none!important}';
  (document.head||document.documentElement).appendChild(s);
})();"""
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
  s.textContent='.rbt-pip-video{position:fixed!important;inset:0!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;margin:0!important;z-index:2147483647!important;background:#000!important;object-fit:contain!important;transform:none!important}'
   +'html.rbt-pip,html.rbt-pip body{overflow:hidden!important;background:#000!important}'
   +'html.rbt-pip *{visibility:hidden!important}html.rbt-pip .rbt-pip-video,html.rbt-pip .rbt-pip-video *{visibility:visible!important}'
   +'.rbt-pip-anc{transform:none!important;filter:none!important;contain:none!important;perspective:none!important;will-change:auto!important}';
  for(var a=best.parentElement;a;a=a.parentElement)a.classList.add('rbt-pip-anc');
  best.classList.add('rbt-pip-video');document.documentElement.classList.add('rbt-pip');window.scrollTo(0,0);
  if(best.tagName==='VIDEO'&&best.paused){try{best.play()}catch(e){}}
  return best.tagName;
})();"""
    private val VIDEO_UNFILL_JS = """
(function(){
  document.querySelectorAll('.rbt-pip-video').forEach(function(el){el.classList.remove('rbt-pip-video')});
  document.querySelectorAll('.rbt-pip-anc').forEach(function(el){el.classList.remove('rbt-pip-anc')});
  document.documentElement.classList.remove('rbt-pip');
})();"""

    private fun pipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        // Android 12+: going Home while the course is open pops the video out on its own.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setAutoEnterEnabled(videoMode || fullView != null).setSeamlessResizeEnabled(true)
        return b.build()
    }

    private fun canPip() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun refreshPipParams() { if (canPip()) pipParams()?.let { try { setPictureInPictureParams(it) } catch (_: Exception) {} } }

    /** Video fills the whole screen; the rest of the page (ads included) is hidden. */
    private fun enterVideoMode(then: (() -> Unit)? = null) {
        if (fullView != null) { refreshPipParams(); then?.invoke(); return }   // the player's own full screen already
        web.evaluateJavascript(VIDEO_FILL_JS) { r ->
            if (r?.contains("none") == true) {
                android.widget.Toast.makeText(this, "No video on this page yet. Start the lesson video first.", android.widget.Toast.LENGTH_LONG).show()
                return@evaluateJavascript
            }
            videoMode = true
            bar.visibility = View.GONE; progress.visibility = View.GONE
            immersive(true)
            if (!inPip) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            showOverlay(); refreshPipParams()
            then?.let { f -> web.postDelayed({ f() }, 350) }   // let it lay out full screen before popping out
        }
    }

    private fun exitVideoMode() {
        if (!videoMode) return
        videoMode = false
        web.evaluateJavascript(VIDEO_UNFILL_JS, null)
        bar.visibility = View.VISIBLE
        immersive(false); applyRotation(); showOverlay(); refreshPipParams()
    }

    private fun immersive(on: Boolean) {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (on) View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            else View.SYSTEM_UI_FLAG_VISIBLE
    }

    /** Pop out / Exit buttons floating over a full-screen video. */
    private fun showOverlay() {
        overlay.visibility = if ((videoMode || fullView != null) && !inPip) View.VISIBLE else View.GONE
        overlay.bringToFront()
    }

    private fun popOut() = enterVideoMode { enterPip() }

    private fun enterPip() {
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && canPip() && (videoMode || fullView != null)) enterPip()
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(inPip, newConfig)
        if (inPip) {
            bar.visibility = View.GONE; progress.visibility = View.GONE
            if (fullView == null) { web.evaluateJavascript(VIDEO_FILL_JS, null); videoMode = true }
        } else {
            // Back from the small window: stay on the full-screen video; "Exit video" returns to the page.
            leftPip = true   // cleared by onResume if it was expanded; still set in onStop if it was swiped away
            web.onResume()
            if (videoMode) web.evaluateJavascript(VIDEO_FILL_JS, null)
        }
        showOverlay()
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
            javaScriptCanOpenWindowsAutomatically = false   // no pop-up windows
            setSupportMultipleWindows(false)                // "new window" links open here instead
        }
        blockAds = prefs.getBoolean("blockAds", true)
        applyMode()
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                // Web pages (course, sign-in, video players) stay here; mail, phone and app links go out.
                if (blockAds && isAdHost(u.host)) return true      // ad redirects and pop-unders go nowhere
                if (u.scheme == "http" || u.scheme == "https") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
                return true
            }
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                // Ad requests get an empty answer instead of loading (faster pages, nothing pops up).
                if (blockAds && !req.isForMainFrame && isAdHost(req.url.host))
                    return WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                return null
            }
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (videoMode) exitVideoMode()
                if (!inPip) progress.visibility = View.VISIBLE
            }
            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.GONE
                if (phoneMode) view.evaluateJavascript(FIT_JS, null)
                if (blockAds) view.evaluateJavascript(AD_CSS_JS, null)
                if (isCourseUrl(url)) prefs.edit().putString("last", url).apply()
                CookieManager.getInstance().flush()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progress.progress = p
                if (p > 60 && phoneMode) view.evaluateJavascript(FIT_JS, null)
                if (p > 60 && blockAds) view.evaluateJavascript(AD_CSS_JS, null)
            }
            override fun onShowCustomView(view: View, cb: CustomViewCallback) {   // full-screen video
                if (fullView != null) { cb.onCustomViewHidden(); return }
                fullView = view; fullCallback = cb
                root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                bar.visibility = View.GONE; web.visibility = View.GONE
                if (!inPip) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                immersive(true); showOverlay(); refreshPipParams()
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
        overlay = videoOverlay()
        root = FrameLayout(this).apply {
            addView(column)
            addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END).apply { topMargin = Ui.dp(this@CourseActivity, 12); rightMargin = Ui.dp(this@CourseActivity, 12) })
        }
        setContentView(root)
        applyRotation()
        refreshPipParams()
        if (intent.getBooleanExtra(EXTRA_STOP_AUDIO, false)) stopAudio()
        // Android 13+: allow the "Course is playing" notification (the lock-screen audio still works without it).
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
            && !prefs.getBoolean("askedNotif", false)) {
            prefs.edit().putBoolean("askedNotif", true).apply()
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 7)
        }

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

    private fun videoOverlay(): LinearLayout {
        val c = this
        fun ob(label: String, desc: String, onClick: () -> Unit) = TextView(c).apply {
            text = label; textSize = 15f; setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER
            minHeight = Ui.dp(c, 44); setPadding(Ui.dp(c, 14), Ui.dp(c, 6), Ui.dp(c, 14), Ui.dp(c, 6))
            background = Ui.round(c, 0x99000000.toInt(), 22); contentDescription = desc
            isClickable = true; isFocusable = true; setOnClickListener { onClick() }
        }
        return LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; visibility = View.GONE; alpha = 0.85f
            addView(ob("⧉ Pop out", "Pop the video out into a small window") { enterPip() })
            addView(ob("✕ Exit video", "Back to the course page") {
                if (fullView != null) exitFullscreen() else exitVideoMode()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = Ui.dp(c, 8) })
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
        adsBtn = tb("", "Turn ad blocking on or off") {
            blockAds = !blockAds; prefs.edit().putBoolean("blockAds", blockAds).apply(); updateLabels(); web.reload()
        }
        lockBtn = tb("", "Keep the audio playing when the phone locks") {
            prefs.edit().putBoolean("lockAudio", !prefs.getBoolean("lockAudio", true)).apply(); updateLabels()
        }
        updateLabels()
        val items = listOf(
            tb("✕ Close", "Back to studying") { finish() },
            tb("‹", "Back") { if (web.canGoBack()) web.goBack() },
            tb("⌂ Course", "My courses") { web.loadUrl(DEFAULT_URL) },
            tb("↻", "Reload") { web.reload() },
            tb("⛶ Video", "Show only the video, full screen") { enterVideoMode() },
            tb("⧉ Pop out", "Full-screen video, then pop it out into a small window") { popOut() },
            adsBtn,
            lockBtn,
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
        adsBtn.text = if (blockAds) "🛡 Ads blocked" else "🛡 Ads allowed"
        lockBtn.text = if (prefs.getBoolean("lockAudio", true)) "🔒 Audio on lock" else "🔒 Pause on lock"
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
        web.visibility = View.VISIBLE
        if (videoMode) { web.evaluateJavascript(VIDEO_FILL_JS, null) } else { bar.visibility = View.VISIBLE; immersive(false); applyRotation() }
        showOverlay(); refreshPipParams()
    }

    private fun stopAudio() {
        CourseAudioService.stop(this)
        web.onPause()   // pauses the video
        if (videoMode) exitVideoMode()
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (i.getBooleanExtra(EXTRA_STOP_AUDIO, false)) stopAudio()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); web.saveState(out) }
    // In the pop-out window the activity is "paused" but still on screen: keep the page and video running
    // (web.onPause() would stop the video). Timers are never paused (no pauseTimers()), so the course page's
    // own counter keeps going whenever the page is on screen, full size or popped out.
    // Locking the phone: the page keeps playing. The audio service starts while the app is still on screen
    // (Android refuses to start it once the app is in the background) and stops when you come back.
    override fun onPause() {
        super.onPause(); CookieManager.getInstance().flush()
        if (!isFinishing && prefs.getBoolean("lockAudio", true)) CourseAudioService.start(this)
        else if (!inPip) web.onPause()
    }
    override fun onResume() { super.onResume(); leftPip = false; CourseAudioService.stop(this); web.onResume() }
    /** Set when the small window closes; if the activity then stops (not resumes), it was swiped away. */
    private var leftPip = false
    override fun onStop() {
        super.onStop()
        CookieManager.getInstance().flush()
        if (leftPip || isFinishing || !prefs.getBoolean("lockAudio", true)) {
            // Swiping the small window away, closing, or "Pause on lock": pause like leaving a page.
            web.onPause(); CourseAudioService.stop(this)
        }
        leftPip = false
    }
    override fun onStart() { super.onStart(); web.onResume() }
    override fun onDestroy() { CourseAudioService.stop(this); web.destroy(); super.onDestroy() }

    @Deprecated("Back leaves full-screen video, then goes back a page")
    override fun onBackPressed() {
        when {
            fullView != null -> exitFullscreen()
            videoMode -> exitVideoMode()
            web.canGoBack() -> web.goBack()
            else -> super.onBackPressed()
        }
    }
}
