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
                // 이미 오디오/영상이 재생 중이면 터치하지 않음 (일시정지 방지)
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
                        try {
                            clickTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                        } catch (e) {}
                        window.scrollTo(0, 0);
                        setTimeout(function() { if (window._gtvCleanNow) window._gtvCleanNow(); }, 100);
                        setTimeout(function() { if (window._gtvCleanNow) window._gtvCleanNow(); }, 300);
                        setTimeout(function() { if (window._gtvCleanNow) window._gtvCleanNow(); }, 700);
                        setTimeout(function() { if (window._gtvCleanNow) window._gtvCleanNow(); }, 1200);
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
                        setTimeout(function() { if (window._gtvCleanNow) window._gtvCleanNow(); }, 120);
                        setTimeout(function() { if (window._gtvCleanNow) window._gtvCleanNow(); }, 350);
                        setTimeout(function() { if (window._gtvCleanNow) window._gtvCleanNow(); }, 800);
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
                            *:focus {
                                outline: 2px solid #FFD700 !important;
                                outline-offset: 1px !important;
                            }
                        `;
                        root.appendChild(style);
                    }
                    return true;
                }

                ensureStyle();
                window.open = function() { return null; };

                function isPlayerRoute() {
                    return location.href.indexOf('PagePlayer') !== -1 || /[?&]ids=/.test(location.href);
                }

                function isSearchRoute() {
                    return location.href.indexOf('PageSearch') !== -1;
                }

                function isRootWrapper(el) {
                    if (!el || el === document.body || el === document.documentElement || el.id === 'app') return true;
                    if (el.parentElement && el.parentElement.id === 'app') return true;
                    if (el.tagName === 'MAIN' || el.querySelector('main, video, iframe')) return true;
                    return false;
                }

                function hasSectionHeading(txt) {
                    return txt.indexOf('영화 Movie') !== -1 ||
                           txt.indexOf('드라마 Drama') !== -1 ||
                           txt.indexOf('예능 Entertainment') !== -1 ||
                           txt.indexOf('시사 Education') !== -1 ||
                           txt.indexOf('애니메이션 Anime') !== -1;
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

                    var txt = (el.innerText || '').trim();
                    if (txt.indexOf('연관영상') !== -1 ||
                        txt.indexOf('라인') !== -1 ||
                        hasSectionHeading(txt)) {
                        return false;
                    }
                    if (containsEpisodeTokens(txt)) return false;

                    if (!el.querySelector('img, svg')) return false;

                    var rect = el.getBoundingClientRect();
                    var docTop = rect.top + (window.scrollY || window.pageYOffset || 0);
                    return rect.height >= 26 && rect.height <= 90 &&
                           docTop >= -2 && docTop <= 18 &&
                           rect.width >= window.innerWidth * 0.65;
                }

                function isProtectedContainer(el) {
                    if (isRootWrapper(el)) return true;
                    if (el.getAttribute('data-gtv-cinema-fs') === '1') return true;

                    if (isTopSiteHeader(el)) return false;

                    if (el.querySelector('img, video, iframe, input, h1, h2, h3')) return true;

                    var txt = el.innerText || '';
                    if (txt.indexOf('연관영상') !== -1 || txt.indexOf('라인') !== -1) {
                        return true;
                    }

                    if (isPlayerRoute() && containsEpisodeTokens(txt)) {
                        return true;
                    }

                    if (hasSectionHeading(txt)) {
                        return true;
                    }
                    return false;
                }

                function hideElement(el) {
                    if (!el || el.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(el)) return;
                    el.setAttribute('data-gtv-hidden', '1');
                    el.style.setProperty('display', 'none', 'important');
                }

                function hideSmallFooterBlock(el) {
                    if (isRootWrapper(el)) return;
                    if (el.offsetHeight > 180) return;
                    if (el.querySelectorAll('a').length > 12) return;
                    if (el.querySelector('img, video, iframe, h1, h2, h3')) return;
                    el.setAttribute('data-gtv-hidden', '1');
                    el.style.setProperty('display', 'none', 'important');
                }

                function getClickableTarget(el) {
                    return el.closest('button, a, li') || el;
                }

                function getMaxPillHeight() {
                    var vw = window.innerWidth || 980;
                    return Math.max(130, vw * 0.16);
                }

                // 필터 버튼이 이미 선택된 흰색(#FFFFFF) 상태인지 판별
                function isPillAlreadySelected(el) {
                    var nodes = [el];
                    if (el.parentElement) nodes.push(el.parentElement);
                    var firstChild = el.firstElementChild;
                    if (firstChild) nodes.push(firstChild);

                    for (var i = 0; i < nodes.length; i++) {
                        var bg = window.getComputedStyle(nodes[i]).backgroundColor || '';
                        var m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/);
                        if (m) {
                            var r = parseInt(m[1], 10), g = parseInt(m[2], 10), b = parseInt(m[3], 10);
                            if (r > 230 && g > 230 && b > 230) return true;
                        }
                    }
                    return false;
                }

                // 직계 자식이 모두 짧은 필터 버튼(이미지/제목 없음)으로만 이루어진 행인지 검증
                function isPurePillGroup(el) {
                    if (!el || isRootWrapper(el)) return false;
                    if (el.querySelector('img, video, iframe, input, h1, h2, h3')) return false;
                    if (hasSectionHeading(el.innerText || '')) return false;

                    var kids = el.children;
                    if (!kids || kids.length < 2) return false;

                    var maxPillH = getMaxPillHeight();
                    var vw = window.innerWidth || 980;
                    var validCount = 0;

                    for (var i = 0; i < kids.length; i++) {
                        var k = kids[i];
                        var kt = (k.innerText || '').trim();
                        if (kt.length === 0) {
                            // 빈 구분선/인디케이터 요소는 건너뜀
                            if (k.offsetHeight <= maxPillH) continue;
                            return false;
                        }
                        if (k.offsetHeight <= 0 || k.offsetHeight > maxPillH) return false;
                        if (k.offsetWidth > vw * 0.65) return false;
                        if (kt.length > 20) return false;
                        validCount++;
                    }
                    return validCount >= 2;
                }

                // 필터 행을 감싸는 단일 자식 가로 스크롤 컨테이너까지 함께 숨김
                function hidePillRowWithEmptyWrapper(row) {
                    if (!row || isProtectedContainer(row)) return;
                    var target = row;
                    var p = row.parentElement;
                    if (p && !isRootWrapper(p) && !isProtectedContainer(p) &&
                        p.children.length === 1 &&
                        p.offsetHeight <= getMaxPillHeight() * 1.35) {
                        target = p;
                    }
                    hideElement(target);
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

                function getPlayerIframeCenterNorm() {
                    var iframes = document.querySelectorAll('iframe');
                    for (var f = 0; f < iframes.length; f++) {
                        if (iframes[f].offsetWidth > 180 && iframes[f].offsetHeight > 120) {
                            var r = iframes[f].getBoundingClientRect();
                            if (r.width > 0 && r.height > 0 && window.innerWidth > 0 && window.innerHeight > 0) {
                                return {
                                    x: (r.left + r.width / 2) / window.innerWidth,
                                    y: (r.top + r.height / 2) / window.innerHeight
                                };
                            }
                        }
                    }
                    return null;
                }

                // 사용자가 회차 또는 라인 버튼을 클릭했을 때만 호출되는 재생 시작 보조기 (TVOS/모바일 공통)
                function triggerPlayAfterEpisodeClick(sessionToken) {
                    if (window._gtvEpisodePlayToken !== sessionToken) return;
                    ensureIframeAutoplayAttr();

                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        if (videos[v].offsetWidth > 120 && videos[v].offsetHeight > 80) {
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

                function armPlaybackForSelectedEpisode() {
                    window.scrollTo(0, 0);

                    var token = String(Date.now()) + '_' + Math.random();
                    window._gtvEpisodePlayToken = token;
                    var delays = [1100, 2200, 3400, 4600];
                    for (var d = 0; d < delays.length; d++) {
                        (function(delayMs) {
                            setTimeout(function() {
                                triggerPlayAfterEpisodeClick(token);
                            }, delayMs);
                        })(delays[d]);
                    }
                }

                window._gtvToggleRemotePlay = function() {
                    var v = document.querySelector('video');
                    if (v) {
                        if (v.paused) {
                            v.play().catch(function(){});
                        } else {
                            v.pause();
                        }
                        return;
                    }
                    window.scrollTo(0, 0);
                    var center = getPlayerIframeCenterNorm();
                    if (center && window.GoldTvBridge && window.GoldTvBridge.togglePlayerTap) {
                        window.GoldTvBridge.togglePlayerTap(center.x, center.y);
                    }
                };

                function isEpisodeOrLineButton(targetEl) {
                    if (!targetEl || !isPlayerRoute()) return false;
                    var box = targetEl.closest('button, a, li, div, span') || targetEl;
                    if (box.closest('header, footer, nav')) return false;
                    if (box.querySelector('img, video, iframe')) return false;
                    if (box.children.length > 2) return false;

                    var rect = box.getBoundingClientRect();
                    if (rect.width < 18 || rect.width > 360 || rect.height < 16 || rect.height > 130) return false;

                    var txt = (box.innerText || '').trim();
                    if (txt.length === 0 || txt.length > 28) return false;

                    if (/^(?:제\s*)?\d{1,6}\s*(?:화|회|부|편)$|^EP\.?\s*\d{1,6}$/i.test(txt)) return true;
                    if (/^0?\d{1,3}$/.test(txt)) return true;
                    if (/^(?:제\s*)?\d{1,4}[\/\.\-]\d{1,2}(?:[\/\.\-]\d{1,4})?(?:\s*(?:화|회|부|편))?$/.test(txt)) return true;
                    if (/^라인\s*\d*$/i.test(txt)) return true;
                    return false;
                }

                function ensureTvosFocusable() {
                    if (!isPlayerRoute()) return;
                    var items = document.querySelectorAll('div, span, li');
                    for (var i = 0; i < items.length; i++) {
                        var el = items[i];
                        if (el.hasAttribute('tabindex')) continue;
                        if (isEpisodeOrLineButton(el)) {
                            el.setAttribute('tabindex', '0');
                        }
                    }
                }

                if (!window._gtvEpisodeClickListenerAdded) {
                    window._gtvEpisodeClickListenerAdded = true;
                    document.addEventListener('click', function(e) {
                        if (isEpisodeOrLineButton(e.target)) {
                            armPlaybackForSelectedEpisode();
                        }
                    }, true);
                    document.addEventListener('keydown', function(e) {
                        if (e.key === 'Enter' || e.keyCode === 13 || e.keyCode === 23) {
                            if (isEpisodeOrLineButton(document.activeElement)) {
                                document.activeElement.click();
                                armPlaybackForSelectedEpisode();
                            }
                        }
                    }, true);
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

                    // 2. 모든 페이지 하단 사업자정보, 고객센터, 배너문의, 스포츠분석 블록 삭제
                    var badKeywords = [
                        '대표이사', '사업자정보확인', '사업자등록번호', '통신판매신고번호',
                        '상암산로', '고객센터', '1:1 게시판', 'All right reserved',
                        '배너문의', '대피소', '스포츠분석'
                    ];
                    var blocks = document.querySelectorAll('footer, section, nav, ul, div, p, a, span');
                    for (var i = 0; i < blocks.length; i++) {
                        var el = blocks[i];
                        if (el.getAttribute('data-gtv-hidden') === '1' || isRootWrapper(el)) continue;
                        var text = (el.innerText || '').trim();
                        if (text.length > 0 && text.length < 260) {
                            for (var k = 0; k < badKeywords.length; k++) {
                                if (text.indexOf(badKeywords[k]) !== -1) {
                                    var target = el;
                                    while (target.parentElement && !isRootWrapper(target.parentElement)) {
                                        var p = target.parentElement;
                                        if (p.offsetHeight > 0 && p.offsetHeight <= 150 &&
                                            p.querySelectorAll('a').length <= 12 &&
                                            (p.innerText || '').trim().length < 320) {
                                            target = p;
                                        } else {
                                            break;
                                        }
                                    }
                                    hideSmallFooterBlock(target);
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

                    // PagePlayer(상세/재생) 및 PageSearch(검색)에서는 회차·연관영상 보호
                    if (isPlayerRoute()) {
                        ensureTvosFocusable();
                        return;
                    }
                    if (isSearchRoute()) {
                        return;
                    }

                    // 3. 사이트 자체 카테고리 바 숨김
                    var navBars = document.querySelectorAll('nav, ul, div');
                    for (var n = 0; n < navBars.length; n++) {
                        var bar = navBars[n];
                        if (bar.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(bar)) continue;
                        if (bar.offsetHeight > 0 && bar.offsetHeight < 120) {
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

                    // 4. [1단계] 필터 줄을 숨기기 전 모든 '전체' 및 '최신순' 선택 확정
                    var maxPillH = getMaxPillHeight();
                    var selects = document.querySelectorAll('select');
                    for (var sl = 0; sl < selects.length; sl++) {
                        var sel = selects[sl];
                        for (var op = 0; op < sel.options.length; op++) {
                            var optText = (sel.options[op].text || '').trim();
                            if ((optText === '전체' || optText.indexOf('최신') !== -1) && sel.selectedIndex !== op) {
                                sel.selectedIndex = op;
                                sel.dispatchEvent(new Event('change', { bubbles: true }));
                                break;
                            }
                        }
                    }

                    var routeKey = location.href;
                    var leaves = document.querySelectorAll('button, a, li, span, div');
                    for (var a = 0; a < leaves.length; a++) {
                        var pill = leaves[a];
                        if (pill.children.length > 0) continue;
                        var pillLabel = (pill.innerText || '').trim();
                        if (pillLabel === '전체' || pillLabel === '최신순') {
                            var clickPill = getClickableTarget(pill);
                            if (clickPill.offsetHeight > 0 && clickPill.offsetHeight <= maxPillH &&
                                !isPillAlreadySelected(clickPill) &&
                                clickPill.dataset.gtvAppliedRoute !== routeKey) {
                                clickPill.dataset.gtvAppliedRoute = routeKey;
                                clickPill.click();
                            }
                        }
                    }

                    // 5. [2단계] '전체'·'최신순'·'인기순'을 포함한 필터 줄(월,화 / 한국 / 판타지 / 2026 등) 통째로 숨김
                    for (var b = 0; b < leaves.length; b++) {
                        var leaf = leaves[b];
                        if (leaf.children.length > 0) continue;
                        if (leaf.closest('[data-gtv-hidden="1"]')) continue;
                        var label = (leaf.innerText || '').trim();
                        if (label !== '전체' && label !== '최신순' && label !== '인기순') continue;

                        var targetGroup = null;
                        var cur = leaf.parentElement;
                        for (var up = 0; up < 6 && cur && !isRootWrapper(cur); up++) {
                            if (isPurePillGroup(cur)) {
                                targetGroup = cur;
                            }
                            cur = cur.parentElement;
                        }
                        if (targetGroup) {
                            hidePillRowWithEmptyWrapper(targetGroup);
                        }
                    }

                    // 6. [3단계] '전체' 텍스트가 없는 상단 보조 필터 줄(포스터 위쪽 노란색 칩 행) 추가 숨김
                    var firstPoster = document.querySelector('img:not([src*=".gif"])');
                    var posterCutoffDocTop = 900;
                    if (firstPoster && firstPoster.offsetHeight > 60) {
                        var pr = firstPoster.getBoundingClientRect();
                        var pTop = pr.top + (window.scrollY || window.pageYOffset || 0);
                        if (pTop > 40) posterCutoffDocTop = pTop;
                    }

                    var groups = document.querySelectorAll('div, ul, nav');
                    for (var g = 0; g < groups.length; g++) {
                        var grp = groups[g];
                        if (grp.getAttribute('data-gtv-hidden') === '1' || grp.closest('[data-gtv-hidden="1"]')) continue;
                        if (!isPurePillGroup(grp)) continue;

                        var gr = grp.getBoundingClientRect();
                        var gDocTop = gr.top + (window.scrollY || window.pageYOffset || 0);
                        if (gDocTop < posterCutoffDocTop) {
                            hidePillRowWithEmptyWrapper(grp);
                        }
                    }
                }

                window._gtvCleanNow = cleanDom;

                // 플레이어 감지 (상단 '전체화면' 버튼 표시용)
                function syncPlayerVisibility() {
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
