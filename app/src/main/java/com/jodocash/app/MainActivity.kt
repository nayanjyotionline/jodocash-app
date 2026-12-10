package com.jodocash.app

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.progressindicator.LinearProgressIndicator

/**
 * JodoCash 2.0: native bottom tabs around https://jodocash.com.
 *
 * - Five tabs (Deals, Stores, Post, Coupons, Account). Each tab is its own page with its
 *   own history and scroll position, like a native app.
 * - Links to another tab's section (e.g. Coupons from the Deals tab) switch to that tab.
 * - Store and affiliate links ("Get deal") open in the store's app or the browser.
 * - Inside the app the website's own bottom bar and footer are hidden, and so are the
 *   Google/Facebook sign-in buttons (Google blocks its sign-in inside apps).
 * - Pull to refresh, loading bar, offline screen, photo upload, native share sheet,
 *   jodocash.com links on the phone open in the app.
 */
class MainActivity : AppCompatActivity() {

    private data class TabDef(val id: Int, val root: String, val prefixes: List<String>)

    private class Page(val def: TabDef, val swipe: SwipeRefreshLayout, val web: WebView) {
        var failed = false
    }

    private val tabDefs = listOf(
        TabDef(R.id.tab_home, "/", emptyList()),
        TabDef(R.id.tab_stores, "/stores/", listOf("/stores/")),
        TabDef(R.id.tab_post, "/post-deal/", listOf("/post-deal/")),
        TabDef(R.id.tab_coupons, "/coupons/", listOf("/coupons/")),
        TabDef(R.id.tab_account, "/account/", listOf("/account/", "/profile/", "/settings/", "/wallet/")),
    )

    private val pages = HashMap<Int, Page>()
    private var currentTab = R.id.tab_home

    private lateinit var pagesFrame: FrameLayout
    private lateinit var tabs: BottomNavigationView
    private lateinit var progress: LinearProgressIndicator
    private lateinit var offline: View

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var keepSplash = true
    private var lastBackPress = 0L

    private val baseUri: Uri = Uri.parse(BuildConfig.BASE_URL)

    private val fileChooser =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            fileCallback?.onReceiveValue(uris)
            fileCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),           // light icons on the dark teal bar
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE) // dark icons under the white tab bar
        )
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { keepSplash }
        setContentView(R.layout.activity_main)

        pagesFrame = findViewById(R.id.pages)
        tabs = findViewById(R.id.tabs)
        progress = findViewById(R.id.progress)
        offline = findViewById(R.id.offline)

        applyInsets()

        findViewById<View>(R.id.retry).setOnClickListener {
            offline.visibility = View.GONE
            val page = page(currentTab)
            page.failed = false
            if (page.web.url.isNullOrEmpty()) page.web.loadUrl(rootUrl(page.def)) else page.web.reload()
        }

        tabs.setOnItemSelectedListener { item ->
            showTab(item.itemId)
            true
        }
        tabs.setOnItemReselectedListener { item -> onTabReselected(item.itemId) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })

        val startTab = savedInstanceState?.getInt(KEY_TAB, R.id.tab_home) ?: R.id.tab_home
        val link = intent?.data?.takeIf { isOwnHost(it) }
        if (link != null) {
            openInRightTab(link)
        } else {
            tabs.selectedItemId = startTab
            showTab(startTab)
        }

        // Never keep the splash screen longer than 4 seconds.
        pagesFrame.postDelayed({ keepSplash = false }, 4000)
    }

    /** Status bar area stays brand-coloured; the tab bar sits above the gesture bar; keyboard pushes content up. */
    private fun applyInsets() {
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val keyboardOpen = ime.bottom > bars.bottom
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = if (keyboardOpen) ime.bottom else 0)
            tabs.visibility = if (keyboardOpen) View.GONE else View.VISIBLE
            tabs.updatePadding(bottom = if (keyboardOpen) 0 else bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    // ---------------------------------------------------------------- tabs

    private fun def(id: Int): TabDef = tabDefs.firstOrNull { it.id == id } ?: tabDefs[0]

    private fun rootUrl(def: TabDef): String = baseUri.buildUpon().encodedPath(def.root).build().toString()

    /** Returns the page for a tab, creating it (and loading its first page) the first time. */
    private fun page(id: Int, firstUrl: String? = null): Page {
        pages[id]?.let { return it }
        val web = WebView(this)
        val swipe = SwipeRefreshLayout(this)
        swipe.addView(web, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        swipe.visibility = View.GONE
        pagesFrame.addView(swipe, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val page = Page(def(id), swipe, web)
        pages[id] = page
        setupWebView(page)
        swipe.setColorSchemeColors(ContextCompat.getColor(this, R.color.brand))
        swipe.setOnRefreshListener { web.reload() }
        // Only pull-to-refresh when the page itself is scrolled to the top.
        swipe.setOnChildScrollUpCallback { _, _ -> web.scrollY > 0 }
        web.loadUrl(firstUrl ?: rootUrl(page.def))
        return page
    }

    private fun showTab(id: Int, url: String? = null) {
        val existed = pages.containsKey(id)
        val target = page(id, url)
        if (existed && url != null) target.web.loadUrl(url)
        currentTab = id
        pages.values.forEach { it.swipe.visibility = if (it === target) View.VISIBLE else View.GONE }
        offline.visibility = if (target.failed) View.VISIBLE else View.GONE
        progress.visibility = View.GONE
    }

    private fun onTabReselected(id: Int) {
        val p = pages[id] ?: return
        val root = rootUrl(p.def)
        if (samePage(p.web.url, root)) {
            if (p.web.scrollY > 0) p.web.evaluateJavascript("window.scrollTo({top:0,behavior:'smooth'})", null)
            else p.web.reload()
        } else {
            p.web.loadUrl(root)
        }
    }

    /** Which tab a JodoCash link belongs to (null = it stays in the current tab). */
    private fun tabFor(uri: Uri): Int? {
        val path = uri.path ?: "/"
        if (path == "/" || path.isEmpty()) return R.id.tab_home
        return tabDefs.firstOrNull { d -> d.prefixes.any { path.startsWith(it) } }?.id
    }

    private fun openInRightTab(uri: Uri) {
        val id = tabFor(uri) ?: R.id.tab_home
        if (tabs.selectedItemId != id) {
            // Selecting the item calls showTab() through the listener; load the link afterwards.
            val existed = pages.containsKey(id)
            if (!existed) page(id, uri.toString())
            tabs.selectedItemId = id
            if (existed) pages[id]?.web?.loadUrl(uri.toString())
        } else {
            showTab(id, uri.toString())
        }
    }

    private fun goBack() {
        val p = pages[currentTab]
        when {
            p != null && p.web.canGoBack() -> {
                offline.visibility = View.GONE
                p.failed = false
                p.web.goBack()
            }
            currentTab != R.id.tab_home -> tabs.selectedItemId = R.id.tab_home
            SystemClock.elapsedRealtime() - lastBackPress < 2000 -> finish()
            else -> {
                lastBackPress = SystemClock.elapsedRealtime()
                Toast.makeText(this, R.string.press_back_again, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---------------------------------------------------------------- web view

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView(page: Page) {
        val web = page.web
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(false)
            builtInZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false) // target="_blank" links go through shouldOverrideUrlLoading
            userAgentString = "$userAgentString JodoCashApp/${BuildConfig.VERSION_NAME}"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.addJavascriptInterface(AppBridge(), "JodoCashApp")
        web.setDownloadListener { url, _, _, _, _ -> openOutside(Uri.parse(url)) }

        // App look: hide the site's own bottom bar, footer and social sign-in before the page paints.
        var earlyCss = false
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, APP_JS, setOf(originOf(baseUri), originOf(baseUri, www = true)))
            earlyCss = true
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return handleUrl(page, request)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                page.failed = false
                if (page.def.id == currentTab) {
                    offline.visibility = View.GONE
                    progress.visibility = View.VISIBLE
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                page.swipe.isRefreshing = false
                if (page.def.id == currentTab) progress.visibility = View.GONE
                keepSplash = false
                if (!earlyCss) view.evaluateJavascript(APP_JS, null)
                view.evaluateJavascript(SHARE_BRIDGE_JS, null)
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    page.failed = true
                    page.swipe.isRefreshing = false
                    keepSplash = false
                    if (page.def.id == currentTab) {
                        offline.visibility = View.VISIBLE
                        progress.visibility = View.GONE
                    }
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (page.def.id != currentTab) return
                progress.setProgressCompat(newProgress, true)
                progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                return try {
                    fileChooser.launch(fileChooserParams.createIntent())
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    Toast.makeText(this@MainActivity, R.string.no_file_app, Toast.LENGTH_SHORT).show()
                    false
                }
            }
        }
    }

    /** true = handled here (other tab or outside the app); false = load in this tab. */
    private fun handleUrl(page: Page, request: WebResourceRequest): Boolean {
        val uri = request.url
        return when (uri.scheme?.lowercase()) {
            "http", "https" -> {
                if (isOwnHost(uri)) {
                    // A tap on a link to another tab's section switches tab (redirects stay put).
                    val target = tabFor(uri)
                    if (request.hasGesture() && !request.isRedirect && target != null && target != page.def.id) {
                        page.web.post { openInRightTab(uri) }
                        true
                    } else {
                        false // JodoCash pages (including /go/ redirects) stay in the app…
                    }
                } else {
                    openOutside(uri) // …and the store / affiliate destination opens outside.
                    page.swipe.isRefreshing = false
                    progress.visibility = View.GONE
                    true
                }
            }
            "intent" -> {
                try {
                    val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    intent.addCategory(Intent.CATEGORY_BROWSABLE)
                    intent.component = null
                    intent.selector = null
                    startActivity(intent)
                } catch (e: Exception) {
                    val fallback = try {
                        Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url")
                    } catch (e2: Exception) {
                        null
                    }
                    if (!fallback.isNullOrEmpty()) openOutside(Uri.parse(fallback))
                }
                true
            }
            else -> { // mailto:, tel:, whatsapp:, upi:, market: …
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
                }
                true
            }
        }
    }

    /** Opens a link in the app that owns it (e.g. Amazon, Flipkart) or the browser. */
    private fun openOutside(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun isOwnHost(uri: Uri): Boolean {
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return false
        val base = baseUri.host?.lowercase()?.removePrefix("www.") ?: return false
        return host == base
    }

    private fun originOf(uri: Uri, www: Boolean = false): String {
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: ""
        return "https://" + (if (www) "www." else "") + host
    }

    private fun samePage(a: String?, b: String): Boolean {
        if (a == null) return false
        val ua = Uri.parse(a)
        val ub = Uri.parse(b)
        return isOwnHost(ua) && (ua.path ?: "/").trimEnd('/') == (ub.path ?: "/").trimEnd('/') && ua.query.isNullOrEmpty()
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val data = intent.data
        if (data != null && isOwnHost(data)) {
            offline.visibility = View.GONE
            openInRightTab(data)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, currentTab)
    }

    override fun onResume() {
        super.onResume()
        pages.values.forEach { it.web.onResume() }
    }

    override fun onPause() {
        pages.values.forEach { it.web.onPause() }
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        pages.values.forEach { it.web.destroy() }
        pages.clear()
        super.onDestroy()
    }

    /** Called from the page: navigator.share() → Android share sheet. */
    inner class AppBridge {
        @JavascriptInterface
        fun share(title: String?, text: String?, url: String?) {
            runOnUiThread {
                val body = listOfNotNull(text?.takeIf { it.isNotBlank() }, url?.takeIf { it.isNotBlank() })
                    .joinToString("\n")
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title ?: "")
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                startActivity(Intent.createChooser(send, getString(R.string.share_via)))
            }
        }

        @JavascriptInterface
        fun version(): String = BuildConfig.VERSION_NAME
    }

    companion object {
        private const val KEY_TAB = "tab"

        /** App look, applied as early as possible on every JodoCash page. */
        private const val APP_JS = """
            (function(){
              var d = document.documentElement;
              if (!d || d.getAttribute('data-jc-app')) return;
              d.setAttribute('data-jc-app', '1');
              d.classList.add('in-app');
              var s = document.createElement('style');
              s.id = 'jc-app-css';
              s.textContent =
                '.bottom-bar,.social-auth,.social-auth+.divider{display:none!important}' +
                'body{padding-bottom:0!important}' +
                'html{-webkit-tap-highlight-color:transparent}' +
                '*{-webkit-touch-callout:none}input,textarea,[contenteditable]{-webkit-touch-callout:default}';
              (document.head || d).appendChild(s);
            })();
        """

        /** Gives the website a working navigator.share() inside the app. */
        private const val SHARE_BRIDGE_JS = """
            (function(){
              if (window.__jcShareBridge || !window.JodoCashApp) return;
              window.__jcShareBridge = true;
              navigator.share = function(d){
                d = d || {};
                window.JodoCashApp.share(d.title || document.title, d.text || '', d.url || location.href);
                return Promise.resolve();
              };
              navigator.canShare = function(){ return true; };
            })();
        """
    }
}
