package com.goldtv.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayInputStream
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var mainLayout: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var searchBar: LinearLayout
    private lateinit var etSearch: EditText
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var btnFullscreen: Button

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isCinemaFullscreen: Boolean = false

    private lateinit var menuButtons: List<Button>
    private var pendingCategory: String? = null
    private var hasCopiedFilterHtml: Boolean = false

    private val baseUrl = "https://goldtv20.com/"

    private val blockedHosts = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adnxs.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "juicyads.com",
        "taboola.com",
        "outbrain.com",
        "yandex.ru",
        "mc.yandex.ru",
        "google-analytics.com",
        "googletagmanager.com"
    )

    inner class GoldTvBridge {
        @JavascriptInterface
        fun onPlayerVisibleChanged(hasPlayer: Boolean) {
            runOnUiThread {
                if (!isCinemaFullscreen && customView == null) {
                    btnFullscreen.visibility = if (hasPlayer) View.VISIBLE else View.GONE
                }
            }
        }

        @JavascriptInterface
        fun tapPlayerIfSilent(normX: Float, normY: Float) {
            runOnUiThread {
                val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                if (audioManager.isMusicActive) return@runOnUiThread
                dispatchCenterTap(normX, normY)
            }
        }

        @JavascriptInterface
        fun togglePlayerTap(normX: Float, normY: Float) {
            runOnUiThread {
                dispatchCenterTap(normX, normY)
            }
        }

        @JavascriptInterface
        fun copyFilterHtmlToClipboard(htmlDump: String) {
            runOnUiThread {
                if (hasCopiedFilterHtml || htmlDump.isBlank()) return@runOnUiThread
                hasCopiedFilterHtml = true
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("goldtv_filter_html", htmlDump))
                Toast.makeText(
                    this@MainActivity,
                    "필터 HTML 클립보드 복사 완료! 채팅창에 붙여넣어 주세요.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun dispatchCenterTap(normX: Float, normY: Float) {
        if (webView.width <= 0 || webView.height <= 0) return
        val x = webView.width * normX.coerceIn(0.15f, 0.85f)
        val y = webView.height * normY.coerceIn(0.08f, 0.78f)
        val downTime = SystemClock.uptimeMillis()

        val downEvent = MotionEvent.obtain(
            downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0
        )
        val upEvent = MotionEvent.obtain(
            downTime, downTime + 45L, MotionEvent.ACTION_UP, x, y, 0
        )
        webView.dispatchTouchEvent(downEvent)
        webView.dispatchTouchEvent(upEvent)
        downEvent.recycle()
        upEvent.recycle()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        mainLayout = findViewById(R.id.mainLayout)
        topBar = findViewById(R.id.topBar)
        searchBar = findViewById(R.id.searchBar)
        etSearch = findViewById(R.id.etSearch)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        webView = findViewById(R.id.webView)
        btnFullscreen = findViewById(R.id.btnFullscreen)

        setupTopMenu()
        setupSearchBar()
        setupWebView()
        setupBackNavigation()

        webView.loadUrl(baseUrl)
    }

    private fun setupTopMenu() {
        val btnHome: Button = findViewById(R.id.btnHome)
        val btnMovie: Button = findViewById(R.id.btnMovie)
        val btnDrama: Button = findViewById(R.id.btnDrama)
        val btnEntertainment: Button = findViewById(R.id.btnEntertainment)
        val btnCurrentAffairs: Button = findViewById(R.id.btnCurrentAffairs)
        val btnAnime: Button = findViewById(R.id.btnAnime)
        val btnOtt: Button = findViewById(R.id.btnOtt)
        val btnPastDrama: Button = findViewById(R.id.btnPastDrama)
        val btnSearch: Button = findViewById(R.id.btnSearch)

        menuButtons = listOf(
            btnHome,
            btnMovie,
            btnDrama,
            btnEntertainment,
            btnCurrentAffairs,
            btnAnime,
            btnOtt,
            btnPastDrama
        )

        val focusListener = View.OnFocusChangeListener { v, hasFocus ->
            if (v is Button) {
                if (hasFocus) {
                    v.setBackgroundColor(Color.parseColor("#3A3A3C"))
                } else {
                    v.setBackgroundColor(Color.TRANSPARENT)
                }
            }
        }
        (menuButtons + btnSearch + btnFullscreen).forEach { it.onFocusChangeListener = focusListener }

        btnHome.setOnClickListener {
            closeSearchBar()
            highlightTab(btnHome)
            btnFullscreen.visibility = View.GONE
            pendingCategory = null
            webView.loadUrl(baseUrl)
        }

        val categoryMap = mapOf(
            btnMovie to "영화",
            btnDrama to "드라마",
            btnEntertainment to "예능",
            btnCurrentAffairs to "시사",
            btnAnime to "애니메이션",
            btnOtt to "OTT예능",
            btnPastDrama to "지난드라마"
        )

        categoryMap.forEach { (button, label) ->
            button.setOnClickListener {
                closeSearchBar()
                highlightTab(button)
                btnFullscreen.visibility = View.GONE
                hasCopiedFilterHtml = false
                selectSpaCategory(label)
            }
        }

        btnSearch.setOnClickListener {
            if (searchBar.visibility == View.VISIBLE) {
                closeSearchBar()
            } else {
                openSearchBar()
            }
        }

        btnFullscreen.setOnClickListener {
            enterVideoFullscreen()
        }

        highlightTab(btnHome)
    }

    private fun setupSearchBar() {
        val btnDoSearch: Button = findViewById(R.id.btnDoSearch)
        val btnCloseSearch: Button = findViewById(R.id.btnCloseSearch)

        etSearch.hint = "작품명 입력 (예: 시그널 / 초성 미지원)"

        btnDoSearch.setOnClickListener {
            executeSiteSearch(etSearch.text.toString().trim())
        }

        btnCloseSearch.setOnClickListener {
            closeSearchBar()
        }

        etSearch.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null &&
                        (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER) &&
                        event.action == KeyEvent.ACTION_DOWN)
            ) {
                executeSiteSearch(etSearch.text.toString().trim())
                true
            } else {
                false
            }
        }
    }

    private fun openSearchBar() {
        etSearch.setText("")
        searchBar.visibility = View.VISIBLE
        etSearch.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearchBar() {
        searchBar.visibility = View.GONE
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
    }

    private fun isChosungOnly(text: String): Boolean {
        val cleaned = text.replace("\\s+".toRegex(), "")
        if (cleaned.isEmpty()) return false
        return cleaned.all { it in '\u3131'..'\u314E' }
    }

    private fun executeSiteSearch(keyword: String) {
        if (keyword.isEmpty()) {
            Toast.makeText(this, "검색어를 입력해 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        if (isChosungOnly(keyword)) {
            Toast.makeText(this, "초성 검색은 지원되지 않습니다. 완성된 글자로 입력해 주세요.", Toast.LENGTH_LONG).show()
            return
        }

        closeSearchBar()
        highlightTab(null)
        btnFullscreen.visibility = View.GONE
        pendingCategory = null

        val encodedKeyword = URLEncoder.encode(keyword, "UTF-8").replace("+", "%20")
        val searchUrl =
            "https://goldtv20.com/PageSearch?keys=$encodedKeyword&type0=0&type1=0&type2=0&type3=0&type4=0&limit=30&page=1"
        webView.loadUrl(searchUrl)
    }

    private fun highlightTab(selected: Button?) {
        menuButtons.forEach { btn ->
            if (btn == selected) {
                btn.setTextColor(Color.parseColor("#FFD700"))
            } else {
                btn.setTextColor(Color.parseColor("#E0E0E0"))
            }
        }
    }

    private fun selectSpaCategory(categoryLabel: String) {
        val js = """
            (function() {
                var target = "$categoryLabel".replace(/\s+/g, '');
                var candidates = document.querySelectorAll('a, button, li, span, div');
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var tag = el.tagName;
                    if (tag === 'H1' || tag === 'H2' || tag === 'H3') continue;
                    if (el.children.length > 2) continue;
                    var txt = (el.innerText || el.textContent || '').replace(/\s+/g, '');
                    if (txt === target) {
                        var clickTarget = el.closest('a, button, li') || el;
                        clickTarget.click();
                        window.scrollTo(0, 0);
                        setTimeout(function() { if (window._gtvDumpFilterHtml) window._gtvDumpFilterHtml(); }, 1500);
                        return "CLICKED";
                    }
                }
                return "NOT_FOUND";
            })();
        """.trimIndent()

        webView.evaluateJavascript(js) { result ->
            if (result != null && result.contains("NOT_FOUND")) {
                pendingCategory = categoryLabel
                webView.loadUrl(baseUrl)
            }
        }
    }

    private fun enterVideoFullscreen() {
        val js = """
            (function() {
                var target = document.querySelector('video') ||
                    document.querySelector('iframe[src*="http"], [class*="player"], [id*="player"]');
                if (target) {
                    var wrap = target.closest('[class*="player"], [id*="player"], .video-js, .plyr') || target;
                    wrap.setAttribute('data-gtv-cinema-fs', '1');
                    document.body.style.overflow = 'hidden';
                    return "FULLSCREEN_OK";
                }
                return "NO_PLAYER";
            })();
        """.trimIndent()

        webView.evaluateJavascript(js) { result ->
            if (result != null && result.contains("NO_PLAYER")) {
                Toast.makeText(this, "재생 중인 영상이 없습니다", Toast.LENGTH_SHORT).show()
            } else {
                isCinemaFullscreen = true
                searchBar.visibility = View.GONE
                topBar.visibility = View.GONE
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                setSystemBarsHidden(true)
            }
        }
    }

    private fun exitAllFullscreen() {
        isCinemaFullscreen = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        topBar.visibility = View.VISIBLE
        mainLayout.visibility = View.VISIBLE

        if (customView != null) {
            fullscreenContainer.removeView(customView)
            fullscreenContainer.visibility = View.GONE
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
        }

        setSystemBarsHidden(false)

        val js = """
            (function() {
                if (document.fullscreenElement && document.exitFullscreen) {
                    document.exitFullscreen().catch(function(){});
                }
                var fsEls = document.querySelectorAll('[data-gtv-cinema-fs="1"]');
                for (var i = 0; i < fsEls.length; i++) {
                    fsEls[i].removeAttribute('data-gtv-cinema-fs');
                }
                document.body.style.overflow = '';
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor("#121212"))
        webView.addJavascriptInterface(GoldTvBridge(), "GoldTvBridge")

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString =
                "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                btnFullscreen.visibility = View.GONE
                injectPageEnhancer()
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                injectPageEnhancer()
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                injectPageEnhancer()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectPageEnhancer()
                val category = pendingCategory
                if (category != null) {
                    pendingCategory = null
                    triggerPendingCategoryWhenReady(category, 0)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val host = uri.host?.lowercase() ?: return false

                if (blockedHosts.any { host.contains(it) }) {
                    return true
                }

                if (!host.contains("goldtv20.com") &&
                    !host.contains("cloudflare") &&
                    !host.contains("akamai") &&
                    !host.contains("hls") &&
                    !host.contains("cdn")
                ) {
                    Toast.makeText(this@MainActivity, "외부 광고 이동 차단됨", Toast.LENGTH_SHORT).show()
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString()?.lowercase() ?: return null
                if (blockedHosts.any { url.contains(it) } ||
                    (url.contains(".gif") && !url.contains("loading") && !url.contains("spinner"))
                ) {
                    return WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        ByteArrayInputStream(ByteArray(0))
                    )
                }
                return super.shouldInterceptRequest(view, request)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                return false
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                isCinemaFullscreen = true
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                mainLayout.visibility = View.GONE
                fullscreenContainer.visibility = View.VISIBLE
                fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                setSystemBarsHidden(true)
            }

            override fun onHideCustomView() {
                exitAllFullscreen()
            }
        }
    }

    private fun triggerPendingCategoryWhenReady(categoryLabel: String, attempt: Int) {
        if (attempt > 15) return
        val js = """
            (function() {
                var target = "$categoryLabel".replace(/\s+/g, '');
                var candidates = document.querySelectorAll('a, button, li, span, div');
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var tag = el.tagName;
                    if (tag === 'H1' || tag === 'H2' || tag === 'H3') continue;
                    if (el.children.length > 2) continue;
                    var txt = (el.innerText || el.textContent || '').replace(/\s+/g, '');
                    if (txt === target) {
                        var clickTarget = el.closest('a, button, li') || el;
                        clickTarget.click();
                        window.scrollTo(0, 0);
                        setTimeout(function() { if (window._gtvDumpFilterHtml) window._gtvDumpFilterHtml(); }, 1500);
                        return "CLICKED";
                    }
                }
                return "WAIT";
            })();
        """.trimIndent()

        webView.evaluateJavascript(js) { result ->
            if (result == null || !result.contains("CLICKED")) {
                webView.postDelayed({ triggerPendingCategoryWhenReady(categoryLabel, attempt + 1) }, 200)
            }
        }
    }

    private fun injectPageEnhancer() {
        val js = """
            (function() {
                function ensureStyle() {
                    var root = document.head || document.documentElement;
                    if (!root) return false;
                    if (!document.getElementById('goldtv-clean-style')) {
                        var style = document.createElement('style');
                        style.id = 'goldtv-clean-style';
                        style.innerHTML = `
                            a[href*="toto"], a[href*="casino"], a[href*="bet"],
                            a[target="_blank"],
                            img[src*=".gif"],
                            footer,
                            [data-gtv-hidden="1"] {
                                display: none !important;
                                visibility: hidden !important;
                                opacity: 0 !important;
                                height: 0 !important;
                                min-height: 0 !important;
                                max-height: 0 !important;
                                margin: 0 !important;
                                padding: 0 !important;
                                overflow: hidden !important;
                                pointer-events: none !important;
                            }
                            html, body {
                                background-color: #121212 !important;
                                margin-top: 0 !important;
                                padding-top: 0 !important;
                            }
                        `;
                        root.appendChild(style);
                    }
                    return true;
                }

                ensureStyle();
                window.open = function() { return null; };

                window._gtvDumpFilterHtml = function() {
                    var all = document.querySelectorAll('*');
                    var targetLeaf = null;
                    for (var i = 0; i < all.length; i++) {
                        if (all[i].children.length === 0) {
                            var t = (all[i].textContent || '').trim();
                            if (t === '전체' || t === '최신순') {
                                targetLeaf = all[i];
                                break;
                            }
                        }
                    }
                    if (!targetLeaf) return;

                    // '전체'·'최신순'에서 올라가면서 포스터 이미지(<img>)가 나오기 직전까지의 상위 필터 영역 전체를 추출
                    var cur = targetLeaf.parentElement;
                    var best = cur;
                    for (var up = 0; up < 8 && cur && cur !== document.body; up++) {
                        if (cur.querySelector('img')) break;
                        best = cur;
                        cur = cur.parentElement;
                    }

                    if (best && window.GoldTvBridge && window.GoldTvBridge.copyFilterHtmlToClipboard) {
                        var dump = "URL: " + location.href + "\n" +
                                   "PARENT_CLASS: " + (best.parentElement ? best.parentElement.className : '') + "\n" +
                                   "FILTER_OUTER_HTML:\n" + best.outerHTML.substring(0, 6000);
                        window.GoldTvBridge.copyFilterHtmlToClipboard(dump);
                    }
                };

                setTimeout(window._gtvDumpFilterHtml, 1500);
                setTimeout(window._gtvDumpFilterHtml, 3000);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    @Suppress("DEPRECATION")
    private fun setSystemBarsHidden(hidden: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val controller = window.insetsController ?: return
            if (hidden) {
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            }
        } else {
            window.decorView.systemUiVisibility = if (hidden) {
                (View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
            } else {
                View.SYSTEM_UI_FLAG_VISIBLE
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null || isCinemaFullscreen) {
                    exitAllFullscreen()
                } else if (searchBar.visibility == View.VISIBLE) {
                    closeSearchBar()
                } else if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
