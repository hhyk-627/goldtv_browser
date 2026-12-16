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
import android.webkit.JavascriptInterface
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
        fun onPlaybackStateChanged(isPlayingView: Boolean) {
            runOnUiThread {
                btnFullscreen.visibility = if (isPlayingView) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        mainLayout = findViewById(R.id.mainLayout)
        topBar = findViewById(R.id.topBar)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        webView = findViewById(R.id.webView)
        btnFullscreen = findViewById(R.id.btnFullscreen)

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
        (menuButtons + btnSearch + btnFullscreen).forEach { it.onFocusChangeListener = focusListener }

        btnHome.setOnClickListener {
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
                highlightTab(button)
                btnFullscreen.visibility = View.GONE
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
                                (el.closest('button, a') || el).click();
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
                }, 180);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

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

                var fsBtns = document.querySelectorAll('[class*="fullscreen"], [aria-label*="전체"], [aria-label*="Fullscreen"], [title*="전체"], [title*="Fullscreen"]');
                for (var i = 0; i < fsBtns.length; i++) {
                    if (fsBtns[i].offsetParent !== null) {
                        fsBtns[i].click();
                        return "BTN_FS";
                    }
                }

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
                            header,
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

                // Vue 루트 래퍼 및 본문 영역 절대 보호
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

                    // 1. 상단 햄버거 + Gold TV 로고 + 검색 아이콘 바 숨김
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

                    // 2. 3번째 줄 사이트 자체 카테고리 바 (영화, 드라마, 예능, 시사...) 숨김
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
                    for (var v = 0; v < videos.length; v++) {
                        var vid = videos[v];
                        if (vid.paused) {
                            vid.play().catch(function() {
                                vid.muted = true;
                                vid.play().catch(function(){});
                            });
                        }
                    }
                    var playBtns = document.querySelectorAll(
                        '.vjs-big-play-button, .plyr__control--overlaid, [aria-label*="Play"], [aria-label*="재생"], [class*="play-btn"], [class*="playBtn"]'
                    );
                    for (var p = 0; p < playBtns.length; p++) {
                        if (playBtns[p].offsetParent !== null) {
                            playBtns[p].click();
                        }
                    }
                }

                // 5. 상세/재생 화면 감지 -> 상단 '전체화면' 버튼 표시 및 최신 회차 자동 재생
                function syncPlayerAndAutoPlay() {
                    var hasVideoOrIframe = false;
                    var videos = document.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        if (videos[v].offsetWidth > 100 || videos[v].src || videos[v].currentSrc) {
                            hasVideoOrIframe = true;
                            break;
                        }
                    }
                    if (!hasVideoOrIframe) {
                        var iframes = document.querySelectorAll('iframe');
                        for (var f = 0; f < iframes.length; f++) {
                            if (iframes[f].offsetWidth > 150 && iframes[f].offsetHeight > 100) {
                                hasVideoOrIframe = true;
                                break;
                            }
                        }
                    }

                    var epCandidates = [];
                    var allBtns = document.querySelectorAll('button, a, li, div, span');
                    for (var i = 0; i < allBtns.length; i++) {
                        var el = allBtns[i];
                        if (el.children.length > 2) continue;
                        if (el.getAttribute('data-gtv-hidden') === '1' || el.closest('[data-gtv-hidden="1"]')) continue;
                        if (el.querySelector('img')) continue;

                        var txt = (el.innerText || '').trim();
                        if (txt.length === 0 || txt.length > 28) continue;

                        var m = txt.match(/^(?:제\s*)?(\d{1,6})\s*(?:화|회|부|편)|^EP\.?\s*(\d{1,6})$/i);
                        if (m) {
                            var num = parseInt(m[1] || m[2], 10);
                            if (!isNaN(num)) {
                                epCandidates.push({ el: getClickableTarget(el), num: num });
                            }
                        }
                    }

                    var bestEp = null;
                    if (epCandidates.length >= 2) {
                        for (var c = 0; c < epCandidates.length; c++) {
                            if (!bestEp || epCandidates[c].num > bestEp.num) {
                                bestEp = epCandidates[c];
                            }
                        }
                    } else if (epCandidates.length === 1 && hasVideoOrIframe) {
                        bestEp = epCandidates[0];
                    }

                    var isDetailOrPlay = hasVideoOrIframe || (bestEp !== null);
                    if (window._gtvLastPlayState !== isDetailOrPlay) {
                        window._gtvLastPlayState = isDetailOrPlay;
                        if (window.GoldTvBridge && window.GoldTvBridge.onPlaybackStateChanged) {
                            window.GoldTvBridge.onPlaybackStateChanged(isDetailOrPlay);
                        }
                    }

                    var heading = document.querySelector('h1, h2, h3');
                    var titleKey = heading ? (heading.innerText || '').trim() : '';
                    var showKey = location.href + '|' + titleKey + '|' + (bestEp ? bestEp.num : '0');

                    if (bestEp && window._gtvAutoShowKey !== showKey) {
                        window._gtvAutoShowKey = showKey;
                        if (!isPillActive(bestEp.el)) {
                            bestEp.el.click();
                        }
                        setTimeout(triggerVideoPlay, 350);
                        setTimeout(triggerVideoPlay, 900);
                        setTimeout(triggerVideoPlay, 1600);
                        setTimeout(triggerVideoPlay, 2500);
                    } else if (hasVideoOrIframe && window._gtvAutoPlayUrl !== location.href) {
                        window._gtvAutoPlayUrl = location.href;
                        setTimeout(triggerVideoPlay, 400);
                        setTimeout(triggerVideoPlay, 1100);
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
