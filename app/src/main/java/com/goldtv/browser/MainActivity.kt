package com.goldtv.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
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
                var candidates = document.querySelectorAll('a, button, li, span, div');
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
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
                var btns = document.querySelectorAll('button, a, i, span, svg');
                for (var j = 0; j < btns.length; j++) {
                    var cls = (btns[j].className || '').toString().toLowerCase();
                    var aria = (btns[j].getAttribute('aria-label') || '').toLowerCase();
                    if (cls.indexOf('search') !== -1 || aria.indexOf('search') !== -1) {
                        btns[j].click();
                        break;
                    }
                }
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
                injectAdCleaner()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectAdCleaner()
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

                // 외부 광고/스포츠분석 도메인 이탈 방지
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

    private fun injectAdCleaner() {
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
                        footer, [class*="footer"] {
                            display: none !important;
                            visibility: hidden !important;
                            height: 0 !important;
                            overflow: hidden !important;
                        }
                        body {
                            background-color: #121212 !important;
                            padding-bottom: 12px !important;
                        }
                    `;
                    (document.head || document.documentElement).appendChild(style);
                }

                window.open = function() { return null; };

                function cleanDom() {
                    // 배너문의, 대피소, 스포츠분석 등 광고성 텍스트 블록 제거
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
                                    if (target && target !== document.body && target.id !== 'app') {
                                        target.style.setProperty('display', 'none', 'important');
                                    }
                                    break;
                                }
                            }
                        }
                        // 하단 고정(fixed) 플로팅 바 제거
                        var st = window.getComputedStyle(el);
                        if (st && st.position === 'fixed' && parseInt(st.bottom, 10) <= 20) {
                            el.style.setProperty('display', 'none', 'important');
                        }
                        el.dataset.gtvChecked = '1';
                    }

                    // 외부 사이트 링크 숨김
                    var links = document.querySelectorAll('a[href^="http"]');
                    for (var j = 0; j < links.length; j++) {
                        var href = links[j].href || '';
                        if (href.indexOf('goldtv20.com') === -1) {
                            links[j].style.setProperty('display', 'none', 'important');
                        }
                    }
                }

                cleanDom();

                if (!window._goldtvObserver) {
                    window._goldtvObserver = new MutationObserver(function() {
                        cleanDom();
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
        // TVOS 리모컨 재생/일시정지 및 탐색 키 지원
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
