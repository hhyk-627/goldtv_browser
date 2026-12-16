package com.goldtv.browser

import android.annotation.SuppressLint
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
                // 이미 재생 중인 영상은 터치하지 않음 (일시정지 방지)
                if (audioManager.isMusicActive) return@runOnUiThread
                if (webView.width <= 0 || webView.height <= 0) return@runOnUiThread

                val x = webView.width * normX.coerceIn(0.15f, 0.85f)
                val y = webView.height * normY.coerceIn(0.08f, 0.75f)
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
        }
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
                        setTimeout(function() {
                            if (window._gtvCleanNow) window._gtvCleanNow();
                        }, 150);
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
                var video = document.querySelector('video');
                if (video && video.paused) {
                    video.play().catch(function(){});
                }

                var target = video || document.querySelector('iframe[src*="http"], [class*="player"], [id*="player"]');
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
                        (el.closest('a, button, li') || el).click();
                        window.scrollTo(0, 0);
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
                        `;
                        root.appendChild(style);
                    }
                    return true;
                }

                ensureStyle();
                window.open = function() { return null; };

                function containsEpisodeTokens(txt) {
                    if (!txt) return false;
                    if (/(?:제\s*)?\d+\s*(?:화|회|부|편)|EP\.?\s*\d+/i.test(txt)) return true;
                    // 숫자형 회차 버튼(예: 1 2 3 4 5)이 2개 이상 포함된 줄 보호
                    var nums = txt.match(/\b\d{1,3}\b/g);
                    return nums !== null && nums.length >= 2;
                }

                function isTopSiteHeader(el) {
                    if (!el || el === document.body || el === document.documentElement || el.id === 'app') return false;
                    if (el.querySelector('video, iframe')) return false;

                    var txt = (el.innerText || '').trim();
                    if (txt.indexOf('연관영상') !== -1 ||
                        txt.indexOf('라인') !== -1 ||
                        txt.indexOf('Movie') !== -1 || txt.indexOf('Drama') !== -1 ||
                        txt.indexOf('Entertainment') !== -1 || txt.indexOf('Education') !== -1 ||
                        txt.indexOf('Anime') !== -1) {
                        return false;
                    }
                    if (containsEpisodeTokens(txt)) return false;

                    var rect = el.getBoundingClientRect();
                    var docTop = rect.top + (window.scrollY || window.pageYOffset || 0);
                    return rect.height >= 26 && rect.height <= 90 &&
                           docTop >= -2 && docTop <= 20 &&
                           rect.width >= window.innerWidth * 0.65;
                }

                function isProtectedContainer(el) {
                    if (!el || el === document.body || el === document.documentElement || el.id === 'app') return true;
                    if (el.parentElement && el.parentElement.id === 'app') return true;
                    if (el.getAttribute('data-gtv-cinema-fs') === '1') return true;
                    if (el.querySelector('video, iframe')) return true;

                    if (isTopSiteHeader(el)) return false;

                    if (el.offsetHeight > 320) return true;

                    var txt = el.innerText || '';
                    if (txt.indexOf('연관영상') !== -1 || txt.indexOf('라인') !== -1) {
                        return true;
                    }
                    // 상세/재생 페이지(PagePlayer)의 모든 회차 목록(한글형·숫자형) 보호
                    if (containsEpisodeTokens(txt)) {
                        return true;
                    }

                    if (location.href.indexOf('PageSearch') !== -1) {
                        var r = el.getBoundingClientRect();
                        var dTop = r.top + (window.scrollY || window.pageYOffset || 0);
                        if (dTop > 35 && el.querySelector('img:not([src*=".gif"])')) {
                            return true;
                        }
                    }

                    var imgs = el.querySelectorAll('img');
                    for (var i = 0; i < imgs.length; i++) {
                        var src = (imgs[i].getAttribute('src') || '').toLowerCase();
                        if (src.indexOf('.gif') === -1 && imgs[i].offsetHeight > 85) {
                            return true;
                        }
                    }

                    if (txt.indexOf('Movie') !== -1 || txt.indexOf('Drama') !== -1 ||
                        txt.indexOf('Entertainment') !== -1 || txt.indexOf('Education') !== -1 ||
                        txt.indexOf('Anime') !== -1) {
                        return true;
                    }
                    return false;
                }

                function hideElement(el) {
                    if (!el || el.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(el)) return;
                    el.setAttribute('data-gtv-hidden', '1');
                    el.style.setProperty('display', 'none', 'important');
                }

                function isFilterPillActive(el) {
                    var cur = el;
                    for (var d = 0; d < 3 && cur; d++) {
                        var bg = window.getComputedStyle(cur).backgroundColor || '';
                        var m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/);
                        if (m) {
                            var r = parseInt(m[1], 10), g = parseInt(m[2], 10), b = parseInt(m[3], 10);
                            if (r > 220 && g > 220 && b > 220) return true;
                        }
                        cur = cur.parentElement;
                    }
                    return false;
                }

                function getClickableTarget(el) {
                    return el.closest('button, a, li') || el;
                }

                function fireFullClick(el) {
                    if (!el) return;
                    try {
                        el.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true }));
                    } catch (e) {}
                    try {
                        el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window }));
                        el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window }));
                        el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                    } catch (e) {}
                    try { el.click(); } catch (e) {}
                }

                function cleanDom() {
                    ensureStyle();

                    // 1. 최상단 헤더 바(≡ 햄버거 + Gold TV 로고 + Q 돋보기) 숨김
                    var topBlocks = document.querySelectorAll('header, nav, div');
                    for (var h = 0; h < topBlocks.length; h++) {
                        var hdr = topBlocks[h];
                        if (hdr.getAttribute('data-gtv-hidden') === '1') continue;
                        if (isTopSiteHeader(hdr)) {
                            hideElement(hdr);
                        }
                    }

                    // 2. 사이트 자체 카테고리 바 숨김
                    var navBars = document.querySelectorAll('nav, ul, div');
                    for (var n = 0; n < navBars.length; n++) {
                        var bar = navBars[n];
                        if (bar.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(bar)) continue;
                        if (bar.offsetHeight > 0 && bar.offsetHeight < 85) {
                            var t = (bar.innerText || '').replace(/\s+/g, '');
                            if (t.length > 0 && t.length < 70 &&
                                t.indexOf('영화') !== -1 &&
                                t.indexOf('드라마') !== -1 &&
                                t.indexOf('예능') !== -1 &&
                                t.indexOf('시사') !== -1) {
                                hideElement(bar);
                            }
                        }
                    }

                    // 3. 목록 화면 필터 4줄('전체') 및 정렬 1줄('최신순') 강제 선택 후 숨김 (PagePlayer에서는 실행 안 함)
                    if (location.href.indexOf('PagePlayer') === -1) {
                        var now = Date.now();
                        var leaves = document.querySelectorAll('button, a, li, span, div');
                        for (var b = 0; b < leaves.length; b++) {
                            var leaf = leaves[b];
                            if (leaf.children.length > 0) continue;
                            var label = (leaf.innerText || '').trim();

                            if (label === '전체') {
                                var clickAll = getClickableTarget(leaf);
                                var lastAll = parseInt(clickAll.dataset.gtvAllTs || '0', 10);
                                if (!isFilterPillActive(clickAll) && now - lastAll > 500) {
                                    clickAll.dataset.gtvAllTs = String(now);
                                    clickAll.click();
                                }
                                var row = clickAll.parentElement;
                                while (row && row.parentElement && !isProtectedContainer(row.parentElement)) {
                                    if (row.parentElement.offsetHeight > 0 && row.parentElement.offsetHeight < 75 &&
                                        (row.parentElement.innerText || '').indexOf('전체') === 0) {
                                        row = row.parentElement;
                                    } else {
                                        break;
                                    }
                                }
                                if (row && !isProtectedContainer(row) && row.offsetHeight < 85) {
                                    hideElement(row);
                                }
                            } else if (label === '최신순') {
                                var clickLatest = getClickableTarget(leaf);
                                var lastLat = parseInt(clickLatest.dataset.gtvLatestTs || '0', 10);
                                if (!isFilterPillActive(clickLatest) && now - lastLat > 500) {
                                    clickLatest.dataset.gtvLatestTs = String(now);
                                    clickLatest.click();
                                }
                                var sortRow = clickLatest.parentElement;
                                while (sortRow && sortRow.parentElement && !isProtectedContainer(sortRow.parentElement)) {
                                    if (sortRow.parentElement.offsetHeight > 0 && sortRow.parentElement.offsetHeight < 75 &&
                                        (sortRow.parentElement.innerText || '').indexOf('인기순') !== -1) {
                                        sortRow = sortRow.parentElement;
                                    } else {
                                        break;
                                    }
                                }
                                if (sortRow && !isProtectedContainer(sortRow) && sortRow.offsetHeight < 85) {
                                    hideElement(sortRow);
                                }
                            }
                        }
                    }

                    // 4. 배너, 하단 사업자정보, 고객센터, SNS 링크, 스포츠분석 숨김
                    var badKeywords = [
                        '대표이사', '사업자정보확인', '사업자등록번호', '통신판매신고번호',
                        '상암산로', '고객센터', '1:1 게시판', 'All right reserved',
                        '배너문의', '대피소', '스포츠분석'
                    ];
                    var blocks = document.querySelectorAll('footer, section, nav, ul, div, p, a, span');
                    for (var i = 0; i < blocks.length; i++) {
                        var el = blocks[i];
                        if (el.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(el)) continue;
                        var text = (el.innerText || '').trim();
                        if (text.length > 0 && text.length < 300) {
                            for (var k = 0; k < badKeywords.length; k++) {
                                if (text.indexOf(badKeywords[k]) !== -1) {
                                    var target = el;
                                    while (target.parentElement && !isProtectedContainer(target.parentElement)) {
                                        if (target.parentElement.offsetHeight > 0 && target.parentElement.offsetHeight < 260) {
                                            target = target.parentElement;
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

                    var links = document.querySelectorAll('a[href^="http"]');
                    for (var j = 0; j < links.length; j++) {
                        var href = links[j].href || '';
                        if (href.indexOf('goldtv20.com') === -1 && !isProtectedContainer(links[j])) {
                            hideElement(links[j]);
                        }
                    }
                }

                window._gtvCleanNow = cleanDom;

                function getUrlParam(name) {
                    var m = location.href.match(new RegExp('[?&]' + name + '=([^&#]*)'));
                    return m ? decodeURIComponent(m[1]) : '';
                }

                function ensureIframeAutoplayAttr() {
                    var iframes = document.querySelectorAll('iframe');
                    for (var f = 0; f < iframes.length; f++) {
                        var ifr = iframes[f];
                        if (ifr.offsetWidth > 180 && ifr.offsetHeight > 120) {
                            var allow = ifr.getAttribute('allow') || '';
                            if (allow.indexOf('autoplay') === -1) {
                                ifr.setAttribute('allow', 'autoplay; fullscreen; encrypted-media');
                            }
                        }
                    }
                }

                // 2단계: 최신 회차 선택이 완료된 뒤에만 플레이어 재생 화면 클릭 실행
                function startPlaybackAfterEpisodeSelected(epKey) {
                    ensureIframeAutoplayAttr();
                    var videos = document.querySelectorAll('video');
                    var hasDirectVideo = false;
                    for (var v = 0; v < videos.length; v++) {
                        if (videos[v].offsetWidth > 120 && videos[v].offsetHeight > 80) {
                            hasDirectVideo = true;
                            if (videos[v].paused) {
                                videos[v].play().catch(function() {});
                            }
                        }
                    }

                    if (hasDirectVideo) return;

                    var iframes = document.querySelectorAll('iframe');
                    var playerIframe = null;
                    for (var f = 0; f < iframes.length; f++) {
                        if (iframes[f].offsetWidth > 180 && iframes[f].offsetHeight > 120) {
                            playerIframe = iframes[f];
                            break;
                        }
                    }

                    if (!playerIframe || window.innerWidth <= 0 || window.innerHeight <= 0) return;

                    if (window._gtvTappedEpKey !== epKey) {
                        window._gtvTappedEpKey = epKey;
                        var r = playerIframe.getBoundingClientRect();
                        var normX = (r.left + r.width / 2) / window.innerWidth;
                        var normY = (r.top + r.height / 2) / window.innerHeight;

                        // 회차 선택 직후 플레이어 UI가 로드된 뒤 1차·2차 무음 감지 터치
                        setTimeout(function() {
                            if (window.GoldTvBridge && window.GoldTvBridge.tapPlayerIfSilent) {
                                window.GoldTvBridge.tapPlayerIfSilent(normX, normY);
                            }
                        }, 1100);
                        setTimeout(function() {
                            if (window.GoldTvBridge && window.GoldTvBridge.tapPlayerIfSilent) {
                                window.GoldTvBridge.tapPlayerIfSilent(normX, normY);
                            }
                        }, 2400);
                    }
                }

                // 1단계: PagePlayer 진입 시 최신 회차 먼저 클릭 -> 완료 후 2단계 재생 실행
                function syncPlayerAndAutoPlay() {
                    var hasActivePlayer = false;
                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        if (videos[v].offsetWidth > 120 && videos[v].offsetHeight > 80) {
                            hasActivePlayer = true;
                            break;
                        }
                    }
                    if (!hasActivePlayer) {
                        var iframes = document.querySelectorAll('iframe');
                        for (var f = 0; f < iframes.length; f++) {
                            if (iframes[f].offsetWidth > 180 && iframes[f].offsetHeight > 120) {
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

                    var isPlayerPage = location.href.indexOf('PagePlayer') !== -1 || getUrlParam('ids') !== '';
                    if (!isPlayerPage) {
                        window._gtvCurrentIds = null;
                        window._gtvEpisodeChosenForIds = null;
                        window._gtvEpClickAttempts = 0;
                        window._gtvLastEpClickTs = 0;
                        window._gtvTappedEpKey = null;
                        return;
                    }

                    var currentIds = getUrlParam('ids') || location.pathname;
                    if (window._gtvCurrentIds !== currentIds) {
                        window._gtvCurrentIds = currentIds;
                        window._gtvEpisodeChosenForIds = null;
                        window._gtvEpClickAttempts = 0;
                        window._gtvLastEpClickTs = 0;
                        window._gtvTappedEpKey = null;
                    }

                    var currentG = getUrlParam('g');

                    // 이미 이 작품에서 1단계(최신 회차 클릭)를 마쳤다면 2단계(재생 시작)만 수행
                    if (window._gtvEpisodeChosenForIds === currentIds) {
                        if (hasActivePlayer) {
                            startPlaybackAfterEpisodeSelected(currentIds + '|' + currentG);
                        }
                        return;
                    }

                    var allNodes = document.querySelectorAll('button, a, li, div, span');
                    var taggedItems = [];
                    var plainNumberItems = [];

                    for (var i = 0; i < allNodes.length; i++) {
                        var el = allNodes[i];
                        if (el.getAttribute('data-gtv-hidden') === '1' || el.closest('[data-gtv-hidden="1"]')) continue;
                        if (el.closest('header, footer, nav')) continue;
                        if (el.children.length > 2) continue;

                        var rect = el.getBoundingClientRect();
                        if (rect.width < 20 || rect.width > 240 || rect.height < 18 || rect.height > 80) continue;

                        var txt = (el.innerText || '').trim();
                        if (txt.length === 0 || txt.length > 24) continue;

                        var mTag = txt.match(/^(?:제\s*)?(\d{1,4})\s*(?:화|회|부|편)$|^EP\.?\s*(\d{1,4})$/i);
                        if (mTag) {
                            var numTag = parseInt(mTag[1] || mTag[2], 10);
                            if (!isNaN(numTag) && numTag >= 1 && numTag <= 5000) {
                                taggedItems.push({ el: el, box: getClickableTarget(el), num: numTag });
                            }
                            continue;
                        }

                        var mNum = txt.match(/^0?(\d{1,3})$/);
                        if (mNum) {
                            var numPlain = parseInt(mNum[1], 10);
                            if (!isNaN(numPlain) && numPlain >= 1 && numPlain <= 500) {
                                var boxPlain = getClickableTarget(el);
                                plainNumberItems.push({
                                    el: el,
                                    box: boxPlain,
                                    parent: boxPlain.parentElement,
                                    num: numPlain
                                });
                            }
                        }
                    }

                    var epItems = [];
                    if (taggedItems.length > 0) {
                        epItems = taggedItems;
                    } else if (plainNumberItems.length >= 2) {
                        for (var p = 0; p < plainNumberItems.length; p++) {
                            var sameParentCount = 0;
                            for (var q = 0; q < plainNumberItems.length; q++) {
                                if (plainNumberItems[p].parent === plainNumberItems[q].parent) {
                                    sameParentCount++;
                                }
                            }
                            if (sameParentCount >= 2) {
                                epItems.push(plainNumberItems[p]);
                            }
                        }
                    }

                    if (epItems.length >= 1) {
                        var firstEp = epItems[0];
                        var bestEp = epItems[0];
                        for (var c = 1; c < epItems.length; c++) {
                            if (epItems[c].num > bestEp.num) {
                                bestEp = epItems[c];
                            }
                            if (epItems[c].num < firstEp.num) {
                                firstEp = epItems[c];
                            }
                        }

                        // 형제 버튼(1화)과 스타일이 다르거나 URL의 g= 값이 최신 회차 번호와 일치할 때만 '선택 완료'로 인정
                        var hasDistinctStyle = false;
                        if (epItems.length >= 2 && bestEp.box !== firstEp.box) {
                            var sBest = window.getComputedStyle(bestEp.box);
                            var sFirst = window.getComputedStyle(firstEp.box);
                            hasDistinctStyle = (sBest.backgroundColor !== sFirst.backgroundColor) ||
                                               (sBest.color !== sFirst.color);
                        }

                        var isLatestSelected = (currentG === String(bestEp.num)) ||
                                               (epItems.length >= 2 && hasDistinctStyle);

                        if (isLatestSelected) {
                            window._gtvEpisodeChosenForIds = currentIds;
                            if (hasActivePlayer) {
                                startPlaybackAfterEpisodeSelected(currentIds + '|' + bestEp.num);
                            }
                            return;
                        }

                        // 아직 최신 회차가 선택되지 않았으므로 1단계: 최신 회차 버튼 먼저 클릭
                        var now = Date.now();
                        if ((window._gtvEpClickAttempts || 0) < 4 &&
                            now - (window._gtvLastEpClickTs || 0) > 600) {
                            window._gtvEpClickAttempts = (window._gtvEpClickAttempts || 0) + 1;
                            window._gtvLastEpClickTs = now;
                            fireFullClick(bestEp.box);
                            if (bestEp.el !== bestEp.box) {
                                fireFullClick(bestEp.el);
                            }
                        } else if ((window._gtvEpClickAttempts || 0) >= 4) {
                            window._gtvEpisodeChosenForIds = currentIds;
                        }
                    } else if (hasActivePlayer) {
                        // 회차 목록 자체가 없는 단편(영화 등)인 경우에만 바로 2단계 재생 실행
                        window._gtvEpisodeChosenForIds = currentIds;
                        startPlaybackAfterEpisodeSelected(currentIds + '|single');
                    }
                }

                cleanDom();
                syncPlayerAndAutoPlay();

                if (!window._gtvBootTimer) {
                    var bootTicks = 0;
                    window._gtvBootTimer = setInterval(function() {
                        cleanDom();
                        syncPlayerAndAutoPlay();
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
                            syncPlayerAndAutoPlay();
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
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                webView.evaluateJavascript(
                    "var v=document.querySelector('video'); if(v){ v.paused ? v.play() : v.pause(); }",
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
