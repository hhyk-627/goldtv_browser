package com.goldtv.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Message
import android.view.KeyEvent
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
        fun onSearchStatus(status: String) {
            runOnUiThread {
                if (status == "NO_INPUT") {
                    Toast.makeText(
                        this@MainActivity,
                        "사이트 검색창을 찾지 못했습니다. 상단 돋보기 아이콘을 직접 눌러주세요.",
                        Toast.LENGTH_LONG
                    ).show()
                }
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
            closeSearchBar(resetSiteHeader = true)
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
                closeSearchBar(resetSiteHeader = true)
                highlightTab(button)
                btnFullscreen.visibility = View.GONE
                selectSpaCategory(label)
            }
        }

        btnSearch.setOnClickListener {
            if (searchBar.visibility == View.VISIBLE) {
                closeSearchBar(resetSiteHeader = false)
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
            closeSearchBar(resetSiteHeader = true)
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
        // 검색창을 열 때마다 이전 입력 문자를 완전히 초기화
        etSearch.setText("")
        searchBar.visibility = View.VISIBLE
        etSearch.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT)

        // 사이트 상단 검색 영역을 잠금 해제하고 돋보기 버튼을 미리 열어둠
        val preOpenJs = """
            (function() {
                window._gtvSearchMode = true;

                function revealAll(root) {
                    if (!root || root === document.body || root === document.documentElement) return;
                    root.removeAttribute('data-gtv-hidden');
                    root.style.removeProperty('display');
                    root.style.removeProperty('visibility');
                    root.style.removeProperty('height');
                    root.style.removeProperty('max-height');
                    var hidden = root.querySelectorAll('[data-gtv-hidden="1"]');
                    for (var i = 0; i < hidden.length; i++) {
                        hidden[i].removeAttribute('data-gtv-hidden');
                        hidden[i].style.removeProperty('display');
                        hidden[i].style.removeProperty('visibility');
                        hidden[i].style.removeProperty('height');
                        hidden[i].style.removeProperty('max-height');
                    }
                }

                var header = document.querySelector('[data-gtv-site-header="1"]') || document.querySelector('header');
                if (header) {
                    revealAll(header);
                }

                // 상단(top <= 120)에 숨겨진 바가 더 있다면 모두 복원
                var allBars = document.querySelectorAll('header, nav, div');
                for (var b = 0; b < allBars.length; b++) {
                    var el = allBars[b];
                    if (el.getAttribute('data-gtv-hidden') === '1') {
                        var t = (el.innerText || '').replace(/\s+/g, '').toLowerCase();
                        if (t.indexOf('대표이사') === -1 && t.indexOf('사업자') === -1 && t.indexOf('스포츠분석') === -1) {
                            if (el.offsetTop <= 120) {
                                revealAll(el);
                            }
                        }
                    }
                }

                // 아직 input이 안 열려 있으면 상단 우측 돋보기 아이콘(img, svg, i, button, a) 클릭
                if (!document.querySelector('input:not([type="hidden"])')) {
                    var candidates = document.querySelectorAll('header button, header a, header svg, header img, header i, [data-gtv-site-header="1"] button, [data-gtv-site-header="1"] a, [data-gtv-site-header="1"] svg, [data-gtv-site-header="1"] img, [data-gtv-site-header="1"] i');
                    var best = null;
                    var maxLeft = -1;
                    for (var k = 0; k < candidates.length; k++) {
                        var c = candidates[k];
                        var cls = (c.className || '').toString().toLowerCase();
                        var alt = (c.getAttribute('alt') || '').toLowerCase();
                        var src = (c.getAttribute('src') || '').toLowerCase();
                        var aria = (c.getAttribute('aria-label') || '').toLowerCase();
                        if (cls.indexOf('search') !== -1 || alt.indexOf('search') !== -1 || alt.indexOf('검색') !== -1 ||
                            src.indexOf('search') !== -1 || aria.indexOf('search') !== -1) {
                            best = c;
                            break;
                        }
                        var r = c.getBoundingClientRect();
                        if (r.width >= 10 && r.width <= 70 && r.height >= 10 && r.height <= 70 && r.left > maxLeft) {
                            maxLeft = r.left;
                            best = c;
                        }
                    }
                    if (best) {
                        var clickTarget = best.closest('button, a, [role="button"]') || best;
                        if (clickTarget.tagName && clickTarget.tagName.toLowerCase() === 'path' && clickTarget.parentElement) {
                            clickTarget = clickTarget.parentElement;
                        }
                        try { clickTarget.click(); } catch (e) {}
                        try {
                            clickTarget.dispatchEvent(new MouseEvent('click', { view: window, bubbles: true, cancelable: true }));
                        } catch (e) {}
                    }
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(preOpenJs, null)
    }

    private fun closeSearchBar(resetSiteHeader: Boolean) {
        searchBar.visibility = View.GONE
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
        if (resetSiteHeader) {
            webView.evaluateJavascript("window._gtvSearchMode = false;", null)
        }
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

        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
        searchBar.visibility = View.GONE
        btnFullscreen.visibility = View.GONE

        val escaped = keyword
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("'", "\\'")

        val js = """
            (function() {
                var query = "$escaped";
                window._gtvSearchMode = true;

                function unhideNode(node) {
                    if (!node || node === document.body || node === document.documentElement) return;
                    node.removeAttribute('data-gtv-hidden');
                    node.style.removeProperty('display');
                    node.style.removeProperty('visibility');
                    node.style.removeProperty('height');
                    node.style.removeProperty('max-height');
                }

                function unhideTree(root) {
                    if (!root) return;
                    unhideNode(root);
                    var list = root.querySelectorAll('[data-gtv-hidden="1"]');
                    for (var i = 0; i < list.length; i++) {
                        unhideNode(list[i]);
                    }
                }

                function safeClick(el) {
                    if (!el) return;
                    var target = el.closest('button, a, [role="button"]') || el;
                    if (target.tagName && target.tagName.toLowerCase() === 'path' && target.parentElement) {
                        target = target.parentElement;
                    }
                    try { target.click(); } catch (e) {}
                    try {
                        target.dispatchEvent(new MouseEvent('click', { view: window, bubbles: true, cancelable: true }));
                    } catch (e) {}
                }

                // 1. 숨겨진 상단 바 전체 복원 후 돋보기 아이콘 클릭
                var header = document.querySelector('[data-gtv-site-header="1"]') || document.querySelector('header');
                if (header) {
                    unhideTree(header);
                }

                if (!document.querySelector('input:not([type="hidden"])')) {
                    var scope = header || document.body;
                    var icons = scope.querySelectorAll('button, a, svg, img, i, span, div');
                    var searchBtn = null;
                    var maxLeft = -1;
                    for (var k = 0; k < icons.length; k++) {
                        var el = icons[k];
                        if (el === header) continue;
                        var r = el.getBoundingClientRect();
                        if (r.top > 130 || r.width < 10 || r.width > 75 || r.height < 10 || r.height > 75) continue;

                        var cls = (el.className || '').toString().toLowerCase();
                        var alt = (el.getAttribute('alt') || '').toLowerCase();
                        var src = (el.getAttribute('src') || '').toLowerCase();
                        var aria = (el.getAttribute('aria-label') || '').toLowerCase();

                        if (cls.indexOf('search') !== -1 || alt.indexOf('search') !== -1 || alt.indexOf('검색') !== -1 ||
                            src.indexOf('search') !== -1 || aria.indexOf('search') !== -1) {
                            searchBtn = el;
                            break;
                        }
                        if (r.left > maxLeft) {
                            maxLeft = r.left;
                            searchBtn = el;
                        }
                    }
                    if (searchBtn) {
                        safeClick(searchBtn);
                    }
                }

                // 2. Vue 검색 입력창 탐색 및 검색어 주입/제출 (최대 8회 확인)
                function submitToVueInput(attempt) {
                    var inputs = document.querySelectorAll('input');
                    var targetInput = null;
                    for (var i = 0; i < inputs.length; i++) {
                        var inp = inputs[i];
                        var t = (inp.type || 'text').toLowerCase();
                        if (t === 'hidden' || t === 'checkbox' || t === 'radio' || t === 'button' || t === 'submit') continue;
                        targetInput = inp;
                        var ph = (inp.placeholder || '').toLowerCase();
                        if (ph.indexOf('검색') !== -1 || ph.indexOf('search') !== -1 || inp.offsetParent !== null) {
                            break;
                        }
                    }

                    if (!targetInput) {
                        if (attempt < 8) {
                            setTimeout(function() { submitToVueInput(attempt + 1); }, 160);
                        } else if (window.GoldTvBridge && window.GoldTvBridge.onSearchStatus) {
                            window.GoldTvBridge.onSearchStatus("NO_INPUT");
                        }
                        return;
                    }

                    var p = targetInput;
                    while (p && p !== document.body) {
                        unhideNode(p);
                        p = p.parentElement;
                    }

                    targetInput.focus();
                    targetInput.click();
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                    setter.call(targetInput, query);

                    targetInput.dispatchEvent(new Event('focus', { bubbles: true }));
                    targetInput.dispatchEvent(new Event('compositionstart', { bubbles: true }));
                    targetInput.dispatchEvent(new Event('input', { bubbles: true }));
                    targetInput.dispatchEvent(new Event('compositionend', { bubbles: true }));
                    targetInput.dispatchEvent(new Event('change', { bubbles: true }));

                    var enterOpts = { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true };
                    targetInput.dispatchEvent(new KeyboardEvent('keydown', enterOpts));
                    targetInput.dispatchEvent(new KeyboardEvent('keypress', enterOpts));
                    targetInput.dispatchEvent(new KeyboardEvent('keyup', enterOpts));

                    var form = targetInput.closest('form');
                    if (form) {
                        form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
                    }

                    // 입력창 우측의 검색 실행 아이콘/버튼만 클릭 (닫기/초기화 X 버튼 제외)
                    var inputRect = targetInput.getBoundingClientRect();
                    var wrap = targetInput.parentElement;
                    var submitTarget = null;
                    var rightmostX = -1;

                    for (var up = 0; up < 3 && wrap && wrap !== document.body; up++) {
                        var btns = wrap.querySelectorAll('button, a, svg, img, i, span');
                        for (var s = 0; s < btns.length; s++) {
                            var b = btns[s];
                            if (b === targetInput || b.contains(targetInput)) continue;
                            var bCls = (b.className || '').toString().toLowerCase();
                            var bAria = (b.getAttribute('aria-label') || '').toLowerCase();
                            var bAlt = (b.getAttribute('alt') || '').toLowerCase();
                            if (bCls.indexOf('close') !== -1 || bCls.indexOf('clear') !== -1 || bCls.indexOf('back') !== -1 ||
                                bAria.indexOf('close') !== -1 || bAria.indexOf('clear') !== -1 || bAlt.indexOf('닫기') !== -1) {
                                continue;
                            }
                            var br = b.getBoundingClientRect();
                            if (br.width >= 10 && br.height >= 10 && br.left >= inputRect.left) {
                                if (bCls.indexOf('search') !== -1 || bAria.indexOf('search') !== -1 ||
                                    bAlt.indexOf('search') !== -1 || bAlt.indexOf('검색') !== -1 ||
                                    (b.innerText || '').trim() === '검색') {
                                    submitTarget = b;
                                    rightmostX = 99999;
                                } else if (br.left > rightmostX) {
                                    rightmostX = br.left;
                                    submitTarget = b;
                                }
                            }
                        }
                        if (submitTarget) break;
                        wrap = wrap.parentElement;
                    }

                    if (submitTarget) {
                        safeClick(submitTarget);
                    }
                }

                setTimeout(function() { submitToVueInput(0); }, 180);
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
                window._gtvSearchMode = false;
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

                function isProtectedContainer(el) {
                    if (!el || el === document.body || el === document.documentElement || el.id === 'app') return true;
                    if (el.parentElement && el.parentElement.id === 'app') return true;
                    if (el.getAttribute('data-gtv-cinema-fs') === '1') return true;
                    if (el.querySelector('video, iframe, input')) return true;
                    if (el.offsetHeight > 320) return true;
                    if (el.querySelectorAll('img').length >= 2) return true;
                    // 검색 모드이거나 검색 URL일 때는 포스터 1개만 있는 검색 결과 카드도 보호
                    if ((window._gtvSearchMode || location.href.toLowerCase().indexOf('search') !== -1) &&
                        el.querySelector('img')) {
                        return true;
                    }
                    var txt = el.innerText || '';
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

                    // 1. 상단 햄버거 + Gold TV 로고 + 검색 아이콘 바 숨김 (검색 중 제외)
                    if (!window._gtvSearchMode) {
                        var topBlocks = document.querySelectorAll('header, nav, div');
                        for (var h = 0; h < topBlocks.length; h++) {
                            var hdr = topBlocks[h];
                            if (hdr.getAttribute('data-gtv-hidden') === '1' || isProtectedContainer(hdr)) continue;
                            var hOff = hdr.offsetHeight;
                            if (hOff >= 30 && hOff <= 110 && hdr.offsetTop <= 110) {
                                var htmlLower = (hdr.innerHTML || '').toLowerCase();
                                var textNorm = (hdr.innerText || '').replace(/\s+/g, '').toLowerCase();
                                if (textNorm.indexOf('goldtv') !== -1 ||
                                    textNorm.indexOf('배너문의') !== -1 ||
                                    textNorm.indexOf('대피소') !== -1 ||
                                    (htmlLower.indexOf('gold') !== -1 && hdr.querySelectorAll('svg, img').length >= 1) ||
                                    (hdr.querySelectorAll('svg').length >= 2 && textNorm.length > 0 && textNorm.length <= 15)) {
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

                    // 3. 필터 4줄('전체'...) 및 정렬 1줄('최신순' / '인기순') 강제 선택 후 숨김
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
                            if (!isPillActive(clickLatest) && !clickLatest.dataset.gtvLatestClicked) {
                                clickLatest.dataset.gtvLatestClicked = '1';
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

                function playVideoCleanly() {
                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        var vid = videos[v];
                        if (vid.paused) {
                            vid.play().catch(function() {});
                        }
                    }
                }

                // 5. 플레이어 감지 및 상세페이지 최신 회차 자동 선택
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

                    var bodyTxt = document.body ? (document.body.innerText || '') : '';
                    var isListPage = (
                        bodyTxt.indexOf('Movie') !== -1 ||
                        bodyTxt.indexOf('Drama') !== -1 ||
                        bodyTxt.indexOf('Entertainment') !== -1 ||
                        bodyTxt.indexOf('Education') !== -1 ||
                        bodyTxt.indexOf('Anime') !== -1
                    ) && !hasActivePlayer;

                    if (isListPage) {
                        window._gtvLatestEpSelectedKey = null;
                        return;
                    }

                    var allNodes = document.querySelectorAll('button, a, li, div, span');
                    var epItems = [];
                    for (var i = 0; i < allNodes.length; i++) {
                        var el = allNodes[i];
                        if (el.getAttribute('data-gtv-hidden') === '1' || el.closest('[data-gtv-hidden="1"]')) continue;
                        if (el.children.length > 3) continue;
                        var cardImg = el.querySelector('img');
                        if (cardImg && (cardImg.offsetHeight > 90 || cardImg.naturalHeight > 90)) continue;

                        var txt = (el.innerText || '').trim();
                        if (txt.length === 0 || txt.length > 35) continue;

                        var m = txt.match(/^(?:제\s*)?(\d{1,6})\s*(?:화|회|부|편)$|^EP\.?\s*(\d{1,6})$/i);
                        if (m) {
                            var num = parseInt(m[1] || m[2], 10);
                            if (!isNaN(num)) {
                                var clickBox = getClickableTarget(el);
                                epItems.push({ el: el, box: clickBox, num: num });
                            }
                        }
                    }

                    if (epItems.length >= 2) {
                        var bestEp = epItems[0];
                        for (var c = 1; c < epItems.length; c++) {
                            if (epItems[c].num > bestEp.num) {
                                bestEp = epItems[c];
                            }
                        }
                        var heading = document.querySelector('h1, h2, h3');
                        var titleText = heading ? (heading.innerText || '').trim() : '';
                        var epKey = location.href + '|' + titleText + '|' + epItems.length;

                        if (window._gtvLatestEpSelectedKey !== epKey) {
                            window._gtvLatestEpSelectedKey = epKey;
                            if (!isPillActive(bestEp.box) && !isPillActive(bestEp.el)) {
                                bestEp.box.click();
                            }
                            setTimeout(playVideoCleanly, 500);
                            setTimeout(playVideoCleanly, 1300);
                        }
                    } else if (hasActivePlayer) {
                        playVideoCleanly();
                    }
                }

                cleanDom();
                syncPlayerAndAutoPlay();

                if (!window._gtvBootTimer) {
                    var bootTicks = 0;
                    window._gtvBootTimer = setInterval(function() {
                        cleanDom();
                        bootTicks++;
                        if (bootTicks > 65) {
                            clearInterval(window._gtvBootTimer);
                            window._gtvBootTimer = null;
                        }
                    }, 60);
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
                    closeSearchBar(resetSiteHeader = true)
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
