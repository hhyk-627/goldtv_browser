package com.goldtv.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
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
        "mc.yandex.ru"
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
        fun requestPlayerCenterTap() {
            runOnUiThread {
                simulatePlayerTap()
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

        btnDoSearch.setOnClickListener {
            executeSiteSearch(etSearch.text.toString().trim())
        }

        btnCloseSearch.setOnClickListener {
            closeSearchBar()
        }

        etSearch.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                executeSiteSearch(etSearch.text.toString().trim())
                true
            } else {
                false
            }
        }
    }

    private fun openSearchBar() {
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

    private fun executeSiteSearch(keyword: String) {
        if (keyword.isEmpty()) {
            Toast.makeText(this, "검색어를 입력해 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
        btnFullscreen.visibility = View.GONE

        val escaped = keyword
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("'", "\\'")

        val js = """
            (function() {
                var query = "$escaped";
                window._gtvSearchMode = true;

                // 1. 숨겨진 상단 헤더의 검색 아이콘을 클릭해 Vue 검색 입력창을 열기
                var header = document.querySelector('[data-gtv-site-header="1"]') || document.querySelector('header');
                if (header) {
                    header.style.setProperty('display', 'block', 'important');
                    header.style.setProperty('visibility', 'visible', 'important');
                    header.style.setProperty('height', 'auto', 'important');
                    header.style.setProperty('max-height', 'none', 'important');

                    var icons = header.querySelectorAll('button, a, i, span, svg, div');
                    for (var k = 0; k < icons.length; k++) {
                        var el = icons[k];
                        var cls = (el.className || '').toString().toLowerCase();
                        var aria = (el.getAttribute('aria-label') || '').toLowerCase();
                        var rect = el.getBoundingClientRect();
                        if (cls.indexOf('search') !== -1 || aria.indexOf('search') !== -1 ||
                            (el.tagName.toLowerCase() === 'svg' && rect.left > 140)) {
                            (el.closest('button, a') || el).click();
                        }
                    }
                }

                // 2. Vue 반응형 input 값 주입 및 검색 제출
                setTimeout(function() {
                    var inputs = document.querySelectorAll('input[type="text"], input[type="search"], input:not([type])');
                    var targetInput = null;
                    for (var i = 0; i < inputs.length; i++) {
                        var inp = inputs[i];
                        var ph = (inp.placeholder || '').toLowerCase();
                        if (ph.indexOf('검색') !== -1 || ph.indexOf('search') !== -1 || inp.offsetParent !== null) {
                            targetInput = inp;
                            break;
                        }
                    }
                    if (!targetInput && inputs.length > 0) {
                        targetInput = inputs[0];
                    }

                    if (targetInput) {
                        // 입력창이 숨겨진 부모 안에 있다면 임시 해제
                        var p = targetInput.parentElement;
                        while (p && p !== document.body) {
                            if (p.getAttribute('data-gtv-hidden') === '1') {
                                p.removeAttribute('data-gtv-hidden');
                                p.style.setProperty('display', 'block', 'important');
                                p.style.setProperty('visibility', 'visible', 'important');
                                p.style.setProperty('height', 'auto', 'important');
                                p.style.setProperty('max-height', 'none', 'important');
                            }
                            p = p.parentElement;
                        }

                        var nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                        nativeSetter.call(targetInput, query);
                        targetInput.dispatchEvent(new Event('input', { bubbles: true }));
                        targetInput.dispatchEvent(new Event('change', { bubbles: true }));
                        targetInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                        targetInput.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));

                        // 입력창 옆 검색 실행 버튼 클릭
                        var wrap = targetInput.parentElement;
                        if (wrap) {
                            var submitBtns = wrap.querySelectorAll('button, a, svg, i, span');
                            for (var s = 0; s < submitBtns.length; s++) {
                                if (submitBtns[s] !== targetInput) {
                                    (submitBtns[s].closest('button, a') || submitBtns[s]).click();
                                }
                            }
                        }
                    }

                    // 검색 실행 후 헤더 크롬은 다시 숨기고 검색 결과만 유지
                    setTimeout(function() {
                        window._gtvSearchMode = false;
                        if (header) {
                            header.setAttribute('data-gtv-hidden', '1');
                            header.style.setProperty('display', 'none', 'important');
                        }
                    }, 500);
                }, 220);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun highlightTab(selected: Button) {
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

    // 가로 전체화면 진입 (모바일 가로 회전 + TVOS 전체화면 동시 지원)
    private fun enterVideoFullscreen() {
        val js = """
            (function() {
                var video = document.querySelector('video');
                if (video) {
                    try {
                        if (video.paused) video.play().catch(function(){});
                    } catch (e) {}
                }

                var fsBtns = document.querySelectorAll('[class*="fullscreen"], [aria-label*="전체"], [aria-label*="Fullscreen"], [title*="전체"], [title*="Fullscreen"]');
                for (var i = 0; i < fsBtns.length; i++) {
                    if (fsBtns[i].offsetParent !== null) {
                        fsBtns[i].click();
                    }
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

    private fun exitCinemaFullscreen() {
        if (!isCinemaFullscreen) return
        isCinemaFullscreen = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        topBar.visibility = View.VISIBLE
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

    private fun simulatePlayerTap() {
        if (webView.width <= 0 || webView.height <= 0) return
        val x = webView.width / 2f
        val y = (webView.height * 0.28f).coerceAtLeast(120f)
        val downTime = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val upEvent = MotionEvent.obtain(downTime, downTime + 50, MotionEvent.ACTION_UP, x, y, 0)
        webView.dispatchTouchEvent(downEvent)
        webView.dispatchTouchEvent(upEvent)
        downEvent.recycle()
        upEvent.recycle()
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor("#121212"))
        webView.addJavascriptInterface(GoldTvBridge(), "GoldTvBridge")

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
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
                webView.postDelayed({ injectPageEnhancer() }, 100)
                webView.postDelayed({ injectPageEnhancer() }, 300)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                injectPageEnhancer()
                webView.postDelayed({ injectPageEnhancer() }, 250)
                webView.postDelayed({ injectPageEnhancer() }, 700)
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
                if (blockedHosts.any { url.contains(it) }) {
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
                exitFullscreen()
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
                                height: 0 !important;
                                min-height: 0 !important;
                                max-height: 0 !important;
                                margin: 0 !important;
                                padding: 0 !important;
                                overflow: hidden !important;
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

                function isProtectedContainer(el) {
                    if (!el || el === document.body || el === document.documentElement || el.id === 'app') return true;
                    if (el.parentElement && el.parentElement.id === 'app') return true;
                    if (el.getAttribute('data-gtv-cinema-fs') === '1') return true;
                    if (el.querySelector('video, iframe')) return true;
                    var rect = el.getBoundingClientRect();
                    if (rect.height > 320) return true;
                    var imgs = el.querySelectorAll('img');
                    if (imgs.length >= 2) return true;
                    var txt = el.innerText || '';
                    if (txt.indexOf('Movie') !== -1 || txt.indexOf('Drama') !== -1 ||
                        txt.indexOf('Entertainment') !== -1 || txt.indexOf('Education') !== -1 ||
                        txt.indexOf('Anime') !== -1) {
                        return true;
                    }
                    return false;
                }

                function hideElement(el) {
                    if (isProtectedContainer(el)) return;
                    el.setAttribute('data-gtv-hidden', '1');
                    el.style.setProperty('display', 'none', 'important');
                }

                function isPillActive(el) {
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

                function cleanDom() {
                    ensureStyle();

                    // 1. 상단 햄버거 + Gold TV 로고 + 검색 아이콘 바 숨김 (검색 중일 때는 제외)
                    if (!window._gtvSearchMode) {
                        var topBlocks = document.querySelectorAll('header, nav, div');
                        for (var h = 0; h < topBlocks.length; h++) {
                            var hdr = topBlocks[h];
                            if (hdr.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(hdr)) continue;
                            var rect = hdr.getBoundingClientRect();
                            if (rect.height >= 32 && rect.height <= 90 && rect.top >= -5 && rect.top <= 90) {
                                var htmlLower = (hdr.innerHTML || '').toLowerCase();
                                var textNorm = (hdr.innerText || '').replace(/\s+/g, '').toLowerCase();
                                if (textNorm === 'goldtv' ||
                                    (htmlLower.indexOf('gold') !== -1 && hdr.querySelectorAll('svg, img').length >= 1 && textNorm.length <= 15) ||
                                    (hdr.querySelectorAll('svg').length >= 2 && textNorm.length <= 10)) {
                                    hdr.setAttribute('data-gtv-site-header', '1');
                                    hideElement(hdr);
                                }
                            }
                        }
                    }

                    // 2. 3번째 줄 사이트 자체 카테고리 바 숨김
                    var navBars = document.querySelectorAll('nav, ul, div');
                    for (var n = 0; n < navBars.length; n++) {
                        var bar = navBars[n];
                        if (bar.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(bar)) continue;
                        var rBar = bar.getBoundingClientRect();
                        if (rBar.height > 0 && rBar.height < 85) {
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

                    // 3. 필터 4줄('전체'...) 및 정렬 1줄('최신순' / '인기순') 강제 선택 후 상시 숨김
                    var leaves = document.querySelectorAll('button, a, li, span, div');
                    for (var b = 0; b < leaves.length; b++) {
                        var leaf = leaves[b];
                        if (leaf.children.length > 0) continue;
                        var label = (leaf.innerText || '').trim();

                        if (label === '전체') {
                            var clickAll = getClickableTarget(leaf);
                            if (!isPillActive(clickAll) && !clickAll.dataset.gtvAllClicked) {
                                clickAll.dataset.gtvAllClicked = '1';
                                clickAll.click();
                            }
                            var row = clickAll.parentElement;
                            while (row && row.parentElement && !isProtectedContainer(row.parentElement)) {
                                var rr = row.parentElement.getBoundingClientRect();
                                if (rr.height > 0 && rr.height < 75 && (row.parentElement.innerText || '').indexOf('전체') === 0) {
                                    row = row.parentElement;
                                } else {
                                    break;
                                }
                            }
                            if (row && !isProtectedContainer(row) && row.getBoundingClientRect().height < 85) {
                                hideElement(row);
                            }
                        } else if (label === '최신순') {
                            var clickLatest = getClickableTarget(leaf);
                            if (!isPillActive(clickLatest) && !clickLatest.dataset.gtvLatestClicked) {
                                clickLatest.dataset.gtvLatestClicked = '1';
                                clickLatest.click();
                            }
                            var sortRow = clickLatest.parentElement;
                            while (sortRow && sortRow.parentElement && !isProtectedContainer(sortRow.parentElement)) {
                                var sr = sortRow.parentElement.getBoundingClientRect();
                                if (sr.height > 0 && sr.height < 75 && (sortRow.parentElement.innerText || '').indexOf('인기순') !== -1) {
                                    sortRow = sortRow.parentElement;
                                } else {
                                    break;
                                }
                            }
                            if (sortRow && !isProtectedContainer(sortRow) && sortRow.getBoundingClientRect().height < 85) {
                                hideElement(sortRow);
                            }
                        }
                    }

                    // 4. 하단 사업자정보, 고객센터, SNS 링크, 배너문의/대피소, 하단 고정 바 상시 숨김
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
                                        var pr = target.parentElement.getBoundingClientRect();
                                        if (pr.height > 0 && pr.height < 260) {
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
                        var st = window.getComputedStyle(el);
                        if (st && st.position === 'fixed' && parseInt(st.bottom, 10) <= 25 && el.getAttribute('data-gtv-cinema-fs') !== '1') {
                            hideElement(el);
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

                function triggerVideoPlay() {
                    var videos = document.querySelectorAll('video');
                    var anyPlaying = false;
                    for (var v = 0; v < videos.length; v++) {
                        var vid = videos[v];
                        if (!vid.paused && vid.currentTime > 0) {
                            anyPlaying = true;
                        } else {
                            vid.play().catch(function() {
                                vid.muted = true;
                                vid.play().catch(function(){});
                            });
                        }
                    }
                    var playBtns = document.querySelectorAll(
                        '.vjs-big-play-button, .plyr__control--overlaid, [aria-label*="Play"], [aria-label*="재생"], [class*="play-btn"], [class*="playBtn"], [class*="play_btn"]'
                    );
                    for (var p = 0; p < playBtns.length; p++) {
                        if (playBtns[p].offsetParent !== null) {
                            playBtns[p].click();
                        }
                    }
                    return anyPlaying;
                }

                // 5. 실제 플레이어 존재 여부 동기화(전체화면 버튼 표시 제어) 및 상세페이지 최신 회차 자동 재생
                function syncPlayerAndAutoPlay() {
                    var hasActivePlayer = false;
                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        var vr = videos[v].getBoundingClientRect();
                        if (vr.width > 120 && vr.height > 80) {
                            hasActivePlayer = true;
                            break;
                        }
                    }
                    if (!hasActivePlayer) {
                        var iframes = document.querySelectorAll('iframe');
                        for (var f = 0; f < iframes.length; f++) {
                            var fr = iframes[f].getBoundingClientRect();
                            if (fr.width > 180 && fr.height > 120) {
                                hasActivePlayer = true;
                                break;
                            }
                        }
                    }

                    // 목록/홈 화면에서는 전체화면 버튼 숨김, 실제 재생 플레이어 화면에서만 표시
                    if (window._gtvLastPlayerState !== hasActivePlayer) {
                        window._gtvLastPlayerState = hasActivePlayer;
                        if (window.GoldTvBridge && window.GoldTvBridge.onPlayerVisibleChanged) {
                            window.GoldTvBridge.onPlayerVisibleChanged(hasActivePlayer);
                        }
                    }

                    // 홈 및 카테고리 목록 화면 판별 (Movie, Drama, Entertainment 등 섹션 제목 또는 필터 존재 시 목록 화면)
                    var bodyTxt = document.body ? (document.body.innerText || '') : '';
                    var isListPage = (
                        bodyTxt.indexOf('Movie') !== -1 ||
                        bodyTxt.indexOf('Drama') !== -1 ||
                        bodyTxt.indexOf('Entertainment') !== -1 ||
                        bodyTxt.indexOf('Education') !== -1 ||
                        bodyTxt.indexOf('Anime') !== -1 ||
                        document.querySelector('[data-gtv-all-clicked="1"]') !== null
                    ) && !hasActivePlayer;

                    if (isListPage) {
                        window._gtvDetailRouteDone = null;
                        return;
                    }

                    // 상세 페이지 회차 목록 탐색 (같은 부모 컨테이너 내 회차 항목들)
                    var allNodes = document.querySelectorAll('button, a, li, div, span');
                    var epItems = [];
                    for (var i = 0; i < allNodes.length; i++) {
                        var el = allNodes[i];
                        if (el.getAttribute('data-gtv-hidden') === '1' || el.closest('[data-gtv-hidden="1"]')) continue;
                        if (el.children.length > 4) continue;
                        // 메인 목록 포스터 카드(큰 세로 포스터 이미지가 들어있는 카드)는 제외
                        var cardImg = el.querySelector('img');
                        if (cardImg && (cardImg.offsetHeight > 110 || cardImg.naturalHeight > 110)) continue;

                        var txt = (el.innerText || '').trim();
                        if (txt.length === 0 || txt.length > 45) continue;

                        // '제 5 화', '5화', '261215회', 'EP 5' 매칭
                        var m = txt.match(/(?:제\s*)?(\d{1,6})\s*(?:화|회|부|편)|EP\.?\s*(\d{1,6})/i);
                        if (m) {
                            var num = parseInt(m[1] || m[2], 10);
                            if (!isNaN(num)) {
                                // 실제 클릭 이벤트가 걸린 가장 가까운 컨테이너 탐색
                                var clickBox = el.closest('a, button, li') || el;
                                if (clickBox.tagName === 'SPAN' && clickBox.parentElement && clickBox.parentElement.tagName === 'DIV') {
                                    clickBox = clickBox.parentElement;
                                }
                                epItems.push({ el: el, box: clickBox, num: num });
                            }
                        }
                    }

                    // 같은 부모(또는 조부모) 아래에 회차 항목이 2개 이상 모여 있거나 플레이어와 함께 표시된 경우
                    var bestEp = null;
                    if (epItems.length >= 1) {
                        for (var c = 0; c < epItems.length; c++) {
                            if (!bestEp || epItems[c].num > bestEp.num) {
                                bestEp = epItems[c];
                            }
                        }
                    }

                    var heading = document.querySelector('h1, h2, h3');
                    var titleText = heading ? (heading.innerText || '').trim() : '';
                    var detailKey = location.href + '|' + titleText;

                    if (bestEp && window._gtvDetailRouteDone !== detailKey) {
                        window._gtvDetailRouteDone = detailKey;
                        // 최신 회차 클릭 (내부 요소와 외부 박스 모두 클릭해 Vue @click 확실히 트리거)
                        bestEp.el.click();
                        if (bestEp.box !== bestEp.el) {
                            bestEp.box.click();
                        }
                        setTimeout(triggerVideoPlay, 400);
                        setTimeout(triggerVideoPlay, 1000);
                        setTimeout(triggerVideoPlay, 1800);
                        setTimeout(function() {
                            if (!triggerVideoPlay() && window.GoldTvBridge && window.GoldTvBridge.requestPlayerCenterTap) {
                                window.GoldTvBridge.requestPlayerCenterTap();
                            }
                        }, 2400);
                    } else if (hasActivePlayer && window._gtvAutoPlayKey !== detailKey) {
                        window._gtvAutoPlayKey = detailKey;
                        setTimeout(triggerVideoPlay, 400);
                        setTimeout(triggerVideoPlay, 1100);
                        setTimeout(function() {
                            if (!triggerVideoPlay() && window.GoldTvBridge && window.GoldTvBridge.requestPlayerCenterTap) {
                                window.GoldTvBridge.requestPlayerCenterTap();
                            }
                        }, 1800);
                    }
                }

                cleanDom();
                syncPlayerAndAutoPlay();

                if (!window._gtvContinuousTimer) {
                    window._gtvContinuousTimer = setInterval(function() {
                        cleanDom();
                        syncPlayerAndAutoPlay();
                    }, 250);
                }

                if (!window._goldtvObserver) {
                    window._goldtvObserver = new MutationObserver(function() {
                        cleanDom();
                        syncPlayerAndAutoPlay();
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

    private fun exitFullscreen() {
        if (customView == null) return
        fullscreenContainer.removeView(customView)
        fullscreenContainer.visibility = View.GONE
        mainLayout.visibility = View.VISIBLE
        topBar.visibility = View.VISIBLE
        isCinemaFullscreen = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        setSystemBarsHidden(false)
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
                if (customView != null) {
                    exitFullscreen()
                } else if (isCinemaFullscreen) {
                    exitCinemaFullscreen()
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
