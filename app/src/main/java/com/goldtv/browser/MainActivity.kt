package com.goldtv.browser

import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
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

    // 스마트폰과 태블릿(패드류)은 false로 유지하고, 실제 TV 환경만 true로 판별
    private fun isTelevisionDevice(): Boolean {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val pm = packageManager
        val hasLeanback = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val hasTelevision = pm.hasSystemFeature("android.hardware.type.television")
        val isTouchscreen = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        return (hasLeanback || hasTelevision) && !isTouchscreen
    }

    inner class GoldTvBridge {
        @JavascriptInterface
        fun isTvEnvironment(): Boolean {
            return isTelevisionDevice()
        }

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
                hideSoftKeyboardNow()
                dispatchCenterTap(normX, normY)
            }
        }

        @JavascriptInterface
        fun hideKeyboard() {
            runOnUiThread {
                hideSoftKeyboardNow()
            }
        }
    }

    private fun hideSoftKeyboardNow() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val targetView = currentFocus ?: webView
        imm.hideSoftInputFromWindow(targetView.windowToken, 0)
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
        hideSoftKeyboardNow()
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
                window._gtvCategorySwitchAt = Date.now();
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
                        setTimeout(function() {
                            if (window._gtvCleanNow) window._gtvCleanNow();
                            if (window._gtvRefreshPosters) window._gtvRefreshPosters();
                        }, 550);
                        setTimeout(function() {
                            if (window._gtvRefreshPosters) window._gtvRefreshPosters();
                        }, 1300);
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
        hideSoftKeyboardNow()
        val js = """
            (function() {
                if (document.activeElement && document.activeElement.blur) {
                    document.activeElement.blur();
                }
                var target = document.querySelector('video') ||
                    document.querySelector('iframe[src*="http"], [class*="player"], [id*="player"]');
                if (target) {
                    var wrap = target.closest('[class*="player"], [id*="player"], .video-js, .plyr') || target;
                    wrap.setAttribute('data-gtv-cinema-fs', '1');
                    document.body.style.overflow = 'hidden';
                    if (window._gtvStartPlaybackSequence) {
                        window._gtvStartPlaybackSequence();
                    }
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
                webView.requestFocus()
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
        hideSoftKeyboardNow()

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
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true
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
                hideSoftKeyboardNow()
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
                window._gtvCategorySwitchAt = Date.now();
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
                        setTimeout(function() {
                            if (window._gtvCleanNow) window._gtvCleanNow();
                            if (window._gtvRefreshPosters) window._gtvRefreshPosters();
                        }, 550);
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
                function isTvMode() {
                    if (window.GoldTvBridge && window.GoldTvBridge.isTvEnvironment) {
                        return !!window.GoldTvBridge.isTvEnvironment();
                    }
                    return false;
                }

                var tvActive = isTvMode();

                function ensureStyle() {
                    var root = document.head || document.documentElement;
                    if (!root) return false;
                    var style = document.getElementById('goldtv-clean-style');
                    if (!style) {
                        style = document.createElement('style');
                        style.id = 'goldtv-clean-style';
                        root.appendChild(style);
                    }
                    var focusCss = tvActive
                        ? `
                            a[href*="PagePlayer"]:focus, a[href*="ids="]:focus,
                            button:focus, a:focus, [tabindex="0"]:focus {
                                outline: 4px solid #FFD700 !important;
                                outline-offset: 2px !important;
                                background-color: rgba(255, 215, 0, 0.16) !important;
                                border-radius: 8px !important;
                            }
                        `
                        : `
                            *:focus {
                                outline: 2px solid #FFD700 !important;
                                outline-offset: 1px !important;
                            }
                        `;
                    style.innerHTML = `
                        a[href*="toto"], a[href*="casino"], a[href*="bet"],
                        a[target="_blank"],
                        img[src*=".gif"],
                        footer,
                        [data-gtv-hidden="1"] {
                            display: none !important;
                            visibility: hidden !important;
                            opacity: 0 !important;
                            width: 0 !important;
                            min-width: 0 !important;
                            max-width: 0 !important;
                            height: 0 !important;
                            min-height: 0 !important;
                            max-height: 0 !important;
                            margin: 0 !important;
                            padding: 0 !important;
                            overflow: hidden !important;
                            pointer-events: none !important;
                        }
                        [data-gtv-cinema-fs="1"] {
                            position: fixed !important;
                            top: 0 !important;
                            left: 0 !important;
                            width: 100vw !important;
                            height: 100vh !important;
                            z-index: 2147483647 !important;
                            background: #000000 !important;
                            margin: 0 !important;
                            padding: 0 !important;
                        }
                        [data-gtv-cinema-fs="1"] iframe,
                        [data-gtv-cinema-fs="1"] video {
                            width: 100vw !important;
                            height: 100vh !important;
                        }
                        html, body {
                            background-color: #121212 !important;
                            margin-top: 0 !important;
                            padding-top: 0 !important;
                            padding-bottom: 12px !important;
                        }
                    ` + focusCss;
                    return true;
                }

                ensureStyle();
                window.open = function() { return null; };

                function isPlayerRoute() {
                    return location.href.indexOf('PagePlayer') !== -1 ||
                           /[?&]ids=/.test(location.href) ||
                           document.querySelector('video, iframe[src*="http"]') !== null;
                }

                function isSearchRoute() {
                    return location.href.indexOf('PageSearch') !== -1;
                }

                function isRootWrapper(el) {
                    if (!el || el === document.body || el === document.documentElement || el.id === 'app') return true;
                    if (el.classList && (el.classList.contains('page') || el.classList.contains('el-main'))) return true;
                    if (el.parentElement && el.parentElement.id === 'app') return true;
                    return false;
                }

                function hasWorkLinks(el) {
                    return el.querySelector('a[href*="PagePlayer"], a[href*="ids="]') !== null;
                }

                function hasSectionHeading(txt) {
                    return txt.indexOf('영화 Movie') !== -1 ||
                           txt.indexOf('드라마 Drama') !== -1 ||
                           txt.indexOf('예능 Entertainment') !== -1 ||
                           txt.indexOf('시사 Education') !== -1 ||
                           txt.indexOf('애니메이션 Anime') !== -1;
                }

                function hasFooterText(txt) {
                    return txt.indexOf('대표이사') !== -1 ||
                           txt.indexOf('사업자등록번호') !== -1 ||
                           txt.indexOf('All right reserved') !== -1 ||
                           txt.indexOf('고객센터') !== -1;
                }

                function hasPlayerDetailText(txt) {
                    return txt.indexOf('내용소개') !== -1 ||
                           txt.indexOf('연관영상') !== -1 ||
                           txt.indexOf('라인') !== -1;
                }

                function containsEpisodeTokens(txt) {
                    if (!txt) return false;
                    if (/(?:제\s*)?\d+\s*(?:화|회|부|편)|EP\.?\s*\d+/i.test(txt)) return true;
                    if (/\b\d{1,4}[\/\.\-]\d{1,2}(?:[\/\.\-]\d{1,4})?\b/.test(txt)) return true;
                    var nums = txt.match(/\b\d{1,3}\b/g);
                    return nums !== null && nums.length >= 2;
                }

                function isTopSiteHeader(el) {
                    if (isRootWrapper(el)) return false;
                    if (el.querySelector('video, iframe, input, h1, h2, h3, .types, .types_')) return false;
                    if (hasWorkLinks(el)) return false;

                    var txt = (el.textContent || '').trim();
                    if (txt.length > 45) return false;
                    if (hasSectionHeading(txt) || hasFooterText(txt) || hasPlayerDetailText(txt)) return false;
                    if (containsEpisodeTokens(txt)) return false;

                    return el.tagName === 'HEADER' || el.querySelectorAll('svg').length >= 2;
                }

                function isSiteCategoryBar(el) {
                    if (isRootWrapper(el)) return false;
                    if (el.querySelector('video, iframe, input, h1, h2, h3, .types, .types_')) return false;
                    if (hasWorkLinks(el)) return false;

                    var rawTxt = el.textContent || '';
                    if (hasSectionHeading(rawTxt) || hasFooterText(rawTxt) || hasPlayerDetailText(rawTxt)) return false;

                    var compact = rawTxt.replace(/\s+/g, '');
                    if (compact.length === 0 || compact.length > 90) return false;

                    var menuWords = ['영화', '드라마', '예능', '시사', '애니메이션', 'OTT예능', '지난드라마'];
                    var matched = 0;
                    for (var i = 0; i < menuWords.length; i++) {
                        if (compact.indexOf(menuWords[i]) !== -1) matched++;
                    }
                    return matched >= 3;
                }

                function isProtectedContainer(el) {
                    if (isRootWrapper(el)) return true;
                    if (el.getAttribute('data-gtv-cinema-fs') === '1') return true;
                    if (el.classList && (el.classList.contains('el-row') || el.classList.contains('el-col'))) return true;
                    if (isTopSiteHeader(el) || isSiteCategoryBar(el)) return false;

                    if (window._gtvCategorySwitchAt && (Date.now() - window._gtvCategorySwitchAt) < 1500) {
                        var childCount = el.querySelectorAll('div, section, a').length;
                        if (childCount >= 4 && !el.querySelector('.types, .types_')) return true;
                    }

                    if (el.querySelector('img, video, iframe, h1, h2, h3')) return true;
                    if (hasWorkLinks(el)) return true;

                    var txt = el.textContent || '';
                    if (hasPlayerDetailText(txt) || hasSectionHeading(txt)) return true;

                    if (isPlayerRoute() && containsEpisodeTokens(txt)) {
                        return true;
                    }
                    return false;
                }

                function hideElement(el) {
                    if (!el || el.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(el)) return;
                    el.setAttribute('data-gtv-hidden', '1');
                    el.style.setProperty('display', 'none', 'important');
                }

                // [핸드폰·패드 전용] 화면 하단 고정 바 정리 (정렬 버튼은 공통 처리)
                function applyMobileOnlyCleanup() {
                    if (isPlayerRoute()) return;

                    // 화면 최하단에 고정된 사이트 하단 메뉴 바 숨김
                    var fixedOrBottomEls = document.querySelectorAll('footer, nav, div, section');
                    for (var b = 0; b < fixedOrBottomEls.length; b++) {
                        var cand = fixedOrBottomEls[b];
                        if (cand.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(cand)) continue;
                        var rect = cand.getBoundingClientRect();
                        var cText = (cand.textContent || '').replace(/\s+/g, '');
                        var isBottomArea = rect.height > 0 && rect.height <= 95 &&
                                           rect.bottom >= (window.innerHeight - 12);
                        var hasBottomMenuTokens = (cText.indexOf('영화') !== -1 && cText.indexOf('드라마') !== -1) ||
                                                  (cText.indexOf('드라마') !== -1 && cText.indexOf('예능') !== -1);
                        if (isBottomArea && hasBottomMenuTokens && cText.length <= 36 && !hasWorkLinks(cand)) {
                            hideElement(cand);
                        }
                    }
                }

                // [핸드폰·패드·TV 공통] 기본 필터 상태를 유지하고 필터/정렬 UI만 숨김
                // 사이트 화면에서 확인된 기본 상태: 장르·국가·언어·연도 전체 + 최신순
                // 현재 선택값을 임의로 다시 클릭하지 않아 목록 갱신 중복이나 상태 초기화를 방지
                function applyCommonFilterCleanup() {
                    if (isPlayerRoute() || isSearchRoute()) return;

                    var filterRows = document.querySelectorAll('section.el-container');
                    for (var r = 0; r < filterRows.length; r++) {
                        var row = filterRows[r];
                        if (row.querySelector('.types, .types_') &&
                            !row.querySelector('img, video, iframe, h1, h2, h3') &&
                            !hasWorkLinks(row)) {
                            hideElement(row);
                        }
                    }

                    var allTypeEls = document.querySelectorAll('.types, .types_');
                    for (var t = 0; t < allTypeEls.length; t++) {
                        var typeEl = allTypeEls[t];
                        var cur = typeEl.parentElement;
                        var candidate = typeEl;
                        var steps = 0;
                        while (cur && !isRootWrapper(cur) && steps < 2) {
                            if (cur.querySelector('img, video, iframe, h1, h2, h3, a[href*="PagePlayer"], a[href*="ids="]')) break;
                            var cTxt = cur.textContent || '';
                            if (cTxt.indexOf('영화 Movie') !== -1 || cTxt.indexOf('드라마 Drama') !== -1 ||
                                cTxt.indexOf('예능 Entertainment') !== -1 || cTxt.indexOf('시사 Education') !== -1 ||
                                cTxt.indexOf('애니메이션 Anime') !== -1) break;
                            candidate = cur;
                            cur = cur.parentElement;
                            steps++;
                        }
                        hideElement(candidate);
                    }

                    // 정렬 버튼(최신순/인기순)은 모바일과 TV에서 동일하게 숨김
                    var sortItems = document.querySelectorAll('button, a, li, span');
                    for (var q = 0; q < sortItems.length; q++) {
                        var sortItem = sortItems[q];
                        if (sortItem.getAttribute('data-gtv-hidden') === '1') continue;
                        if (sortItem.children.length > 2) continue;
                        var sortText = (sortItem.textContent || '').replace(/\s+/g, '').trim();
                        if (sortText !== '최신순' && sortText !== '인기순') continue;

                        var sortTarget = sortItem.closest('button, a, li') || sortItem;
                        if (sortTarget.closest('[data-gtv-hidden="1"]')) continue;
                        if (!hasWorkLinks(sortTarget) &&
                            !sortTarget.querySelector('img, video, iframe') &&
                            !isProtectedContainer(sortTarget)) {
                            hideElement(sortTarget);
                        }
                    }
                }

                // [핸드폰·패드·TV 공통] 포스터 이미지 지연 로딩 해제 및 깨짐 재시도 보완
                function refreshPosters() {
                    var imgs = document.querySelectorAll('img');
                    for (var i = 0; i < imgs.length; i++) {
                        var img = imgs[i];
                        if (img.closest('[data-gtv-hidden="1"]')) continue;
                        if (img.getAttribute('loading') === 'lazy') {
                            img.setAttribute('loading', 'eager');
                        }
                        var lazySrc = img.getAttribute('data-src') ||
                                      img.getAttribute('data-original') ||
                                      img.getAttribute('data-lazy') ||
                                      img.getAttribute('data-url');
                        var currentSrc = img.getAttribute('src') || '';
                        if (lazySrc && (!currentSrc || currentSrc.indexOf('data:image') === 0 || currentSrc.indexOf('blank') !== -1)) {
                            img.setAttribute('src', lazySrc);
                        } else if (img.complete && img.naturalWidth === 0 && currentSrc && !img.getAttribute('data-gtv-img-retried')) {
                            img.setAttribute('data-gtv-img-retried', '1');
                            var sep = currentSrc.indexOf('?') === -1 ? '?' : '&';
                            img.setAttribute('src', currentSrc + sep + '_gtvr=' + Date.now());
                        }
                    }
                }

                window._gtvRefreshPosters = refreshPosters;

                function ensureIframeAutoplayAttr() {
                    var iframes = document.querySelectorAll('iframe');
                    for (var f = 0; f < iframes.length; f++) {
                        var ifr = iframes[f];
                        var allow = ifr.getAttribute('allow') || '';
                        if (allow.indexOf('autoplay') === -1) {
                            ifr.setAttribute('allow', 'autoplay; fullscreen; encrypted-media');
                        }
                    }
                }

                function getPlayerIframeCenterNorm() {
                    var iframes = document.querySelectorAll('iframe');
                    for (var f = 0; f < iframes.length; f++) {
                        var ifr = iframes[f];
                        if (ifr.closest('[data-gtv-hidden="1"]')) continue;
                        var r = ifr.getBoundingClientRect();
                        if (r.width > 0 && r.height > 0 && window.innerWidth > 0 && window.innerHeight > 0) {
                            return {
                                x: (r.left + r.width / 2) / window.innerWidth,
                                y: (r.top + r.height / 2) / window.innerHeight
                            };
                        }
                    }
                    return null;
                }

                function triggerPlayAttempt(sessionToken) {
                    if (window._gtvEpisodePlayToken !== sessionToken) return;
                    ensureIframeAutoplayAttr();

                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        if (!videos[v].closest('[data-gtv-hidden="1"]')) {
                            if (!videos[v].paused && videos[v].currentTime > 0.2) return;
                            videos[v].play().catch(function() {});
                            return;
                        }
                    }

                    var center = getPlayerIframeCenterNorm();
                    if (center && window.GoldTvBridge && window.GoldTvBridge.tapPlayerIfSilent) {
                        window.GoldTvBridge.tapPlayerIfSilent(center.x, center.y);
                    }
                }

                window._gtvStartPlaybackSequence = function() {
                    if (document.activeElement && document.activeElement.blur) {
                        document.activeElement.blur();
                    }
                    if (window.GoldTvBridge && window.GoldTvBridge.hideKeyboard) {
                        window.GoldTvBridge.hideKeyboard();
                    }
                    var token = String(Date.now()) + '_' + Math.random();
                    window._gtvEpisodePlayToken = token;
                    var delays = [350, 1000, 1900, 3000, 4200];
                    for (var d = 0; d < delays.length; d++) {
                        (function(delayMs) {
                            setTimeout(function() {
                                triggerPlayAttempt(token);
                            }, delayMs);
                        })(delays[d]);
                    }
                };

                function armPlaybackForSelectedEpisode() {
                    window.scrollTo(0, 0);
                    window._gtvStartPlaybackSequence();
                }

                window._gtvToggleRemotePlay = function() {
                    if (document.activeElement && document.activeElement.blur) {
                        document.activeElement.blur();
                    }
                    if (window.GoldTvBridge && window.GoldTvBridge.hideKeyboard) {
                        window.GoldTvBridge.hideKeyboard();
                    }
                    var v = document.querySelector('video');
                    if (v) {
                        if (v.paused) {
                            v.play().catch(function(){});
                        } else {
                            v.pause();
                        }
                        return;
                    }
                    var center = getPlayerIframeCenterNorm();
                    if (center && window.GoldTvBridge && window.GoldTvBridge.togglePlayerTap) {
                        window.GoldTvBridge.togglePlayerTap(center.x, center.y);
                    }
                };

                function isPlayTriggerButton(targetEl) {
                    if (!targetEl) return false;
                    var box = targetEl.closest('button, a, li, div, span') || targetEl;
                    if (box.closest('header, footer, nav, [data-gtv-hidden="1"]')) return false;
                    if (box.querySelector('img, video, iframe')) return false;
                    if (box.children.length > 2) return false;

                    var txt = (box.textContent || '').replace(/\s+/g, '').trim();
                    if (txt.length === 0 || txt.length > 16) return false;

                    return /^(바로보기|재생|재생하기|시청하기|보러가기|PLAY)$/i.test(txt);
                }

                function isEpisodeOrLineButton(targetEl) {
                    if (!targetEl || !isPlayerRoute()) return false;
                    var box = targetEl.closest('button, a, li, div, span') || targetEl;
                    if (box.closest('header, footer, nav, [data-gtv-hidden="1"]')) return false;
                    if (box.querySelector('img, video, iframe')) return false;
                    if (box.children.length > 2) return false;

                    var txt = (box.textContent || '').trim();
                    if (txt.length === 0 || txt.length > 28) return false;

                    if (/^(?:제\s*)?\d{1,6}\s*(?:화|회|부|편)$|^EP\.?\s*\d{1,6}$/i.test(txt)) return true;
                    if (/^0?\d{1,3}$/.test(txt)) return true;
                    if (/^(?:제\s*)?\d{1,4}[\/\.\-]\d{1,2}(?:[\/\.\-]\d{1,4})?(?:\s*(?:화|회|부|편))?$/.test(txt)) return true;
                    if (/^라인\s*\d*$/i.test(txt)) return true;
                    return false;
                }

                // [TV 전용] 좌측 사이트 메뉴 숨김 + 작품 카드 단위 포커스 통합
                function applyTvSidebarAndCardFocus() {
                    // 좌측 사이드바 영역 숨김 (목록 그리드와 우측 상단 녹색 시계 등 외부 오버레이는 보호)
                    var sideCandidates = document.querySelectorAll('aside, nav, ul, div, section');
                    for (var s = 0; s < sideCandidates.length; s++) {
                        var side = sideCandidates[s];
                        if (side.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(side)) continue;
                        var sRect = side.getBoundingClientRect();
                        var sCompact = (side.textContent || '').replace(/\s+/g, '');
                        var looksLikeSidebar = sRect.width > 0 && sRect.width < (window.innerWidth * 0.34) &&
                                               sRect.left <= 30 && sRect.height > 120 &&
                                               !hasWorkLinks(side) && !side.querySelector('img');
                        var hasSidebarWords = sCompact.indexOf('인기검색순') !== -1 ||
                                              (sCompact.indexOf('영화') !== -1 && sCompact.indexOf('드라마') !== -1 && sCompact.indexOf('애니메이션') !== -1);
                        if (looksLikeSidebar && hasSidebarWords && sCompact.length < 180) {
                            hideElement(side);
                        }
                    }

                    // 작품 링크(카드) 단위로만 포커스되도록 정리해 포스터와 이름이 각각 포커스되는 현상 완화
                    var workLinks = document.querySelectorAll('a[href*="PagePlayer"], a[href*="ids="]');
                    for (var w = 0; w < workLinks.length; w++) {
                        var link = workLinks[w];
                        if (link.closest('[data-gtv-hidden="1"]')) continue;
                        if (!link.hasAttribute('tabindex')) {
                            link.setAttribute('tabindex', '0');
                        }
                        var innerFocusables = link.querySelectorAll('img, span, p, div, a, button');
                        for (var k = 0; k < innerFocusables.length; k++) {
                            innerFocusables[k].setAttribute('tabindex', '-1');
                        }
                    }
                }

                function ensureTvosFocusable() {
                    var items = document.querySelectorAll('div, span, li, button, a');
                    for (var i = 0; i < items.length; i++) {
                        var el = items[i];
                        if (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') continue;
                        if (el.closest('a[href*="PagePlayer"], a[href*="ids="]')) continue;
                        if (el.hasAttribute('tabindex')) continue;
                        if (isEpisodeOrLineButton(el) || isPlayTriggerButton(el)) {
                            el.setAttribute('tabindex', '0');
                        }
                    }
                }

                if (!window._gtvEpisodeClickListenerAdded) {
                    window._gtvEpisodeClickListenerAdded = true;
                    document.addEventListener('click', function(e) {
                        if (e.target && e.target.closest('a[href*="PagePlayer"], a[href*="ids="]')) {
                            setTimeout(refreshPosters, 250);
                            setTimeout(refreshPosters, 900);
                        }
                        if (tvActive && e.target && (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA')) {
                            e.preventDefault();
                            if (e.target.blur) e.target.blur();
                            if (window.GoldTvBridge && window.GoldTvBridge.hideKeyboard) {
                                window.GoldTvBridge.hideKeyboard();
                            }
                            return;
                        }
                        if (isEpisodeOrLineButton(e.target) || isPlayTriggerButton(e.target)) {
                            armPlaybackForSelectedEpisode();
                        } else if (isPlayerRoute() && e.target && e.target.closest('video, iframe, [class*="player"], [id*="player"], button')) {
                            window._gtvStartPlaybackSequence();
                        }
                    }, true);
                    document.addEventListener('focusin', function(e) {
                        if (tvActive && e.target && (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA')) {
                            if (e.target.blur) e.target.blur();
                            if (window.GoldTvBridge && window.GoldTvBridge.hideKeyboard) {
                                window.GoldTvBridge.hideKeyboard();
                            }
                        }
                    }, true);
                    document.addEventListener('keydown', function(e) {
                        if (e.key === 'Enter' || e.keyCode === 13 || e.keyCode === 23) {
                            if (tvActive && document.activeElement && (document.activeElement.tagName === 'INPUT' || document.activeElement.tagName === 'TEXTAREA')) {
                                e.preventDefault();
                                document.activeElement.blur();
                                if (window.GoldTvBridge && window.GoldTvBridge.hideKeyboard) {
                                    window.GoldTvBridge.hideKeyboard();
                                }
                                return;
                            }
                            if (isEpisodeOrLineButton(document.activeElement) || isPlayTriggerButton(document.activeElement)) {
                                document.activeElement.click();
                                armPlaybackForSelectedEpisode();
                            } else if (isPlayerRoute()) {
                                window._gtvToggleRemotePlay();
                            }
                        }
                    }, true);
                }

                function applyTvOnlyCleanup() {
                    var pageEl = document.querySelector('.page');
                    if (pageEl) {
                        pageEl.style.setProperty('margin-left', '0', 'important');
                        pageEl.style.setProperty('padding-left', '0', 'important');
                        pageEl.style.setProperty('width', '100%', 'important');
                    }

                    var inputs = document.querySelectorAll('input, textarea');
                    for (var i = 0; i < inputs.length; i++) {
                        var inp = inputs[i];
                        inp.setAttribute('tabindex', '-1');
                        inp.setAttribute('readonly', 'true');
                        if (document.activeElement === inp && inp.blur) {
                            inp.blur();
                        }
                        hideElement(inp);
                    }
                    if (window.GoldTvBridge && window.GoldTvBridge.hideKeyboard) {
                        window.GoldTvBridge.hideKeyboard();
                    }
                }

                function cleanDom() {
                    tvActive = isTvMode();
                    ensureStyle();

                    // [휴대폰·TV 공통] 사이트 자체 상단 헤더와 카테고리 메뉴 숨김
                    var headerCandidates = document.querySelectorAll('header, nav, div');
                    for (var h = 0; h < headerCandidates.length; h++) {
                        var hdr = headerCandidates[h];
                        if (hdr.getAttribute('data-gtv-hidden') === '1') continue;
                        if (isTopSiteHeader(hdr)) hideElement(hdr);
                    }

                    var navCandidates = document.querySelectorAll('nav, ul, div');
                    for (var n = 0; n < navCandidates.length; n++) {
                        var bar = navCandidates[n];
                        if (bar.getAttribute('data-gtv-hidden') === '1') continue;
                        if (isSiteCategoryBar(bar)) hideElement(bar);
                    }

                    // [휴대폰·TV 공통] 사업자 정보와 고객센터/홍보 문구 숨김
                    var badKeywords = [
                        '대표이사', '사업자정보확인', '사업자등록번호', '통신판매신고번호',
                        '상암산로', '고객센터', '1:1 게시판', 'All right reserved',
                        '배너문의', '대피소', '스포츠분석'
                    ];
                    var blocks = document.querySelectorAll('footer, section, nav, ul, div, p, a, span');
                    for (var i = 0; i < blocks.length; i++) {
                        var el = blocks[i];
                        if (el.getAttribute('data-gtv-hidden') === '1' || isRootWrapper(el)) continue;
                        var text = (el.textContent || '').trim();
                        if (text.length > 0 && text.length < 260) {
                            for (var k = 0; k < badKeywords.length; k++) {
                                if (text.indexOf(badKeywords[k]) !== -1) {
                                    var target = el;
                                    while (target.parentElement && !isRootWrapper(target.parentElement)) {
                                        var parent = target.parentElement;
                                        if (!isProtectedContainer(parent) &&
                                            parent.querySelectorAll('a').length <= 15 &&
                                            (parent.textContent || '').trim().length < 340) {
                                            target = parent;
                                        } else {
                                            break;
                                        }
                                    }
                                    hideElement(target);
                                    break;
                                }
                            }
                        }
                    }

                    // 하단 고정 메뉴도 휴대폰과 TV에서 공통 정리
                    applyMobileOnlyCleanup();

                    if (tvActive) {
                        var tvCandidates = document.querySelectorAll('a, button, span, li, div');
                        for (var t = 0; t < tvCandidates.length; t++) {
                            var tvEl = tvCandidates[t];
                            if (tvEl.getAttribute('data-gtv-hidden') === '1' || tvEl.children.length > 1) continue;
                            var tvText = (tvEl.textContent || '').trim();
                            if (tvText === '시청기록') hideElement(tvEl);
                        }
                    }
                    var links = document.querySelectorAll('a[href^="http"]');
                    for (var j = 0; j < links.length; j++) {
                        var href = links[j].href || '';
                        if (href.indexOf('goldtv20.com') === -1 && !isProtectedContainer(links[j])) {
                            hideElement(links[j]);
                        }
                    }

                    applyCommonFilterCleanup();
                    refreshPosters();

                    if (tvActive) {
                        applyTvOnlyCleanup();
                        applyTvSidebarAndCardFocus();
                        ensureTvosFocusable();
                    } else if (isPlayerRoute()) {
                        ensureTvosFocusable();
                    }
                }

                window._gtvCleanNow = cleanDom;

                function syncPlayerVisibility() {
                    var hasActivePlayer = false;
                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        if (!videos[v].closest('[data-gtv-hidden="1"]') && videos[v].offsetParent !== null) {
                            hasActivePlayer = true;
                            break;
                        }
                    }
                    if (!hasActivePlayer) {
                        var iframes = document.querySelectorAll('iframe[src*="http"]');
                        for (var f = 0; f < iframes.length; f++) {
                            if (!iframes[f].closest('[data-gtv-hidden="1"]') && iframes[f].offsetParent !== null) {
                                hasActivePlayer = true;
                                break;
                            }
                        }
                    }

                    if (window._gtvLastPlayerState !== hasActivePlayer) {
                        window._gtvLastPlayerState = hasActivePlayer;
                        if (window.GoldTvBridge && window.GoldTvBridge.onPlayerVisibleChanged) {
                            window.GoldTvBridge.onPlayerVisibleChanged(hasActivePlayer);
                        }
                    }
                }

                cleanDom();
                syncPlayerVisibility();

                if (!window._gtvBootTimer) {
                    var bootTicks = 0;
                    window._gtvBootTimer = setInterval(function() {
                        cleanDom();
                        syncPlayerVisibility();
                        bootTicks++;
                        if (bootTicks > 65) {
                            clearInterval(window._gtvBootTimer);
                            window._gtvBootTimer = null;
                        }
                    }, 80);
                }

                if (!window._goldtvObserver) {
                    var rafPending = false;
                    window._goldtvObserver = new MutationObserver(function() {
                        if (rafPending) return;
                        rafPending = true;
                        requestAnimationFrame(function() {
                            rafPending = false;
                            cleanDom();
                            syncPlayerVisibility();
                        });
                    });
                    var observeTarget = document.documentElement || document.body;
                    if (observeTarget) {
                        window._goldtvObserver.observe(observeTarget, { childList: true, subtree: true });
                    }
                }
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
                hideSoftKeyboardNow()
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

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (isCinemaFullscreen || customView != null) {
                    hideSoftKeyboardNow()
                    webView.evaluateJavascript(
                        "if (window._gtvToggleRemotePlay) { window._gtvToggleRemotePlay(); }",
                        null
                    )
                    return true
                }
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                hideSoftKeyboardNow()
                webView.evaluateJavascript(
                    "if (window._gtvToggleRemotePlay) { window._gtvToggleRemotePlay(); }",
                    null
                )
                return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                webView.evaluateJavascript(
                    "var v=document.querySelector('video'); if(v){ v.currentTime += 10; }",
                    null
                )
                return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                webView.evaluateJavascript(
                    "var v=document.querySelector('video'); if(v){ v.currentTime -= 10; }",
                    null
                )
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
