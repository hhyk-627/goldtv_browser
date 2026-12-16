package com.goldtv.browser

import android.annotation.SuppressLint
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
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var mainLayout: LinearLayout
    private lateinit var fullscreenContainer: FrameLayout
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        mainLayout = findViewById(R.id.mainLayout)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        webView = findViewById(R.id.webView)

        setupTopMenu()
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
        (menuButtons + btnSearch).forEach { it.onFocusChangeListener = focusListener }

        btnHome.setOnClickListener {
            highlightTab(btnHome)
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
                highlightTab(button)
                selectSpaCategory(label)
            }
        }

        btnSearch.setOnClickListener {
            triggerPageSearch()
        }

        highlightTab(btnHome)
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
                var candidates = document.querySelectorAll('nav a, nav li, nav button, ul a, ul li, a, button, li, span');
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var tag = el.tagName;
                    if (tag === 'H1' || tag === 'H2' || tag === 'H3') continue;
                    if (el.children.length > 2) continue;
                    var txt = (el.innerText || el.textContent || '').replace(/\s+/g, '');
                    if (txt === target) {
                        el.click();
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

    private fun triggerPageSearch() {
        val js = """
            (function() {
                // 1. 숨겨진 상단 헤더의 검색(돋보기) 버튼 먼저 트리거
                var header = document.querySelector('[data-gtv-site-header="1"]') || document.querySelector('header');
                if (header) {
                    var icons = header.querySelectorAll('button, a, i, span, svg, div');
                    for (var k = 0; k < icons.length; k++) {
                        var el = icons[k];
                        var cls = (el.className || '').toString().toLowerCase();
                        var aria = (el.getAttribute('aria-label') || '').toLowerCase();
                        if (cls.indexOf('search') !== -1 || aria.indexOf('search') !== -1 || el.tagName.toLowerCase() === 'svg') {
                            var rect = el.getBoundingClientRect();
                            // 오른쪽 돋보기 위치(x > 150) 또는 search 클래스 클릭
                            if (cls.indexOf('search') !== -1 || aria.indexOf('search') !== -1 || rect.left > 150) {
                                el.click();
                                break;
                            }
                        }
                    }
                }
                // 2. 열린 검색 입력창에 포커스
                setTimeout(function() {
                    var inputs = document.querySelectorAll('input[type="text"], input[type="search"], input:not([type])');
                    for (var i = 0; i < inputs.length; i++) {
                        var inp = inputs[i];
                        if (inp.offsetParent !== null) {
                            inp.scrollIntoView({behavior: 'smooth', block: 'center'});
                            inp.focus();
                            inp.click();
                            return;
                        }
                    }
                }, 150);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor("#121212"))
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
                injectPageEnhancer()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectPageEnhancer()
                val category = pendingCategory
                if (category != null) {
                    pendingCategory = null
                    webView.postDelayed({ selectSpaCategory(category) }, 600)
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

    private fun injectPageEnhancer() {
        val js = """
            (function() {
                if (!document.getElementById('goldtv-clean-style')) {
                    var style = document.createElement('style');
                    style.id = 'goldtv-clean-style';
                    style.innerHTML = `
                        [class*="banner"], [id*="banner"],
                        [class*="popup"], [id*="popup"],
                        [class*="modal"], [id*="modal"],
                        [class*="ad-"], [class*="ads"], [id*="ad-"],
                        a[href*="toto"], a[href*="casino"], a[href*="bet"],
                        a[target="_blank"],
                        img[src*=".gif"],
                        footer, [class*="footer"],
                        [data-gtv-hidden="1"] {
                            display: none !important;
                            visibility: hidden !important;
                            height: 0 !important;
                            min-height: 0 !important;
                            margin: 0 !important;
                            padding: 0 !important;
                            overflow: hidden !important;
                        }
                        body {
                            background-color: #121212 !important;
                            padding-top: 0 !important;
                            padding-bottom: 12px !important;
                        }
                    `;
                    (document.head || document.documentElement).appendChild(style);
                }

                window.open = function() { return null; };

                // 알약 버튼이 흰색(활성 상태)인지 판별
                function isPillActive(el) {
                    var bg = window.getComputedStyle(el).backgroundColor || '';
                    var m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/);
                    if (!m) return false;
                    var r = parseInt(m[1], 10), g = parseInt(m[2], 10), b = parseInt(m[3], 10);
                    return (r > 230 && g > 230 && b > 230);
                }

                function hideElement(el) {
                    if (!el || el === document.body || el === document.documentElement || el.id === 'app') return;
                    el.setAttribute('data-gtv-hidden', '1');
                    el.style.setProperty('display', 'none', 'important');
                }

                function cleanDom() {
                    // [수정 1] 햄버거 버튼 + Gold TV 로고 + 검색 아이콘이 있는 사이트 상단 헤더 숨김
                    var headers = document.querySelectorAll('header, nav, div');
                    for (var h = 0; h < headers.length; h++) {
                        var hdr = headers[h];
                        if (hdr.getAttribute('data-gtv-hidden') === '1') continue;
                        var rect = hdr.getBoundingClientRect();
                        if (rect.top >= -5 && rect.top <= 90 && rect.height >= 36 && rect.height <= 90) {
                            var htmlLower = (hdr.innerHTML || '').toLowerCase();
                            var textNorm = (hdr.innerText || '').replace(/\s+/g, '').toLowerCase();
                            if (textNorm === 'goldtv' || (htmlLower.indexOf('gold') !== -1 && htmlLower.indexOf('logo') !== -1)) {
                                hdr.setAttribute('data-gtv-site-header', '1');
                                hideElement(hdr);
                                continue;
                            }
                        }
                    }

                    // [수정 2] 3번째 줄 사이트 자체 카테고리 바 (영화, 드라마, 예능, 시사...) 숨김
                    var navBars = document.querySelectorAll('nav, ul, div');
                    for (var n = 0; n < navBars.length; n++) {
                        var bar = navBars[n];
                        if (bar.getAttribute('data-gtv-hidden') === '1') continue;
                        var t = (bar.innerText || '').replace(/\s+/g, '');
                        if (t.length > 0 && t.length < 60 &&
                            t.indexOf('영화') !== -1 &&
                            t.indexOf('드라마') !== -1 &&
                            t.indexOf('예능') !== -1 &&
                            t.indexOf('시사') !== -1) {
                            hideElement(bar);
                        }
                    }

                    // [수정 3] 필터 아이콘/알약 제거 전 '전체' 및 '최신순' 강제 선택 후 숨김
                    var buttons = document.querySelectorAll('button, a, li, span, div');
                    for (var b = 0; b < buttons.length; b++) {
                        var btn = buttons[b];
                        if (btn.children.length > 1) continue;
                        var label = (btn.innerText || '').trim();

                        if (label === '전체') {
                            if (!isPillActive(btn) && !btn.dataset.gtvAllApplied) {
                                btn.dataset.gtvAllApplied = '1';
                                btn.click();
                            }
                            var filterRow = btn.parentElement;
                            if (filterRow && filterRow.children.length >= 3) {
                                hideElement(filterRow);
                            }
                        } else if (label === '최신순') {
                            if (!isPillActive(btn) && !btn.dataset.gtvLatestApplied) {
                                btn.dataset.gtvLatestApplied = '1';
                                btn.click();
                            }
                            var sortRow = btn.parentElement;
                            if (sortRow && (sortRow.innerText || '').indexOf('인기순') !== -1) {
                                hideElement(sortRow);
                            }
                        }
                    }

                    // 기존 광고/하단 고정 바 제거
                    var badKeywords = ['배너문의', '대피소', '스포츠분석', '사업자등록번호', '통신판매신고번호'];
                    var nodes = document.querySelectorAll('div, section, nav, ul, p, a, span');
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        if (el.dataset.gtvChecked) continue;
                        var text = (el.innerText || '').trim();
                        if (text.length > 0 && text.length < 160) {
                            for (var k = 0; k < badKeywords.length; k++) {
                                if (text.indexOf(badKeywords[k]) !== -1) {
                                    var target = el.closest('div, section, nav, ul') || el;
                                    hideElement(target);
                                    break;
                                }
                            }
                        }
                        var st = window.getComputedStyle(el);
                        if (st && st.position === 'fixed' && parseInt(st.bottom, 10) <= 20) {
                            hideElement(el);
                        }
                        el.dataset.gtvChecked = '1';
                    }

                    var links = document.querySelectorAll('a[href^="http"]');
                    for (var j = 0; j < links.length; j++) {
                        var href = links[j].href || '';
                        if (href.indexOf('goldtv20.com') === -1) {
                            hideElement(links[j]);
                        }
                    }
                }

                // [수정 4 - 추정 로직] 상세 페이지 진입 시 최신 회차 자동 선택 및 자동 재생
                function autoSelectLatestAndPlay() {
                    var pageKey = location.href + '|' + (document.title || '');
                    var candidates = document.querySelectorAll('button, a, li, span, div');
                    var bestEpEl = null;
                    var bestEpNum = -1;

                    for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (el.children.length > 1) continue;
                        if (el.closest('[data-gtv-hidden="1"]')) continue;
                        var txt = (el.innerText || '').trim();
                        if (txt.length === 0 || txt.length > 20) continue;

                        // '제 5 화', '5화', '261215회' 형태만 회차로 인식 (연도 2026 등 오클릭 방지)
                        var m = txt.match(/^제?\s*(\d{1,6})\s*(화|회)$/);
                        if (m) {
                            var num = parseInt(m[1], 10);
                            if (num > bestEpNum) {
                                bestEpNum = num;
                                bestEpEl = el;
                            }
                        }
                    }

                    if (bestEpEl && window._gtvAutoEpKey !== pageKey) {
                        window._gtvAutoEpKey = pageKey;
                        if (!isPillActive(bestEpEl)) {
                            bestEpEl.click();
                        }
                    }

                    // 비디오 자동 재생 시도
                    var tryPlay = function() {
                        var videos = document.querySelectorAll('video');
                        for (var v = 0; v < videos.length; v++) {
                            if (videos[v].paused) {
                                videos[v].play().catch(function(){});
                            }
                        }
                    };
                    setTimeout(tryPlay, 400);
                    setTimeout(tryPlay, 1100);
                }

                cleanDom();
                autoSelectLatestAndPlay();

                if (!window._goldtvObserver) {
                    window._goldtvObserver = new MutationObserver(function() {
                        cleanDom();
                        autoSelectLatestAndPlay();
                    });
                    if (document.body) {
                        window._goldtvObserver.observe(document.body, { childList: true, subtree: true });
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
