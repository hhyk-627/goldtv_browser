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
    private lateinit var topBar: LinearLayout
    private lateinit var fullscreenContainer: FrameLayout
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        mainLayout = findViewById(R.id.mainLayout)
        topBar = findViewById(R.id.topBar)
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
        val btnFullscreen: Button = findViewById(R.id.btnFullscreen)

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

        btnFullscreen.setOnClickListener {
            enterVideoFullscreen()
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
                var header = document.querySelector('[data-gtv-site-header="1"]') || document.querySelector('header');
                if (header) {
                    var icons = header.querySelectorAll('button, a, i, span, svg, div');
                    for (var k = 0; k < icons.length; k++) {
                        var el = icons[k];
                        var cls = (el.className || '').toString().toLowerCase();
                        var aria = (el.getAttribute('aria-label') || '').toLowerCase();
                        if (cls.indexOf('search') !== -1 || aria.indexOf('search') !== -1 || el.tagName.toLowerCase() === 'svg') {
                            var rect = el.getBoundingClientRect();
                            if (cls.indexOf('search') !== -1 || aria.indexOf('search') !== -1 || rect.left > 150) {
                                el.click();
                                break;
                            }
                        }
                    }
                }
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

    // TVOS 리모컨 및 터치 공용 전체화면 진입
    private fun enterVideoFullscreen() {
        val js = """
            (function() {
                var video = document.querySelector('video');
                if (video) {
                    try {
                        if (video.paused) video.play().catch(function(){});
                        if (video.webkitEnterFullscreen) {
                            video.webkitEnterFullscreen();
                            return "NATIVE_FS";
                        }
                        if (video.requestFullscreen) {
                            video.requestFullscreen();
                            return "NATIVE_FS";
                        }
                    } catch (e) {}
                }

                // 플레이어 내 전체화면 버튼 탐색 후 클릭
                var fsBtns = document.querySelectorAll('[class*="fullscreen"], [aria-label*="전체"], [aria-label*="Fullscreen"], [title*="전체"], [title*="Fullscreen"]');
                for (var i = 0; i < fsBtns.length; i++) {
                    if (fsBtns[i].offsetParent !== null) {
                        fsBtns[i].click();
                        return "BTN_FS";
                    }
                }

                // iframe 또는 플레이어 컨테이너 꽉 채우기 모드(시네마 전체화면)
                var target = video || document.querySelector('iframe[src*="http"], [class*="player"], [id*="player"]');
                if (target) {
                    var wrap = target.closest('[class*="player"], [id*="player"], .video-js, .plyr') || target;
                    wrap.setAttribute('data-gtv-cinema-fs', '1');
                    document.body.style.overflow = 'hidden';
                    return "CINEMA_FS";
                }
                return "NO_PLAYER";
            })();
        """.trimIndent()

        webView.evaluateJavascript(js) { result ->
            if (result != null && result.contains("NO_PLAYER")) {
                Toast.makeText(this, "재생 중인 영상 화면에서 전체화면을 눌러주세요", Toast.LENGTH_SHORT).show()
            } else {
                isCinemaFullscreen = true
                topBar.visibility = View.GONE
                setSystemBarsHidden(true)
            }
        }
    }

    private fun exitCinemaFullscreen() {
        if (!isCinemaFullscreen) return
        isCinemaFullscreen = false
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
                webView.postDelayed({ injectPageEnhancer() }, 50)
                webView.postDelayed({ injectPageEnhancer() }, 150)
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
                    webView.postDelayed({ selectSpaCategory(category) }, 400)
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
                function ensureStyle() {
                    var root = document.head || document.documentElement;
                    if (!root) return false;
                    if (!document.getElementById('goldtv-clean-style')) {
                        var style = document.createElement('style');
                        style.id = 'goldtv-clean-style';
                        style.innerHTML = `
                            header, [class*="header"], [id*="header"],
                            [class*="navbar"], [class*="nav-bar"],
                            [class*="topbar"], [class*="top-bar"],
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
                    ensureStyle();

                    // [수정 1] 햄버거 버튼 + Gold TV 로고 + 검색 아이콘 상단 바 즉시 숨김
                    var topBlocks = document.querySelectorAll('header, nav, div');
                    for (var h = 0; h < topBlocks.length; h++) {
                        var hdr = topBlocks[h];
                        if (hdr.getAttribute('data-gtv-hidden') === '1') continue;
                        var rect = hdr.getBoundingClientRect();
                        if (rect.height >= 34 && rect.height <= 95 && rect.top >= -5 && rect.top <= 95) {
                            var htmlLower = (hdr.innerHTML || '').toLowerCase();
                            var textNorm = (hdr.innerText || '').replace(/\s+/g, '').toLowerCase();
                            if (textNorm === 'goldtv' ||
                                htmlLower.indexOf('gold') !== -1 ||
                                (hdr.querySelectorAll('svg').length >= 2 && textNorm.length <= 12)) {
                                hdr.setAttribute('data-gtv-site-header', '1');
                                hideElement(hdr);
                            }
                        }
                    }

                    // [수정 2] 3번째 줄 사이트 자체 카테고리 바 (영화, 드라마, 예능, 시사...) 숨김
                    var navBars = document.querySelectorAll('nav, ul, div');
                    for (var n = 0; n < navBars.length; n++) {
                        var bar = navBars[n];
                        if (bar.getAttribute('data-gtv-hidden') === '1') continue;
                        var t = (bar.innerText || '').replace(/\s+/g, '');
                        if (t.length > 0 && t.length < 70 &&
                            t.indexOf('영화') !== -1 &&
                            t.indexOf('드라마') !== -1 &&
                            t.indexOf('예능') !== -1 &&
                            t.indexOf('시사') !== -1) {
                            hideElement(bar);
                        }
                    }

                    // [수정 3] 필터 행: '전체' 및 '최신순' 자동 선택 후 숨김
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

                    // 광고 및 하단 고정 바 제거
                    var badKeywords = ['배너문의', '대피소', '스포츠분석', '사업자등록번호', '통신판매신고번호'];
                    var nodes = document.querySelectorAll('div, section, nav, ul, p, a, span');
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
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
                        if (st && st.position === 'fixed' && parseInt(st.bottom, 10) <= 20 && el.getAttribute('data-gtv-cinema-fs') !== '1') {
                            hideElement(el);
                        }
                    }

                    var links = document.querySelectorAll('a[href^="http"]');
                    for (var j = 0; j < links.length; j++) {
                        var href = links[j].href || '';
                        if (href.indexOf('goldtv20.com') === -1) {
                            hideElement(links[j]);
                        }
                    }
                }

                function triggerVideoPlay() {
                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        if (videos[v].paused) {
                            videos[v].play().catch(function(){});
                        }
                    }
                    var playBtns = document.querySelectorAll('.vjs-big-play-button, .plyr__control--overlaid, [aria-label*="Play"], [aria-label*="재생"]');
                    for (var p = 0; p < playBtns.length; p++) {
                        if (playBtns[p].offsetParent !== null) {
                            playBtns[p].click();
                        }
                    }
                }

                // [수정 4] 상세 페이지 진입 시 여러 회차 중 최신 회차 자동 선택 및 자동 재생
                function autoSelectLatestAndPlay() {
                    var currentRoute = location.href;
                    if (window._gtvAutoDoneRoute === currentRoute) return;

                    var candidates = document.querySelectorAll('button, a, li, span, div');
                    var bestEpEl = null;
                    var bestEpNum = -1;
                    var epCount = 0;

                    for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (el.children.length > 2) continue;
                        if (el.closest('[data-gtv-hidden="1"]')) continue;
                        // 메인 목록 카드 내부의 회차 배지('제 5 화')는 제외하고 상세 페이지 회차 버튼만 탐색
                        if (el.closest('[class*="card"], [class*="poster"], [class*="item"]')) continue;

                        var txt = (el.innerText || '').trim();
                        if (txt.length === 0 || txt.length > 24) continue;

                        var m = txt.match(/^제?\s*(\d{1,6})\s*(화|회|부|편)/);
                        if (m) {
                            var num = parseInt(m[1], 10);
                            epCount++;
                            if (num > bestEpNum) {
                                bestEpNum = num;
                                bestEpEl = el;
                            }
                        }
                    }

                    // '화/회' 글자 없이 숫자 버튼(1, 2, 3...)만 나열된 경우 보조 탐색
                    if (!bestEpEl && (document.querySelector('video') || document.querySelector('iframe'))) {
                        for (var j = 0; j < candidates.length; j++) {
                            var el2 = candidates[j];
                            if (el2.children.length > 1) continue;
                            if (el2.closest('[data-gtv-hidden="1"]')) continue;
                            var txt2 = (el2.innerText || '').trim();
                            if (/^\d{1,6}$/.test(txt2)) {
                                var n2 = parseInt(txt2, 10);
                                if (n2 >= 1990 && n2 <= 2035) continue; // 연도 제외
                                epCount++;
                                if (n2 > bestEpNum) {
                                    bestEpNum = n2;
                                    bestEpEl = el2;
                                }
                            }
                        }
                    }

                    if (bestEpEl && epCount >= 1) {
                        window._gtvAutoDoneRoute = currentRoute;
                        if (!isPillActive(bestEpEl)) {
                            bestEpEl.click();
                        }
                        setTimeout(triggerVideoPlay, 350);
                        setTimeout(triggerVideoPlay, 900);
                        setTimeout(triggerVideoPlay, 1800);
                    }
                }

                cleanDom();
                autoSelectLatestAndPlay();

                // 초기 렌더링 직후 수십 초 지연 없이 즉시 숨기기 위한 50ms 고속 감시 루프 (6초간)
                if (!window._gtvFastTimer) {
                    var ticks = 0;
                    window._gtvFastTimer = setInterval(function() {
                        cleanDom();
                        autoSelectLatestAndPlay();
                        ticks++;
                        if (ticks > 120) {
                            clearInterval(window._gtvFastTimer);
                            window._gtvFastTimer = null;
                        }
                    }, 50);
                }

                if (!window._goldtvObserver) {
                    window._goldtvObserver = new MutationObserver(function() {
                        cleanDom();
                        autoSelectLatestAndPlay();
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
