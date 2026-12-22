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
    private lateinit var quizBtn: TextView
    private lateinit var nextBtn: TextView
    private lateinit var popBtn: TextView
    private val autoPop get() = prefs.getBoolean("autoPop", true)
    @Volatile private var playingNow = false
    private var autoPoppedPath: String? = null
    private var pipFilledPath: String? = null
    private var visibleNow = false

    /** Auto pop-out: every 1.5 s, checks whether the lesson video is playing.
     *  - playing on screen, not yet popped for this lesson: pops it out (once per lesson, so closing the small
     *    window keeps it closed until the next lesson);
     *  - already in the small window when the next lesson starts: shows that lesson's video in it, not the page;
     *  - while playing, pressing Home also pops it out. */
    private val PLAYING_JS by lazy { HELPERS_JS + """
(function(){var v=rbtMain();return JSON.stringify({p:!!(v&&!v.paused&&!v.ended&&v.currentTime>0.5),path:location.pathname})})();""" }
    private val autoPopTick = object : Runnable {
        override fun run() {
            if (isDestroyed) return
            if (visibleNow && autoPop && isCourseUrl(web.url)) web.evaluateJavascript(PLAYING_JS) { raw ->
                val o = try { org.json.JSONObject(org.json.JSONTokener(raw).nextValue() as String) } catch (_: Exception) { null }
                val playing = o?.optBoolean("p") == true; val path = o?.optString("path")
                if (playing != playingNow) { playingNow = playing; refreshPipParams() }
                if (playing && path != null) {
                    if (inPip) {
                        if (fullView == null && pipFilledPath != path) {
                            pipFilledPath = path; videoMode = true
                            web.evaluateJavascript(VIDEO_FILL_JS) { r -> plog("auto pop-out: new lesson in small window ($r)") }
                        }
                    } else if (autoPoppedPath != path && fullView == null && !videoMode) {
                        autoPoppedPath = path; plog("auto pop-out: lesson playing"); popOut()
                    }
                }
            }
            web.postDelayed(this, 1500)
        }
    }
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
            // Seen on the APF course pages in a page check (Dec 2026): the ad wrapper that runs the auctions,
            // the floating "Video Player" (EX.CO) and the bidders it calls over and over.
            "aditude.io", "ex.co", "channelexco.com", "ingage.tech", "vidazoo.com", "kueezrtb.com",
            "minutemedia-prebid.com", "streamrail.com", "yellowblue.io", "a-mo.net", "cootlogix.com",
            "onetag-sys.com", "1rx.io", "smilewanted.com", "cpmstar.com", "liadm.com", "ttdcdn.org",
            "amspbs.com", "script.ac", "clean.gg", "chukulukuku.com", "2mdn.net", "quantserve.com",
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
   'iframe[src*="amazon-adsystem"]','[aria-label="Advertisement"]','[data-ad-slot]','[data-google-query-id]',
   '.pbs__player','[id^="exp_"].pbs__player'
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

    /** Shared page helpers. rbtMain() picks the lesson video, not other players on the page: the APF page also
     *  carries a separate floating "Video Player" (Previous / Play / Next / Keep Watching / Close), which the first
     *  version of pop-out picked by mistake because it only looked for the biggest video. */
    private val HELPERS_JS = """
window.rbtAdBox=function(el){return el&&el.closest('[role="application"][aria-label="Video Player"]')};
window.rbtFixed=function(el){for(var a=el;a&&a!==document.body&&a!==document.documentElement;a=a.parentElement){var p=getComputedStyle(a).position;if(p==='fixed'||p==='sticky')return true}return false};
window.rbtLabel=function(el){var a=el.closest('[aria-label*="file-uploads"],[aria-label*=".mp4"]');return a?a.getAttribute('aria-label'):''};
window.rbtScore=function(v){var r=v.getBoundingClientRect(),s=0,src=(v.currentSrc||v.src||'')+' '+rbtLabel(v);
  if(rbtAdBox(v))s-=1000; if(rbtFixed(v))s-=200;
  if(/file-uploads|kajabi|\.mp4|m3u8|hls|wistia/i.test(src))s+=300;
  if(!v.paused)s+=100; if(!v.muted&&v.volume>0)s+=100; if(v.currentTime>0)s+=50;
  return s+Math.min(r.width*r.height/1e4,100)};
window.rbtMain=function(){var vs=[].slice.call(document.querySelectorAll('video')).filter(function(v){
    return !rbtAdBox(v)&&!v.closest('.pbs__player')&&!/2mdn\.net|doubleclick|googlesyndication|ex\.co/i.test(v.currentSrc||v.src||'')});
  vs.sort(function(a,b){return rbtScore(b)-rbtScore(a)});return vs[0]||null};
window.rbtFsBtn=function(v){for(var a=v&&v.parentElement;a&&a!==document.body;a=a.parentElement){
  var b=a.querySelector('button[aria-label="Fullscreen"],button[aria-label*="ull screen"],button[aria-label*="ullscreen"],button[class*="fullscreen"]');if(b)return b}return null};
/* Remembers the student's own mute choice (saved on the phone for this site, so it lasts between lessons and
   sessions). Only volume changes right after a real touch count; changes the app or the player make don't. */
window.rbtWantMute=function(){try{return localStorage.getItem('rbtMuted')==='1'}catch(e){return false}};
if(!window.rbtMuteWatch){window.rbtMuteWatch=1;window.rbtTouch=0;window.rbtSelf=0;
  ['pointerdown','touchstart','mousedown','keydown'].forEach(function(t){document.addEventListener(t,function(){window.rbtTouch=Date.now()},true)});
  document.addEventListener('volumechange',function(e){var v=e.target;if(!v||v.tagName!=='VIDEO')return;
    var now=Date.now();if(now-window.rbtSelf<2500||now-window.rbtTouch>2500)return;
    try{localStorage.setItem('rbtMuted',v.muted||v.volume===0?'1':'0')}catch(x){}},true)}
window.rbtApplyMute=function(v){var m=rbtWantMute();window.rbtSelf=Date.now();
  try{if(window.Wistia&&Wistia.api){var w=Wistia.api();if(w){m?w.mute():w.unmute();return}}}catch(e){}
  if(v)v.muted=m};
window.rbtPlay=function(v,why){
  /* Through Wistia's own player when it's there, so its state stays right; muted only if the student chose that. */
  var done=false;window.rbtSelf=Date.now();
  try{if(window.Wistia&&Wistia.api){var w=Wistia.api();if(w){rbtWantMute()?w.mute():w.unmute();w.play();done=true}}}catch(e){}
  if(!done&&v){try{v.muted=rbtWantMute();var p=v.play();if(p&&p.catch)p.catch(function(){})}catch(e){}}
  return (done?'wistia':'video')+(rbtWantMute()?' (muted, your choice)':'')};
window.rbtPlayerBox=function(v){var b=rbtFsBtn(v);if(!b)return v;for(var a=v.parentElement;a&&a!==document.body;a=a.parentElement){if(a.contains(b))return a}return v};
"""

    /** Hides other floating video players and full-width pop-ups that cover the page, but never the lesson player.
     *  Kept up by a watcher because ad scripts add them again later. Only with ad blocking on. */
    private val HIDE_EXTRA_PLAYERS_JS = HELPERS_JS + """
(function(){
  function sweep(){
    var main=rbtMain();
    document.querySelectorAll('[role="application"][aria-label="Video Player"],.pbs__player').forEach(function(el){
      if(main&&el.contains(main))return;
      var top=el;while(top.parentElement&&top.parentElement!==document.body)top=top.parentElement;
      top.setAttribute('data-rbt-hidden','player');top.style.setProperty('display','none','important');
    });
    document.querySelectorAll('video,iframe').forEach(function(el){
      if(main&&(el===main||el.contains(main)))return;
      if(!rbtFixed(el))return;
      if(/autismpartnershipfoundation|kajabi/i.test(el.src||''))return;
      var top=el;while(top.parentElement&&top.parentElement!==document.body&&getComputedStyle(top.parentElement).position!=='static')top=top.parentElement;
      if(main&&top.contains(main))return;
      top.setAttribute('data-rbt-hidden','floating');top.style.setProperty('display','none','important');
    });
  }
  sweep();
  if(!window.rbtWatch){window.rbtWatch=new MutationObserver(function(){clearTimeout(window.rbtT);window.rbtT=setTimeout(sweep,300)});
    window.rbtWatch.observe(document.documentElement,{childList:true,subtree:true})}
})();"""

    /** On a quiz lesson, presses the quiz's own "Start now" button once, so the quiz opens by itself.
     *  It never answers or submits anything; the quiz itself is still done by the student. */
    private val QUIZ_START_JS = """
(function(){
  if(window.rbtQuizDone===location.pathname)return 'done';
  function go(){
    if(window.rbtQuizDone===location.pathname)return true;
    var bs=[].slice.call(document.querySelectorAll('button,a[role=button],input[type=submit]'));
    var b=bs.find(function(x){var t=(x.innerText||x.value||'').trim().toLowerCase();var r=x.getBoundingClientRect();
      return (t==='start now'||t==='start quiz'||t==='begin quiz'||t==='start assessment')&&r.width>0&&r.height>0&&!x.disabled});
    if(!b)return false;
    var box=b.closest('section,article,div');var near=(box&&box.parentElement?box.parentElement.innerText:'').toLowerCase();
    if(near.indexOf('quiz')<0&&near.indexOf('question')<0&&near.indexOf('assessment')<0)return false;
    window.rbtQuizDone=location.pathname;b.click();return true;
  }
  if(go())return 'started';
  var n=0,t=setInterval(function(){if(go()||++n>20)clearInterval(t)},500);
  return 'waiting';
})();"""

    /** Lesson autopilot (one toggle, "Auto-play & next"):
     *  - video lessons: starts the video once it appears; if the player hasn't appeared after ~9 s, reloads the
     *    page (up to 3 times per lesson; on this site the player sometimes doesn't start until a reload).
     *  - quizzes: once the quiz shows its result, opens the next lesson with a full page load.
     *  It never answers questions; it only plays, reloads and moves to the next lesson. */
    private val LESSON_JS = HELPERS_JS + """
(function(){
  var path=location.pathname;
  if(window.rbtLesson===path)return 'same';
  window.rbtLesson=path;window.rbtLog=window.rbtLog||[];
  function log(m){window.rbtLog.push(Math.round(performance.now()/1000)+'s '+m);if(window.rbtLog.length>30)window.rbtLog.shift()}
  function txt(){return (document.body&&document.body.innerText||'').toLowerCase()}
  function visible(el){var r=el.getBoundingClientRect();return r.width>0&&r.height>0}
  function btn(words){return [].slice.call(document.querySelectorAll('button,a,input[type=submit]')).find(function(x){
    var t=(x.innerText||x.value||'').trim().toLowerCase();return words.indexOf(t)>=0&&visible(x)})}
  function wantsVideo(){var t=txt();return t.indexOf('watch the video')>=0||
    !!document.querySelector('.wistia_embed,[class*="wistia"],[id^="wistia"],[aria-label*=".mp4"],[class*="video-player"],[class*="kjb-video"]')}
  function isQuiz(){return /(^|\s)quiz(\s|$)/.test(((document.querySelector('h1')||{}).innerText||'').toLowerCase())||!!btn(['start now','start quiz'])||window.rbtQuizDone===path}
  function quizFinished(){var t=txt();return !!btn(['retake','retake quiz','try again','retry'])||
    /you scored|your score|you got \d+|\d+\s*(of|out of|\/)\s*\d+\s*(correct|questions? correct)|quiz complete|you passed|you have completed/.test(t)}
  function nextLink(){var a=[].slice.call(document.querySelectorAll('a[href]')).filter(function(x){return /^next\b/i.test((x.innerText||'').trim())&&visible(x)});return a[a.length-1]}
  var key='rbtReload:'+path,tries=+(sessionStorage.getItem(key)||0),t0=Date.now(),played=false,leaving=false;
  log('lesson start, reloads so far '+tries);
  var iv=setInterval(function(){
    if(location.pathname!==path){clearInterval(iv);window.rbtLesson=null;return}
    var v=rbtMain();
    if(v){
      if(!played){
        if(v.paused&&!v.ended){played=true;log('play via '+rbtPlay(v))}
        else{played=true;if(!!v.muted!==rbtWantMute()){rbtApplyMute(v);log('mute set to your choice: '+rbtWantMute())}}
      }
      sessionStorage.removeItem(key);
    }else if(!isQuiz()&&wantsVideo()&&Date.now()-t0>9000&&!leaving){
      if(tries<3){leaving=true;sessionStorage.setItem(key,tries+1);log('no player after 9s, reloading ('+(tries+1)+'/3)');clearInterval(iv);location.reload();return}
      else if(Date.now()-t0<9800)log('player still missing after 3 reloads');
    }
    if(isQuiz()&&quizFinished()&&!leaving){
      var n=nextLink();
      if(n){leaving=true;log('quiz finished, next lesson in 3s');setTimeout(function(){if(location.pathname===path)location.href=n.href},3000);clearInterval(iv)}
    }
  },700);
  return 'watching';
})();"""

    /** Finds the lesson player's own Fullscreen button, so a real tap can put the player in full screen. */
    private val FS_TARGET_JS = HELPERS_JS + """
(function(){
  var v=rbtMain();if(!v)return JSON.stringify({ok:false,why:'no video'});
  v.scrollIntoView({block:'center'});
  var b=rbtFsBtn(v),out={ok:true,iw:window.innerWidth};
  if(b){var r=b.getBoundingClientRect(),cs=getComputedStyle(b);
    out.btn=(r.width>4&&r.height>4&&cs.visibility!=='hidden'&&cs.display!=='none'&&cs.pointerEvents!=='none')?{x:r.left+r.width/2,y:r.top+r.height/2}:null}
  out.playing=!v.paused&&!v.ended;if(out.playing)window.rbtResume=Date.now();
  var box=rbtPlayerBox(v),pts=[[6,6],[innerWidth-6,6],[6,innerHeight-6],[innerWidth-6,innerHeight-6],[innerWidth/2,6],[innerWidth/2,innerHeight-6]];
  var h=document.querySelector('h1');if(h){var hr=h.getBoundingClientRect();pts.unshift([hr.left+8,hr.top+hr.height/2])}
  for(var i=0;i<pts.length;i++){var e=document.elementFromPoint(pts[i][0],pts[i][1]);
    if(e&&!box.contains(e)&&!e.closest('a,button,input,select,textarea,label,[role=button],[onclick],video,iframe,[role=application]')){out.safe={x:pts[i][0],y:pts[i][1]};break}}
  return JSON.stringify(out);
})();"""

    /** After a real tap, the page may enter full screen itself. Used when the button couldn't be tapped. */
    private val FS_REQUEST_JS = HELPERS_JS + """
(function(){var v=rbtMain();if(!v)return 'none';var box=rbtPlayerBox(v);
  try{var p=(box.requestFullscreen||box.webkitRequestFullscreen).call(box);if(p&&p.catch)p.catch(function(){});return 'asked'}catch(e){return 'error '+e}})();"""

    /** Last resort: the lesson video fills the window by style, and everything else is hidden. */
    private val VIDEO_FILL_JS = HELPERS_JS + """
(function(){
  var best=rbtMain();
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setAutoEnterEnabled(videoMode || fullView != null || (autoPop && playingNow)).setSeamlessResizeEnabled(true)
        return b.build()
    }

    private fun canPip() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun refreshPipParams() { if (canPip()) pipParams()?.let { try { setPictureInPictureParams(it) } catch (_: Exception) {} } }

    /* ---------- Save handouts: the course's own Downloads files, saved with the student's own sign-in to the
       app's private storage ("course-inbox"); the study app adds them to the RBT Library on this phone.
       Nothing leaves the phone and nothing is added to the app itself. ---------- */
    private lateinit var status: TextView
    private val CRAWL_PAGE_JS = """
(function(){var out=[],seen={};
  var mod=(document.querySelector('h5,h1')||{}).innerText||document.title;
  document.querySelectorAll('a[href*="/courses/downloads/"]').forEach(function(a){var u=new URL(a.getAttribute('href'),location.href).href;
    if(seen[u])return;seen[u]=1;out.push({module:(mod||'').trim().slice(0,90),name:(a.innerText||a.textContent||'').trim().slice(0,90),url:u})});
  window.rbtCrawl={state:'done',done:1,total:1,found:out,log:out.length+' handout(s) on this page'};return out.length})();"""
    private val CRAWL_ALL_JS = """
(function(){
  if(window.rbtCrawl&&window.rbtCrawl.state==='run')return 'busy';
  var C=window.rbtCrawl={state:'run',done:0,total:0,found:[],log:'Finding modules…'};
  var m=location.pathname.match(/^\/products\/[^\/]+/);
  if(!m){C.state='error';C.log='Open the course first (any module or lesson page).';return 'no course'}
  var prod=m[0];
  function sleep(ms){return new Promise(function(r){setTimeout(r,ms)})}
  async function get(u){var r=await fetch(u,{credentials:'include'});if(!r.ok)throw new Error(r.status+' on '+u);
    return new DOMParser().parseFromString(await r.text(),'text/html')}
  (async function(){try{
    var mods=[],seenM={};
    for(var p=1;p<=60;p++){var d=await get(prod+'/categories?page='+p),added=0;
      d.querySelectorAll('a[href*="/categories/"]').forEach(function(a){var h=a.getAttribute('href')||'';if(/\/posts\//.test(h))return;
        var mm=h.match(/\/categories\/(\d+)/);if(!mm||seenM[mm[1]])return;seenM[mm[1]]=1;added++;mods.push(new URL(h,location.href).href)});
      C.log='Found '+mods.length+' modules…';if(!added)break;await sleep(200)}
    C.total=mods.length;var seenP={},seenD={};
    for(var i=0;i<mods.length;i++){
      var md=await get(mods[i]);
      var heads=[].slice.call(md.querySelectorAll('h1,h2,h3,h4,h5'));
      var h=heads.find(function(x){return /^\s*\d+\.\d+/.test(x.textContent)})||heads[0];
      var title=h?h.textContent.trim().replace(/\s+/g,' ').slice(0,90):'';
      var posts=[];md.querySelectorAll('a[href*="/posts/"]').forEach(function(a){var u=new URL(a.getAttribute('href'),location.href).href.split('?')[0];
        if(!seenP[u]){seenP[u]=1;posts.push(u)}});
      for(var j=0;j<posts.length;j++){
        var pd=await get(posts[j]);
        pd.querySelectorAll('a[href*="/courses/downloads/"]').forEach(function(a){var u=new URL(a.getAttribute('href'),location.href).href;
          if(seenD[u])return;seenD[u]=1;C.found.push({module:title,name:(a.textContent||'').trim().replace(/\s+/g,' ').slice(0,90),url:u})});
        await sleep(150)}
      C.done=i+1;C.log='Module '+(i+1)+' of '+mods.length+' · '+C.found.length+' handouts found';await sleep(150)}
    C.state='done';C.log=C.found.length+' handouts found in '+mods.length+' modules'
  }catch(e){C.state='error';C.log='Stopped: '+e.message}})();
  return 'started';
})();"""
    private val CRAWL_STATUS_JS = "(function(){var C=window.rbtCrawl;return C?JSON.stringify({state:C.state,log:C.log,n:C.found.length}):'null'})();"
    private val CRAWL_RESULT_JS = "(function(){var C=window.rbtCrawl;return C?JSON.stringify(C.found):'[]'})();"

    private fun say(t: String) { runOnUiThread { status.text = t; status.visibility = View.VISIBLE } }

    private fun saveHandouts() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Save handouts to study")
            .setMessage("Downloads the course's handouts with your sign-in and adds them to the RBT Library in the study app, on this phone only.\n\nWhole course looks through every module, which takes a few minutes. Keep this screen open.")
            .setPositiveButton("Whole course") { _, _ -> crawl(CRAWL_ALL_JS) }
            .setNeutralButton("This page") { _, _ -> crawl(CRAWL_PAGE_JS) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun crawl(js: String) {
        if (!isCourseUrl(web.url)) { say("Open the course first, then tap Save handouts."); return }
        say("Looking for handouts…")
        web.evaluateJavascript(js) { r -> plog("crawl $r") }
        val poll = object : Runnable { override fun run() {
            web.evaluateJavascript(CRAWL_STATUS_JS) { raw ->
                val o = try { org.json.JSONObject(org.json.JSONTokener(raw).nextValue() as String) } catch (_: Exception) { null }
                if (o == null) { web.postDelayed(this, 1000); return@evaluateJavascript }
                say(o.optString("log"))
                when (o.optString("state")) {
                    "run" -> web.postDelayed(this, 1000)
                    "done" -> web.evaluateJavascript(CRAWL_RESULT_JS) { r2 ->
                        val arr = try { org.json.JSONArray(org.json.JSONTokener(r2).nextValue() as String) } catch (_: Exception) { org.json.JSONArray() }
                        downloadAll(arr)
                    }
                    else -> {}
                }
            }
        } }
        web.postDelayed(poll, 800)
    }

    private fun safeName(t: String) = t.replace(Regex("[^A-Za-z0-9 ._()-]+"), " ").replace(Regex("\\s+"), " ").trim().take(80)

    private fun downloadAll(items: org.json.JSONArray) {
        if (items.length() == 0) { say("No handouts found."); return }
        val inbox = java.io.File(filesDir, "course-inbox").apply { mkdirs() }
        val done = prefs.getStringSet("savedHandouts", emptySet())!!.toMutableSet()
        val ua = web.settings.userAgentString
        Thread {
            var saved = 0; var skipped = 0; var failed = 0
            for (k in 0 until items.length()) {
                val it = items.getJSONObject(k); val url = it.optString("url")
                if (url in done || !isCourseUrl(url)) { skipped++; continue }
                say("Saving ${k + 1} of ${items.length()}: ${it.optString("name")}")
                try {
                    var u = java.net.URL(url); var conn: java.net.HttpURLConnection; var hops = 0
                    while (true) {   // follow redirects by hand; the sign-in cookie goes only to the course site
                        conn = (u.openConnection() as java.net.HttpURLConnection).apply {
                            instanceFollowRedirects = false; connectTimeout = 20000; readTimeout = 60000
                            setRequestProperty("User-Agent", ua)
                            if (isCourseUrl(u.toString())) CookieManager.getInstance().getCookie(u.toString())?.let { c -> setRequestProperty("Cookie", c) }
                        }
                        val code = conn.responseCode
                        if (code in 300..399 && hops++ < 6) { u = java.net.URL(u, conn.getHeaderField("Location")); conn.disconnect(); continue }
                        if (code != 200) throw Exception("HTTP $code")
                        break
                    }
                    val type = conn.contentType ?: ""
                    var fname = Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)").find(conn.getHeaderField("Content-Disposition") ?: "")?.groupValues?.get(1)
                        ?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: it.optString("name").ifBlank { "handout" }
                    if (!fname.contains('.')) fname += when { "pdf" in type -> ".pdf"; "word" in type || "officedocument" in type -> ".docx"; else -> ".pdf" }
                    if ("text/html" in type) throw Exception("got a web page (signed out?)")
                    val mod = it.optString("module").substringBefore(" ").takeIf { m -> Regex("^\\d+\\.\\d+").containsMatchIn(m) } ?: ""
                    val out = java.io.File(inbox, safeName(listOf(mod, fname).filter { s -> s.isNotBlank() }.joinToString(" ")))
                    conn.inputStream.use { ins -> out.outputStream().use { os -> ins.copyTo(os) } }
                    conn.disconnect()
                    done.add(url); prefs.edit().putStringSet("savedHandouts", HashSet(done)).apply(); saved++
                } catch (e: Exception) { failed++; plog("handout failed: ${it.optString("name")} ${e.message}") }
                Thread.sleep(300)
            }
            say("Saved $saved new handout${if (saved == 1) "" else "s"}" + (if (skipped > 0) ", $skipped already saved" else "") +
                (if (failed > 0) ", $failed couldn't be saved" else "") + ". Close the course to add them to the RBT Library.")
        }.start()
    }

    private val popLog = ArrayList<String>()
    private val blocked = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** What the page is doing, for fixing pop-out and pop-ups. Holds no passwords, cookies or personal details:
     *  only page structure (players, floating boxes, which sites load scripts) and the app's own settings. */
    private val DIAG_JS = HELPERS_JS + """
(function(){
  function host(u){try{return new URL(u,location.href).host}catch(e){return ''}}
  function sz(el){var r=el.getBoundingClientRect();return Math.round(r.width)+'x'+Math.round(r.height)+'@'+Math.round(r.left)+','+Math.round(r.top)}
  function desc(el){var c=(el.className&&el.className.baseVal!==undefined)?el.className.baseVal:(el.className||'');
    return el.tagName.toLowerCase()+(el.id?'#'+el.id:'')+(c?'.'+String(c).trim().split(/\s+/).slice(0,3).join('.'):'')+
     (el.getAttribute('role')?' role='+el.getAttribute('role'):'')+(el.getAttribute('aria-label')?' label='+el.getAttribute('aria-label').slice(0,60):'')}
  var main=rbtMain(),out={path:location.pathname,view:innerWidth+'x'+innerHeight+' dpr'+devicePixelRatio,fullscreenEl:document.fullscreenElement?desc(document.fullscreenElement):null};
  out.videos=[].slice.call(document.querySelectorAll('video')).map(function(v){return {main:v===main,score:Math.round(rbtScore(v)),box:sz(v),
    src:host(v.currentSrc||v.src)+' '+(v.currentSrc||v.src||'').slice(0,40),label:rbtLabel(v).slice(-60),paused:v.paused,muted:v.muted,t:Math.round(v.currentTime),
    fixed:rbtFixed(v),adBox:!!rbtAdBox(v),fsButton:!!rbtFsBtn(v),hidden:!!v.closest('[data-rbt-hidden]')}});
  out.iframes=[].slice.call(document.querySelectorAll('iframe')).map(function(f){return host(f.src)+' '+sz(f)+(rbtFixed(f)?' fixed':'')});
  var fl=[];document.querySelectorAll('body *').forEach(function(el){var cs=getComputedStyle(el);
    if((cs.position==='fixed'||cs.position==='sticky')&&cs.display!=='none'&&cs.visibility!=='hidden'){var r=el.getBoundingClientRect();
      if(r.width*r.height>4000)fl.push(desc(el)+' '+sz(el)+' z'+cs.zIndex+(el.getAttribute('data-rbt-hidden')?' (hidden by app)':''))}});
  out.floating=fl.slice(0,25);
  out.hiddenByApp=document.querySelectorAll('[data-rbt-hidden]').length;
  out.lessonLog=window.rbtLog||[];
  out.savedMute=rbtWantMute();
  out.wistia=[].slice.call(document.querySelectorAll('.wistia_embed,[class*="wistia"],[id^="wistia"]')).slice(0,5).map(function(e){return desc(e)+' '+sz(e)});
  var hs={};document.querySelectorAll('script[src],iframe[src]').forEach(function(e){var h=host(e.src);if(h)hs[h]=(hs[h]||0)+1});
  try{performance.getEntriesByType('resource').forEach(function(e){var h=host(e.name);if(h)hs[h]=(hs[h]||0)+1})}catch(e){}
  out.hosts=Object.keys(hs).sort();
  return JSON.stringify(out,null,1);
})();"""

    private fun checkPage() {
        web.evaluateJavascript(DIAG_JS) { raw ->
            val page = try { org.json.JSONTokener(raw).nextValue() as String } catch (_: Exception) { raw ?: "" }
            val txt = buildString {
                appendLine("RBT Study course check (build ${BuildConfig.BUILD})")
                appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("phoneFit=$phoneMode blockAds=$blockAds autoQuiz=${prefs.getBoolean("autoQuiz", true)} autoNext=${prefs.getBoolean("autoNext", true)} autoPop=$autoPop lockAudio=${prefs.getBoolean("lockAudio", true)} pipSupported=${canPip()}")
                appendLine("videoMode=$videoMode playerFullScreen=${fullView != null} inPip=$inPip")
                appendLine("blocked: " + (if (blocked.isEmpty()) "none" else blocked.entries.sortedByDescending { it.value }.joinToString { "${it.key}×${it.value}" }))
                appendLine("pop-out steps:"); popLog.forEach { appendLine("  $it") }
                appendLine("page:"); append(page)
            }
            val tv = TextView(this).apply {
                text = txt; textSize = 11f; setTextIsSelectable(true); setTextColor(Ui.INK)
                setPadding(Ui.dp(this@CourseActivity, 16), Ui.dp(this@CourseActivity, 8), Ui.dp(this@CourseActivity, 16), 0)
            }
            android.app.AlertDialog.Builder(this)
                .setTitle("Page check")
                .setView(android.widget.ScrollView(this).apply { addView(tv) })
                .setPositiveButton("Share") { _, _ ->
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, txt), "Send the page check"))
                }
                .setNeutralButton("Copy") { _, _ ->
                    (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Page check", txt))
                    android.widget.Toast.makeText(this, "Copied. Paste it in your chat with Claude.", android.widget.Toast.LENGTH_LONG).show()
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }
    private fun plog(m: String) { if (popLog.size > 40) popLog.removeAt(0); popLog.add("${System.currentTimeMillis() % 100000}: $m") }

    /** A real tap at a point on the page, given in page (CSS) pixels. Real taps count as the user's own,
     *  so the page allows full screen afterwards (scripts alone aren't allowed to). */
    private fun tapPage(x: Double, y: Double, innerWidth: Double) {
        val scale = if (innerWidth > 0) web.width / innerWidth else resources.displayMetrics.density.toDouble()
        val px = (x * scale).toFloat(); val py = (y * scale).toFloat()
        val t = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, px, py, 0)
        val up = android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, px, py, 0)
        down.source = android.view.InputDevice.SOURCE_TOUCHSCREEN; up.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        web.dispatchTouchEvent(down); web.dispatchTouchEvent(up)
        down.recycle(); up.recycle()
        plog("tap ${"%.0f".format(x)},${"%.0f".format(y)} css -> ${px.toInt()},${py.toInt()} px (scale ${"%.2f".format(scale)})")
    }

    /** Full-screen video, in this order: the lesson player's own Fullscreen button (a real tap), then asking the
     *  page for full screen right after a harmless real tap, then filling the window by style. Only the first two
     *  show nothing but the player (no page, no pop-ups) in the small pop-out window. */
    /** Full-screen video without touching the player itself (a tap on the player can pause it when its
     *  controls are hidden): first a real tap somewhere harmless, then the page is asked for full screen.
     *  The player's own Fullscreen button is only a fallback, and filling the window by style the last resort.
     *  If the video was playing before, it is started again afterwards. */
    private fun enterVideoMode(then: (() -> Unit)? = null) {
        if (fullView != null) { plog("already full screen"); refreshPipParams(); then?.invoke(); return }
        popLog.clear(); plog("start")
        web.evaluateJavascript(FS_TARGET_JS) { raw ->
            val o = try { org.json.JSONObject(org.json.JSONTokener(raw).nextValue() as String) } catch (_: Exception) { null }
            plog("target $o")
            if (o == null || !o.optBoolean("ok")) { cssFill(then); return@evaluateJavascript }
            val iw = o.optDouble("iw", 0.0); val wasPlaying = o.optBoolean("playing")
            val done = { how: String -> plog("player full screen ($how)"); if (wasPlaying) resumeSoon(); then?.let { f -> web.postDelayed({ f() }, 300) }; Unit }
            web.postDelayed({   // after scrolling the player into view
                web.evaluateJavascript(FS_TARGET_JS) { raw2 ->
                    val o2 = try { org.json.JSONObject(org.json.JSONTokener(raw2).nextValue() as String) } catch (_: Exception) { o }
                    val btn = o2?.optJSONObject("btn"); val safe = o2?.optJSONObject("safe")
                    if (safe != null) tapPage(safe.getDouble("x"), safe.getDouble("y"), iw)
                    web.evaluateJavascript(FS_REQUEST_JS) { r -> plog("request $r") }
                    web.postDelayed({
                        if (fullView != null) { done("request"); return@postDelayed }
                        if (btn != null) tapPage(btn.getDouble("x"), btn.getDouble("y"), iw)
                        web.postDelayed({
                            if (fullView != null) done("button")
                            else { plog("no full screen; style fill"); if (wasPlaying) resumeSoon(); cssFill(then) }
                        }, 700)
                    }, 700)
                }
            }, 250)
        }
    }

    private val RESUME_JS = HELPERS_JS + """
(function(){var v=rbtMain();if(!v)return 'none';if(!window.rbtResume)return 'not asked';
  if(Date.now()-window.rbtResume>6000){window.rbtResume=0;return 'too late'}
  if(!v.paused||v.ended)return 'playing';return 'resumed via '+rbtPlay(v)})();"""

    /** Starts the lesson again if going full screen or popping out paused it. */
    private fun resumeSoon() {
        for (d in longArrayOf(400, 1500)) web.postDelayed({ web.evaluateJavascript(RESUME_JS) { r -> plog("resume $r") } }, d)
    }

    private fun cssFill(then: (() -> Unit)?) {
        web.evaluateJavascript(VIDEO_FILL_JS) { r ->
            plog("fill $r")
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
            resumeSoon()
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
                if (blockAds && !req.isForMainFrame && isAdHost(req.url.host)) {
                    val h = req.url.host ?: "?"; blocked[h] = (blocked[h] ?: 0) + 1
                    return WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                if (prefs.getBoolean("autoNext", true) && isCourseUrl(url)) view.postDelayed({ view.evaluateJavascript(LESSON_JS, null) }, 800)
                if (prefs.getBoolean("autoQuiz", true) && isCourseUrl(url)) view.postDelayed({ view.evaluateJavascript(QUIZ_START_JS, null) }, 800)
            }
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                pipFilledPath = null; playingNow = false
                if (videoMode && !inPip) exitVideoMode() else if (inPip) videoMode = false
                if (!inPip) progress.visibility = View.VISIBLE
            }
            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.GONE
                if (phoneMode) view.evaluateJavascript(FIT_JS, null)
                if (blockAds) { view.evaluateJavascript(AD_CSS_JS, null); view.evaluateJavascript(HIDE_EXTRA_PLAYERS_JS, null) }
                if (prefs.getBoolean("autoQuiz", true) && isCourseUrl(url)) view.evaluateJavascript(QUIZ_START_JS) { r -> plog("quiz $r") }
                if (prefs.getBoolean("autoNext", true) && isCourseUrl(url)) view.evaluateJavascript(LESSON_JS) { r -> plog("lesson $r") }
                if (isCourseUrl(url)) prefs.edit().putString("last", url).apply()
                CookieManager.getInstance().flush()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progress.progress = p
                if (p > 60 && phoneMode) view.evaluateJavascript(FIT_JS, null)
                if (p > 60 && blockAds) { view.evaluateJavascript(AD_CSS_JS, null); view.evaluateJavascript(HIDE_EXTRA_PLAYERS_JS, null) }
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
            status = TextView(this@CourseActivity).apply {
                textSize = 13f; setTextColor(Ui.INK); visibility = View.GONE
                setPadding(Ui.dp(this@CourseActivity, 12), Ui.dp(this@CourseActivity, 4), Ui.dp(this@CourseActivity, 12), Ui.dp(this@CourseActivity, 6))
                setOnClickListener { visibility = View.GONE }
            }
            addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        overlay = videoOverlay()
        val olp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        olp.topMargin = Ui.dp(this, 12); olp.rightMargin = Ui.dp(this, 12)
        root = FrameLayout(this)
        root.addView(column)
        root.addView(overlay, olp)
        setContentView(root)
        applyRotation()
        refreshPipParams()
        web.postDelayed(autoPopTick, 3000)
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
        quizBtn = tb("", "Open quizzes by themselves when a quiz lesson loads") {
            prefs.edit().putBoolean("autoQuiz", !prefs.getBoolean("autoQuiz", true)).apply(); updateLabels()
        }
        popBtn = tb("", "Pop the video out by itself when a lesson starts playing") {
            prefs.edit().putBoolean("autoPop", !autoPop).apply(); updateLabels(); refreshPipParams()
        }
        nextBtn = tb("", "Play videos by themselves and go to the next lesson after a quiz") {
            prefs.edit().putBoolean("autoNext", !prefs.getBoolean("autoNext", true)).apply(); updateLabels()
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
            quizBtn,
            nextBtn,
            popBtn,
            lockBtn,
            tb("📥 Save handouts", "Save the course's handouts to the RBT Library in the study app") { saveHandouts() },
            tb("🩺 Check page", "Make a report of what this page is doing, to send for fixing") { checkPage() },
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
        quizBtn.text = if (prefs.getBoolean("autoQuiz", true)) "📝 Quiz auto-start" else "📝 Quiz: tap to start"
        nextBtn.text = if (prefs.getBoolean("autoNext", true)) "⏭ Auto-play & next" else "⏭ Manual"
        popBtn.text = if (autoPop) "⧉ Auto pop-out" else "⧉ Pop-out: manual"
        lockBtn.text = if (prefs.getBoolean("lockAudio", true)) "🔒 Audio on lock" else "🔒 Pause on lock"
    }

    private fun applyMode() {
        web.settings.apply {
            // Both modes keep the phone's own identity: with a desktop identity the video player treats a tap like a
            // mouse click and pauses, instead of showing its touch controls. Desktop mode only widens the layout.
            userAgentString = mobileUa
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
        visibleNow = false
        CookieManager.getInstance().flush()
        if (leftPip || isFinishing || !prefs.getBoolean("lockAudio", true)) {
            // Swiping the small window away, closing, or "Pause on lock": pause like leaving a page.
            web.onPause(); CourseAudioService.stop(this)
        }
        leftPip = false
    }
    override fun onStart() { super.onStart(); visibleNow = true; web.onResume() }
    override fun onDestroy() { web.removeCallbacks(autoPopTick); CourseAudioService.stop(this); web.destroy(); super.onDestroy() }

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
