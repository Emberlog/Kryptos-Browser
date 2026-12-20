package com.kryptos.browser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.Dialog
import android.app.DownloadManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.TextWatcher
import android.view.Display
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.kryptos.browser.data.prefs.AppPreferences
import com.kryptos.browser.tor.TorManager
import java.io.ByteArrayInputStream
import java.io.File
import java.lang.ref.WeakReference
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var addressBar: EditText? = null
    private var progressBar: ProgressBar? = null
    private var homepageContainer: FrameLayout? = null
    private var errorContainer: FrameLayout? = null
    private var bottomDock: LinearLayout? = null
    private var txtTrackerCount: TextView? = null
    private var txtTabCount: TextView? = null
    private var btnEngineSwitch: ImageView? = null
    private var speedDialGrid: GridLayout? = null
    private var btnBookmark: ImageView? = null
    private lateinit var drawerLayout: DrawerLayout

    private var suggestionsList: ListView? = null
    private var suggestionsAdapter: ArrayAdapter<String>? = null
    private val suggestionHandler = Handler(Looper.getMainLooper())
    private var suggestionRunnable: Runnable? = null
    private var isKeyboardVisible = false
    private val currentSuggestions = mutableListOf<String>()
    private var isUpdatingUrl = false
    private var isReaderMode = false
    private var lastActiveTabId: String? = null

    private var lastFailedUrl: String? = null
    private var pendingHttpCheck = false
    private lateinit var prefs: android.content.SharedPreferences
    private var trackerCount = 0

    private lateinit var dbHelper: HistoryDatabaseHelper
    private lateinit var bookmarkDb: BookmarkDatabaseHelper
    private lateinit var downloadDb: DownloadDatabaseHelper
    private lateinit var smartDbHelper: SmartSpeedDialDatabaseHelper
    private lateinit var passwordDb: PasswordDatabaseHelper
    private lateinit var dockController: DockController

    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceSearchDialog: Dialog? = null
    private val normalCookiesBackup = mutableMapOf<String, String>()

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isImmersiveMode = false

    private val isWipingAndKilling = AtomicBoolean(false)
    private var userLeftViaHomeOrRecents = false
    private val screenOffCheckHandler = Handler(Looper.getMainLooper())
    private val pollDelays = longArrayOf(100L, 250L, 500L, 850L, 1300L)

    private var currentSessionDomain: String? = null
    private var sessionStartTime: Long = 0L
    private var isBrowserPaused = false

    // Tor status listener — onCreate pe register, onDestroy pe unregister
    private val torStatusListener = object : TorManager.TorStatusListener {
        override fun onStarting() { }

        override fun onConnected(socksPort: Int) {
            if (isFinishing || isDestroyed) return
            TorManager.applyProxy(this@MainActivity, socksPort)
            // Agar koi real page loaded hai (homepage/blank nahi), toh Tor ke through reload
            if (this@MainActivity::webView.isInitialized) {
                val url = webView.url
                if (url != null && url != "about:blank" && !url.startsWith("kryptos://")) {
                    webView.reload()
                }
            }
        }

        override fun onStopped() {
            if (isFinishing || isDestroyed) return
            TorManager.clearProxy(this@MainActivity)
        }

        override fun onFailed(reason: String) {
            if (isFinishing || isDestroyed) return
            Toast.makeText(this@MainActivity, "Tor: $reason", Toast.LENGTH_LONG).show()
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                if (!isDisplayOn() && shouldKillIncognito()) {
                    executeIncognitoKillNow()
                }
            }
        }
    }

    companion object {
        private val trackedActivities = mutableListOf<WeakReference<Activity>>()
        private var currentMainRef: WeakReference<MainActivity>? = null
        private var lifecycleCallbacksRegistered = false
        private var startedActivityCount = 0

        private fun registerActivityTracker(app: Application, mainActivity: MainActivity) {
            currentMainRef = WeakReference(mainActivity)
            trackedActivities.removeAll { it.get() == null || it.get() == mainActivity }
            trackedActivities.add(WeakReference(mainActivity))

            if (lifecycleCallbacksRegistered) return
            lifecycleCallbacksRegistered = true

            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    trackedActivities.removeAll { it.get() == null || it.get() == activity }
                    trackedActivities.add(WeakReference(activity))
                    applySecureStateToActivity(activity)
                }

                override fun onActivityStarted(activity: Activity) {
                    if (activity !is SplashActivity) startedActivityCount++
                    applySecureStateToActivity(activity)
                }

                override fun onActivityResumed(activity: Activity) {
                    applySecureStateToActivity(activity)
                    currentMainRef?.get()?.userLeftViaHomeOrRecents = false
                }

                override fun onActivityPaused(activity: Activity) {
                    val main = currentMainRef?.get()
                    if (main != null && main.isScreenOffOrLocked() && main.shouldKillIncognito()) {
                        main.executeIncognitoKillNow()
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    if (activity !is SplashActivity) startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                    val main = currentMainRef?.get() ?: return
                    if (startedActivityCount == 0 && !activity.isChangingConfigurations && main.shouldKillIncognito()) {
                        if (!main.userLeftViaHomeOrRecents || main.isScreenOffOrLocked()) {
                            main.executeIncognitoKillNow()
                        } else {
                            main.scheduleScreenOffPolls()
                        }
                    }
                }

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
                    if (TabManager.hasIncognitoTabs()) outState.clear()
                }

                override fun onActivityDestroyed(activity: Activity) {
                    trackedActivities.removeAll { it.get() == null || it.get() == activity }
                }
            })
        }

        private fun applySecureStateToActivity(activity: Activity) {
            if (activity is SplashActivity) return
            if (TabManager.hasIncognitoTabs()) {
                activity.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(false)
            } else {
                activity.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(true)
            }
        }
    }

    private val searchEngines = listOf(
        Pair("Kryptos Search", "https://search.brave.com/search?q="),
        Pair("Google", "https://www.google.com/search?q="),
        Pair("Bing", "https://www.bing.com/search?q="),
        Pair("DuckDuckGo", "https://duckduckgo.com/?q="),
        Pair("Brave Search", "https://search.brave.com/search?q="),
        Pair("Yahoo", "https://search.yahoo.com/search?p="),
        Pair("Ecosia", "https://www.ecosia.org/search?q=")
    )
    private var selectedEngineIndex = 0

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                if (shouldKillIncognito()) executeIncognitoKillNow()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences("kryptos_prefs", Context.MODE_PRIVATE)

        if (!prefs.getBoolean("incognito_kill_v2_fixed", false)) {
            prefs.edit().putBoolean("incognito_kill", true).putBoolean("incognito_kill_v2_fixed", true).commit()
        }

        if (intent?.getBooleanExtra("from_splash", false) == true) {
            isWipingAndKilling.set(false)
            prefs.edit().putBoolean("pending_incognito_exit", false).commit()
            intent?.removeExtra("from_splash")
        } else if (prefs.getBoolean("pending_incognito_exit", false)) {
            super.onCreate(null)
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            abortAndRemoveTaskSilently()
            return
        }

        super.onCreate(if (TabManager.hasIncognitoTabs()) null else savedInstanceState)

        // Saved theme preference apply karo (warna system dark/light follow ho jaata hai)
        val darkModePref = prefs.getBoolean("dark_mode", false)
        AppCompatDelegate.setDefaultNightMode(
            if (darkModePref) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )

        registerActivityTracker(application, this)
        setContentView(R.layout.activity_main)
        dbHelper = HistoryDatabaseHelper(this)
        bookmarkDb = BookmarkDatabaseHelper(this)
        downloadDb = DownloadDatabaseHelper(this)
        smartDbHelper = SmartSpeedDialDatabaseHelper(this)
        passwordDb = PasswordDatabaseHelper(this)

        // One-time migration — Kryptos Search as new default
        if (!prefs.getBoolean("engine_v6_kryptos_default", false)) {
            prefs.edit()
                .putInt("default_search_engine", 0)
                .putBoolean("engine_v6_kryptos_default", true)
                .apply()
        }
        selectedEngineIndex = prefs.getInt("default_search_engine", 0).coerceIn(0, searchEngines.lastIndex)
        trackerCount = prefs.getInt("tracker_count", 0)

        drawerLayout = findViewById(R.id.drawer_layout)
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        webView = findViewById(R.id.webview)
        addressBar = findViewById(R.id.address_bar)
        progressBar = findViewById(R.id.progress_bar)
        homepageContainer = findViewById(R.id.homepage_container)
        errorContainer = findViewById(R.id.error_container)
        bottomDock = findViewById(R.id.bottom_dock)
        txtTrackerCount = findViewById(R.id.txt_tracker_count)
        txtTabCount = findViewById(R.id.txt_tab_count)
        btnEngineSwitch = findViewById(R.id.btn_engine_switch)
        speedDialGrid = findViewById(R.id.speed_dial_grid)
        btnBookmark = findViewById(R.id.btn_bookmark)
        suggestionsList = findViewById(R.id.suggestions_list)

        dockController = DockController(this, bottomDock!!, findViewById(R.id.pill_container), findViewById(R.id.pill_view), webView)

        setupSuggestions()
        updateTrackerUI()
        updateTabCountUI()
        setupWebView()
        setupToolbar()
        setupEdgePanel()
        setupErrorPage()
        setupBackPressHandler()

        if (TabManager.tabsList.size <= 1) {
            TabManager.loadTabsFromPrefs(this)
        }
        lastActiveTabId = TabManager.getActiveTab()?.id

        // Fresh launch (app was closed/killed): homepage force karo
        val isFreshLaunch = savedInstanceState == null && intent?.action != Intent.ACTION_VIEW
        if (isFreshLaunch) {
            ensureHomepageTabActive()
        }

        renderSpeedDials()
        checkAndClearCache()

        handleIncomingIntent(intent)

        // Tor setup — listener register karo, phir agar enabled hai toh start karo
        TorManager.addListener(torStatusListener)
        if (AppPreferences.isTorEnabled(this) && !TorManager.isTorRunning()) {
            TorManager.startTor(this)
        }

        try {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.registerDisplayListener(displayListener, screenOffCheckHandler)
        } catch (e: Exception) { e.printStackTrace() }

        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(screenOffReceiver, filter)
        }
    }

    
    private fun ensureHomepageTabActive() {
        val homepageTab = TabManager.tabsList.find {
            it.url == "kryptos://home" || it.url == "about:blank"
        }
        if (homepageTab != null) {
            TabManager.setActiveTab(homepageTab.id)
        } else {
            val newTab = TabManager.addNewTab("kryptos://home", "Home", false)
            TabManager.setActiveTab(newTab.id)
        }
        lastActiveTabId = TabManager.getActiveTab()?.id
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("from_splash", false)) {
            isWipingAndKilling.set(false)
            prefs.edit().putBoolean("pending_incognito_exit", false).commit()
            intent.removeExtra("from_splash")
        }
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_VIEW) {
            val url = intent.data?.toString() ?: return
            if (url.startsWith("http://") || url.startsWith("https://")) {
                homepageContainer?.visibility = View.GONE
                errorContainer?.visibility = View.GONE
                if (this::webView.isInitialized) {
                    webView.visibility = View.VISIBLE
                    TabManager.updateActiveTabTitle(url, url)
                    webView.loadUrl(url)
                }
                isUpdatingUrl = true
                addressBar?.setText(url)
                isUpdatingUrl = false
            }
        } else if (intent.action == "ACTION_OPEN_SEARCH") {
            addressBar?.requestFocus()
            addressBar?.setText("")
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(addressBar, InputMethodManager.SHOW_IMPLICIT)
        } else if (intent.action == "ACTION_VOICE_SEARCH") {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startCustomVoiceSearch()
            }
        } else if (intent.action == "ACTION_OPEN_INCOGNITO") {
            // ... (Incognito logic)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        userLeftViaHomeOrRecents = true
    }

    private fun shouldKillIncognito(): Boolean {
        return prefs.getBoolean("incognito_kill", true) && TabManager.hasIncognitoTabs()
    }

    private fun isDisplayOn(): Boolean {
        return try {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
            display == null || display.state == Display.STATE_ON
        } catch (e: Exception) { true }
    }

    private fun isScreenOffOrLocked(): Boolean {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return !powerManager.isInteractive || keyguardManager.isKeyguardLocked || !isDisplayOn()
    }

    private fun scheduleScreenOffPolls() {
        screenOffCheckHandler.removeCallbacksAndMessages(null)
        for (delayMs in pollDelays) {
            screenOffCheckHandler.postDelayed({
                if (isScreenOffOrLocked() && shouldKillIncognito()) {
                    executeIncognitoKillNow()
                }
            }, delayMs)
        }
    }

    private fun startTrackingTime() {
        if (sessionStartTime == 0L && currentSessionDomain != null && !isBrowserPaused) {
            sessionStartTime = System.currentTimeMillis()
        }
    }

    private fun stopTrackingTime() {
        if (sessionStartTime > 0 && currentSessionDomain != null) {
            val durationSec = (System.currentTimeMillis() - sessionStartTime) / 1000
            if (durationSec >= 5 && TabManager.getActiveTab()?.isIncognito != true) {
                val title = webView.title ?: currentSessionDomain!!
                val url = webView.url ?: "https://$currentSessionDomain"
                smartDbHelper.recordVisit(currentSessionDomain!!, title, url, durationSec)
            }
            sessionStartTime = 0L
        }
    }

    fun updateSecureFlag() {
        if (TabManager.hasIncognitoTabs()) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
            setTaskExcludedFromRecents(true)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(true)
            setTaskExcludedFromRecents(false)
        }
    }

    private fun setTaskExcludedFromRecents(exclude: Boolean) {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.appTasks.forEach { it.setExcludeFromRecents(exclude) }
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun abortAndRemoveTaskSilently() {
        trackedActivities.mapNotNull { it.get() }.forEach { act ->
            if (act !== this && !act.isFinishing) {
                try {
                    act.finish()
                    act.overridePendingTransition(0, 0)
                } catch (e: Exception) { }
            }
        }

        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.appTasks.forEach { task ->
                task.setExcludeFromRecents(true)
                task.finishAndRemoveTask()
            }
        } catch (e: Exception) { e.printStackTrace() }

        finishAndRemoveTask()
        overridePendingTransition(0, 0)
    }

    private fun updateTrackerUI() {
        txtTrackerCount?.text = String.format("%,d", trackerCount)
    }

    private fun updateTabCountUI() {
        val countTxt = findViewById<TextView>(R.id.txt_tab_count)
        val incognitoIcon = findViewById<ImageView>(R.id.img_incognito_icon)
        val activeTab = TabManager.getActiveTab()

        if (activeTab?.isIncognito == true) {
            countTxt?.visibility = View.GONE
            incognitoIcon?.visibility = View.VISIBLE
        } else {
            countTxt?.visibility = View.VISIBLE
            incognitoIcon?.visibility = View.GONE
            countTxt?.text = TabManager.tabsList.size.toString()
        }
        updateSecureFlag()
    }

    private fun setupSuggestions() {
        suggestionsAdapter = object : ArrayAdapter<String>(this, R.layout.item_suggestion, R.id.txt_suggestion, mutableListOf()) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val txtSuggestion = view.findViewById<TextView>(R.id.txt_suggestion)
                val btnArrow = view.findViewById<ImageView>(R.id.btn_arrow_paste)
                val item = getItem(position) ?: ""
                txtSuggestion.text = item

                view.setOnClickListener {
                    if (item.isNotEmpty()) {
                        isUpdatingUrl = true
                        addressBar?.setText(item)
                        isUpdatingUrl = false
                        hideSuggestions()
                        loadUrlOrSearch(item)
                    }
                }

                btnArrow.setOnClickListener {
                    isUpdatingUrl = true
                    addressBar?.setText(item)
                    isUpdatingUrl = false
                    addressBar?.setSelection(addressBar?.text?.length ?: 0)
                }
                return view
            }
        }
        suggestionsList?.adapter = suggestionsAdapter

        val rootView = findViewById<View>(android.R.id.content)
        rootView.viewTreeObserver.addOnGlobalLayoutListener {
            val r = android.graphics.Rect()
            rootView.getWindowVisibleDisplayFrame(r)
            val screenHeight = rootView.height
            val keypadHeight = screenHeight - r.bottom
            val newKeyboardState = keypadHeight > screenHeight * 0.15

            if (isKeyboardVisible != newKeyboardState) {
                isKeyboardVisible = newKeyboardState
                if (addressBar?.hasFocus() == true && suggestionsList?.visibility == View.VISIBLE) {
                    val limit = if (isKeyboardVisible) 4 else 8
                    updateSuggestionsView(currentSuggestions.toList(), limit)
                }
            }
        }

        addressBar?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isUpdatingUrl) return
                val query = s.toString().trim()
                if (query.isEmpty() || query == "kryptos://home") {
                    hideSuggestions()
                    return
                }
                if (prefs.getBoolean("search_suggestions", true)) {
                    fetchSuggestions(query)
                }
            }
        })
    }

    private fun updateSuggestionsView(suggestions: List<String>, limit: Int) {
        suggestionsAdapter?.clear()
        suggestionsAdapter?.addAll(suggestions.take(limit))
        suggestionsAdapter?.notifyDataSetChanged()
        suggestionsList?.visibility = if (suggestions.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun fetchSuggestions(query: String) {
        if (AppPreferences.isTorEnabled(this) && TorManager.isTorRunning()) return
        suggestionRunnable?.let { suggestionHandler.removeCallbacks(it) }
        suggestionRunnable = Runnable {
            Thread {
                try {
                    val encodedQuery = URLEncoder.encode(query, "UTF-8")
                    val url = java.net.URL("https://suggestqueries.google.com/complete/search?client=firefox&q=$encodedQuery")
                    val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        doInput = true
                    }
                    connection.connect()
                    val response = connection.inputStream.bufferedReader().use { it.readText() }

                    val jsonArray = org.json.JSONArray(response)
                    val suggestionsArray = jsonArray.getJSONArray(1)
                    val parsedList = mutableListOf<String>()
                    for (i in 0 until suggestionsArray.length()) {
                        parsedList.add(suggestionsArray.getString(i))
                    }

                    runOnUiThread {
                        if (addressBar?.hasFocus() == true && !isUpdatingUrl) {
                            currentSuggestions.clear()
                            currentSuggestions.addAll(parsedList)
                            val limit = if (isKeyboardVisible) 4 else 8
                            updateSuggestionsView(currentSuggestions.toList(), limit)
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread { hideSuggestions() }
                }
            }.start()
        }
        suggestionHandler.postDelayed(suggestionRunnable!!, 300)
    }

    private fun hideSuggestions() {
        suggestionRunnable?.let { suggestionHandler.removeCallbacks(it) }
        suggestionsList?.visibility = View.GONE
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val token = addressBar?.windowToken ?: window?.decorView?.windowToken
            if (token != null) imm.hideSoftInputFromWindow(token, 0)
        } catch (e: Exception) { }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
            val results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!results.isNullOrEmpty()) {
                val spokenText = results[0]
                isUpdatingUrl = true
                addressBar?.setText(spokenText)
                isUpdatingUrl = false
                loadUrlOrSearch(spokenText)
            }
        }
    }

    private fun renderSpeedDials() {
        speedDialGrid?.removeAllViews()
        val finalDials = mutableListOf<HistoryItem>()

        finalDials.add(HistoryItem("GitHub", "https://github.com", 0L))
        finalDials.add(HistoryItem("Reddit", "https://reddit.com", 0L))
        finalDials.add(HistoryItem("YouTube", "https://youtube.com", 0L))

        val smartDials = try {
            smartDbHelper.getTop8Sites().filter { smart ->
                val domain = UrlUtils.getBaseDomain(smart.url) ?: ""
                !domain.endsWith("github.com") && !domain.endsWith("reddit.com") && !domain.endsWith("youtube.com")
            }
        } catch (e: Exception) { emptyList() }

        finalDials.addAll(smartDials.take(5))

        for (dial in finalDials) {
            val itemView = LayoutInflater.from(this).inflate(R.layout.item_speed_dial, speedDialGrid, false)
            val iconImg = itemView.findViewById<ImageView>(R.id.sd_icon)
            val letterText = itemView.findViewById<TextView>(R.id.sd_letter)
            val nameText = itemView.findViewById<TextView>(R.id.sd_name)

            nameText.text = dial.title

            if (dial.url.contains("github.com")) {
                iconImg.setImageResource(R.drawable.ic_github)
                iconImg.visibility = View.VISIBLE
                letterText.visibility = View.GONE
            } else if (dial.url.contains("reddit.com")) {
                iconImg.setImageResource(R.drawable.ic_reddit)
                iconImg.visibility = View.VISIBLE
                letterText.visibility = View.GONE
            } else if (dial.url.contains("youtube.com")) {
                iconImg.setImageResource(R.drawable.ic_youtube)
                iconImg.visibility = View.VISIBLE
                letterText.visibility = View.GONE
            } else {
                iconImg.visibility = View.GONE
                letterText.visibility = View.VISIBLE
                letterText.text = if (dial.title.isNotEmpty()) dial.title.substring(0, 1).uppercase() else "W"
                loadGrayscaleFavicon(dial.url, iconImg, letterText)
            }

            itemView.setOnClickListener {
                addressBar?.clearFocus()
                hideSuggestions()
                hideKeyboard()
                loadUrlOrSearch(dial.url)
            }

            itemView.setOnLongClickListener {
                val isHardcoded = dial.url.contains("github.com") || dial.url.contains("reddit.com") || dial.url.contains("youtube.com")
                if (!isHardcoded) {
                    val domain = UrlUtils.getBaseDomain(dial.url)
                    if (domain != null) smartDbHelper.resetSiteStats(domain)
                    renderSpeedDials()
                    Toast.makeText(this, "Removed from Speed Dial", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Cannot remove default sites", Toast.LENGTH_SHORT).show()
                }
                true
            }

            val params = GridLayout.LayoutParams()
            params.width = 0
            params.height = GridLayout.LayoutParams.WRAP_CONTENT
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            params.setMargins(8, 8, 8, 8)
            itemView.layoutParams = params
            speedDialGrid?.addView(itemView)
        }
    }

    private fun loadGrayscaleFavicon(url: String, imageView: ImageView, textView: TextView) {
        if (AppPreferences.isTorEnabled(this) && TorManager.isTorRunning()) return
        Thread {
            try {
                val domain = Uri.parse(url).host ?: return@Thread
                val faviconUrl = "https://www.google.com/s2/favicons?domain=$domain&sz=64"
                val connection = java.net.URL(faviconUrl).openConnection() as java.net.HttpURLConnection
                connection.doInput = true
                connection.connect()
                val input = connection.inputStream
                val bitmap = android.graphics.BitmapFactory.decodeStream(input)
                if (bitmap != null) {
                    runOnUiThread {
                        imageView.setImageBitmap(bitmap)
                        imageView.visibility = View.VISIBLE
                        textView.visibility = View.GONE
                        val colorMatrix = android.graphics.ColorMatrix()
                        colorMatrix.setSaturation(0f)
                        val filter = android.graphics.ColorMatrixColorFilter(colorMatrix)
                        imageView.colorFilter = filter
                    }
                }
            } catch (e: Exception) { }
        }.start()
    }

    private fun defangUrl(url: String): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return url
        try {
            val uri = Uri.parse(url)
            if (uri.isOpaque) return url
            val paramNames = uri.queryParameterNames
            if (paramNames.isEmpty()) return url

            val trackingParams = setOf(
                "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
                "fbclid", "gclid", "mc_eid", "yclid", "igshid", "mkt_tok"
            )

            if (paramNames.none { trackingParams.contains(it.lowercase()) }) return url

            val builder = uri.buildUpon()
            builder.clearQuery()

            for (param in paramNames) {
                if (!trackingParams.contains(param.lowercase())) {
                    val values = uri.getQueryParameters(param)
                    for (value in values) {
                        if (value != null) builder.appendQueryParameter(param, value)
                    }
                }
            }
            return builder.build().toString()
        } catch (e: Exception) { return url }
    }

    private fun confirmAndOpenExternalUrl(url: String) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCancelable(false)

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val message = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "Open External App"
        message.text = "Open this link in another app?\n\n$url"
        btnConfirm.text = "Open"
        btnCancel.text = "Cancel"

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            try {
                val intent = if (url.startsWith("intent:")) {
                    Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                        component = null
                        selector = null
                        flags = flags and Intent.FLAG_GRANT_READ_URI_PERMISSION.inv()
                        flags = flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION.inv()
                    }
                } else {
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "No app found to open this link", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun setupToolbar() {
        val clearAddressBar = View.OnClickListener {
            if (addressBar?.text.toString() == "kryptos://home") {
                isUpdatingUrl = true
                addressBar?.setText("")
                isUpdatingUrl = false
            }
        }

        addressBar?.setOnClickListener(clearAddressBar)
        addressBar?.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && addressBar?.text.toString() == "kryptos://home") {
                isUpdatingUrl = true
                addressBar?.setText("")
                isUpdatingUrl = false
            }
        }

        addressBar?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                addressBar?.clearFocus()
                hideSuggestions()
                hideKeyboard()
                val input = addressBar?.text.toString().trim()
                if (input.isNotEmpty()) loadUrlOrSearch(input)
                true
            } else false
        }

        findViewById<ImageView>(R.id.btn_voice_search)?.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            } else {
                startCustomVoiceSearch()
            }
        }

        btnEngineSwitch?.setOnClickListener { view ->
            val popup = PopupMenu(this, view)
            for (i in searchEngines.indices) {
                val check = if (i == selectedEngineIndex) " ✓" else ""
                popup.menu.add(0, i, i, searchEngines[i].first + check)
            }
            popup.setOnMenuItemClickListener { item ->
                selectedEngineIndex = item.itemId.coerceIn(0, searchEngines.lastIndex)
                prefs.edit().putInt("default_search_engine", selectedEngineIndex).apply()
                Toast.makeText(this, "${searchEngines[selectedEngineIndex].first} selected", Toast.LENGTH_SHORT).show()
                true
            }
            popup.show()
        }

        btnBookmark?.setOnClickListener {
            if (TabManager.getActiveTab()?.isIncognito == true) {
                Toast.makeText(this, "Cannot bookmark in Incognito Mode", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val currentUrl = webView.url
            val currentTitle = webView.title ?: "Untitled"

            if (currentUrl != null && currentUrl != "about:blank" && !currentUrl.startsWith("kryptos://")) {
                try {
                    if (bookmarkDb.isBookmarked(currentUrl)) {
                        bookmarkDb.removeBookmark(currentUrl)
                        btnBookmark?.setImageResource(R.drawable.ic_star_empty)
                        Toast.makeText(this, "Bookmark Removed", Toast.LENGTH_SHORT).show()
                    } else {
                        bookmarkDb.addBookmark(currentTitle, currentUrl)
                        btnBookmark?.setImageResource(R.drawable.ic_star_filled)
                        Toast.makeText(this, "Bookmark Added", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) { e.printStackTrace() }
            } else {
                Toast.makeText(this, "Cannot bookmark this page", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<ImageButton>(R.id.btn_reload)?.setOnClickListener { webView.reload() }
        findViewById<ImageButton>(R.id.btn_back)?.setOnClickListener { if (webView.canGoBack()) webView.goBack() }
        findViewById<ImageButton>(R.id.btn_home)?.setOnClickListener { showHomepageUI() }
        findViewById<ImageButton>(R.id.btn_fire)?.setOnClickListener { showClearDataDialog() }

        findViewById<View>(R.id.btn_tabs)?.setOnClickListener {
            startActivity(Intent(this, TabsActivity::class.java))
        }

        findViewById<ImageButton>(R.id.btn_menu)?.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.END)
        }
    }

    private fun setupEdgePanel() {
        findViewById<ImageView>(R.id.btn_close_panel)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
        }

        findViewById<LinearLayout>(R.id.menu_history)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        findViewById<LinearLayout>(R.id.menu_bookmarks)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, BookmarksActivity::class.java))
        }

        findViewById<LinearLayout>(R.id.menu_downloads)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, DownloadsActivity::class.java))
        }

        findViewById<LinearLayout>(R.id.menu_incognito)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            val openIncognitoTab = {
                val newTab = TabManager.addNewTab("kryptos://home", "Incognito Tab", true)
                TabManager.setActiveTab(newTab.id)
                showHomepageUI()
                updateTabCountUI()
                Toast.makeText(this, "Incognito Tab Opened", Toast.LENGTH_SHORT).show()
            }
            if (TabManager.tabsList.none { it.isIncognito }) {
                backupNormalCookies()
                clearAllCookies { runOnUiThread { openIncognitoTab() } }
            } else {
                openIncognitoTab()
            }
        }
        findViewById<LinearLayout>(R.id.menu_reader_mode)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            toggleReaderMode()
        }

        findViewById<LinearLayout>(R.id.menu_desktop_site)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            toggleDesktopMode()
        }

        findViewById<LinearLayout>(R.id.menu_video_download)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            startVideoDownloader()
        }

        findViewById<LinearLayout>(R.id.menu_passwords)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, PasswordManagerActivity::class.java))
        }

        findViewById<LinearLayout>(R.id.menu_settings)?.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        drawerLayout.addDrawerListener(object : DrawerLayout.DrawerListener {
            override fun onDrawerSlide(drawerView: View, slideOffset: Float) {}
            override fun onDrawerOpened(drawerView: View) {
                if (this@MainActivity::dockController.isInitialized) dockController.stopTimer()
            }
            override fun onDrawerClosed(drawerView: View) {
                if (this@MainActivity::dockController.isInitialized) dockController.resetAutoHideTimer()
            }
            override fun onDrawerStateChanged(newState: Int) {}
        })
    }

    private fun setupErrorPage() {
        findViewById<Button>(R.id.error_btn_retry)?.setOnClickListener {
            lastFailedUrl?.let { loadUrlOrSearch(it) }
        }
        findViewById<Button>(R.id.error_btn_home)?.setOnClickListener {
            showHomepageUI()
        }
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(GravityCompat.END)) {
                    drawerLayout.closeDrawer(GravityCompat.END)
                    return
                }
                if (customView != null) return
                if (isImmersiveMode) {
                    toggleImmersiveMode()
                    return
                }
                if (suggestionsList?.visibility == View.VISIBLE) {
                    hideSuggestions()
                    return
                }
                if (homepageContainer?.visibility == View.VISIBLE) return
                if (webView.canGoBack()) webView.goBack() else showHomepageUI()
            }
        })
    }

    private fun showClearDataDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val message = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "Clear Data"
        message.text = "Do you want to clear all browsing data?"
        btnConfirm.text = "Clear Data"

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            webView.clearCache(true)
            webView.clearHistory()
            WebStorage.getInstance().deleteAllData()
            CookieManager.getInstance().removeAllCookies(null)

            try {
                dbHelper.clearHistory()
                bookmarkDb.clearBookmarks()
                deleteDatabase("KryptosSmartDials.db")
                deleteDatabase("KryptosDownloads.db")
                prefs.edit().remove("saved_tabs").apply()
            } catch (e: Exception) { }

            TabManager.resetAllTabs()
            updateTabCountUI()
            showHomepageUI()
            renderSpeedDials()

            trackerCount = 0
            prefs.edit().putInt("tracker_count", 0).apply()
            updateTrackerUI()
            Toast.makeText(this, "Browsing data cleared!", Toast.LENGTH_SHORT).show()
        }
        dialog.show()
    }

    private fun loadUrlOrSearch(input: String) {
        hideSuggestions()
        hideKeyboard()
        addressBar?.clearFocus()

        val safeIndex = selectedEngineIndex.coerceIn(0, searchEngines.lastIndex)
        val isUrlInput = input.contains(".") && !input.contains(" ")
        val url = if (isUrlInput) {
            if (input.startsWith("http://") || input.startsWith("https://")) input else "https://$input"
        } else {
            searchEngines[safeIndex].second + Uri.encode(input)
        }

        // Kryptos Search Mode: per-tab state set/clear based on input type
        val activeTab = TabManager.getActiveTab()
        if (activeTab != null) {
            if (!isUrlInput && url.startsWith("https://search.brave.com/search")) {
                activeTab.searchMode = true
                activeTab.lockedQuery = input
                activeTab.kryptosSearchUrls.add(url)
            } else {
                activeTab.searchMode = false
                activeTab.lockedQuery = null
                if (isUrlInput) activeTab.kryptosSearchUrls.remove(url)
            }
        }
        TabManager.updateActiveTabTitle(url, url)
        homepageContainer?.visibility = View.GONE
        errorContainer?.visibility = View.GONE

        bottomDock?.setBackgroundColor(Color.TRANSPARENT)
        bottomDock?.elevation = 0f

        if (this::dockController.isInitialized) {
            dockController.setHomePage(false)
            dockController.hideDockAndShowPill()
        }

        val defangedUrl = defangUrl(url)
        isUpdatingUrl = true
        if (activeTab?.searchMode == true && activeTab.lockedQuery != null) {
            addressBar?.setText("kryptos ⋅ ${activeTab.lockedQuery}")
        } else {
            addressBar?.setText(defangedUrl)
        }
        isUpdatingUrl = false

        if (this::webView.isInitialized) {
            webView.visibility = View.VISIBLE
            if (defangedUrl.startsWith("http://")) {
                handleHttpUrl(defangedUrl)
            } else {
                webView.loadUrl(defangedUrl)
            }
        }
    }

    private fun checkHttpsAvailable(httpUrl: String): Boolean {
        return try {
            val httpsUrl = httpUrl.replaceFirst("http://", "https://")
            val conn = (java.net.URL(httpsUrl).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 3000
                readTimeout = 3000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
            }
            conn.connect()
            val code = conn.responseCode
            conn.disconnect()
            code in 100..599
        } catch (e: Exception) {
            false
        }
    }

    private fun handleHttpUrl(httpUrl: String) {
        if (pendingHttpCheck) return
        val defanged = defangUrl(httpUrl)

        // .onion = Tor hidden service — HTTP is expected & encrypted by Tor
        if (Uri.parse(defanged).host?.endsWith(".onion", ignoreCase = true) == true) {
            if (this::webView.isInitialized) {
                webView.visibility = View.VISIBLE
                webView.loadUrl(defanged)
            }
            return
        }

        // Tor mode: IP leak avoid — availability check skip, seedha dangerous dialog
        if (AppPreferences.isTorEnabled(this) && TorManager.isTorRunning()) {
            showDangerousSiteDialog(defanged)
            return
        }

        pendingHttpCheck = true
        Toast.makeText(this, "Checking secure connection...", Toast.LENGTH_SHORT).show()
        Thread {
            val httpsAvailable = checkHttpsAvailable(defanged)
            runOnUiThread {
                pendingHttpCheck = false
                if (httpsAvailable) showSecureAvailableDialog(defanged)
                else showDangerousSiteDialog(defanged)
            }
        }.start()
    }

    private fun showSecureAvailableDialog(httpUrl: String) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCancelable(false)

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val message = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "Secure Connection Available"
        message.text = "This site supports HTTPS. Load the secure version instead of HTTP?"
        btnConfirm.text = "Load HTTPS"
        btnCancel.text = "Continue HTTP"

        btnCancel.setOnClickListener {
            dialog.dismiss()
            if (this::webView.isInitialized) {
                webView.visibility = View.VISIBLE
                webView.loadUrl(httpUrl)
            }
        }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            if (this::webView.isInitialized) {
                webView.visibility = View.VISIBLE
                webView.loadUrl(httpUrl.replaceFirst("http://", "https://"))
            }
        }
        dialog.show()
    }

    private fun showDangerousSiteDialog(httpUrl: String) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCancelable(false)

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val message = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "This Site Is Not Secure"
        message.text = "This site cannot be loaded over HTTPS. Your connection will not be encrypted and could be intercepted by attackers. Continue anyway?"
        btnConfirm.text = "Continue Anyway"
        btnCancel.text = "Cancel"

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            if (this::webView.isInitialized) {
                webView.visibility = View.VISIBLE
                webView.loadUrl(httpUrl)
            }
        }
        dialog.show()
    }

    private fun showHomepageUI() {
        hideSuggestions()
        if (this::webView.isInitialized) {
            webView.stopLoading()
            webView.clearHistory()
            webView.clearCache(true)
            webView.loadUrl("about:blank")
        }
        TabManager.updateActiveTabTitle("Home", "kryptos://home")
        homepageContainer?.visibility = View.VISIBLE
        errorContainer?.visibility = View.GONE

        if (this::dockController.isInitialized) dockController.setHomePage(true)

        bottomDock?.setBackgroundResource(R.drawable.bg_bottom_dock)
        bottomDock?.elevation = 12f

        isUpdatingUrl = true
        addressBar?.setText("kryptos://home")
        isUpdatingUrl = false
        progressBar?.visibility = View.GONE
        btnBookmark?.setImageResource(R.drawable.ic_star_empty)
        renderSpeedDials()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = webView.settings

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, false)

        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        settings.databaseEnabled = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.setRendererPriorityPolicy(android.webkit.WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }

        settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

        webView.webViewClient = KryptosWebViewClient()
        webView.webChromeClient = KryptosWebChromeClient()

        // Kryptos Search Mode: JS bridge + document-start script (FOUC prevention)
        webView.addJavascriptInterface(KryptosSearch.ModeBridge(applicationContext), "KryptosMode")
        androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
            webView,
            KryptosSearch.DOC_START_JS,
            KryptosSearch.BRAVE_ORIGINS
        )

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            if (AppPreferences.isTorEnabled(this) && TorManager.isTorRunning()) {
                Toast.makeText(this, "Downloads disabled in Tor mode to prevent IP leak. Toggle Tor off to download.", Toast.LENGTH_LONG).show()
                return@setDownloadListener
            }
            try {
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val request = DownloadManager.Request(Uri.parse(url))
                request.setMimeType(mimeType)
                request.addRequestHeader("User-Agent", userAgent)
                val cookie = CookieManager.getInstance().getCookie(url)
                if (cookie != null) request.addRequestHeader("Cookie", cookie)
                request.setTitle(fileName)
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(request)

                val fullPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/" + fileName
                downloadDb.addDownload(fileName, url, fullPath)
                Toast.makeText(this, "Download Started...", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        applyForceDarkMode()
    }

    private fun applyForceDarkMode() {
        val isDarkForced = prefs.getBoolean("force_dark_mode", false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            webView.settings.isAlgorithmicDarkeningAllowed = isDarkForced
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            webView.settings.forceDark = if (isDarkForced) android.webkit.WebSettings.FORCE_DARK_ON else android.webkit.WebSettings.FORCE_DARK_OFF
        }
    }

    private fun checkAndClearCache() {
        Thread {
            try {
                val cacheSize = getDirSize(cacheDir)
                val sizeInMB = cacheSize / (1024 * 1024)

                if (sizeInMB > 100) {
                    runOnUiThread {
                        if (this::webView.isInitialized) webView.clearCache(true)
                        WebStorage.getInstance().deleteAllData()
                        Toast.makeText(this, "Cache auto-cleared to save space!", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) { }
        }.start()
    }

    private fun getDirSize(dir: File): Long {
        var size: Long = 0
        try {
            val files = dir.listFiles() ?: return 0
            for (file in files) {
                size += if (file.isFile) file.length() else getDirSize(file)
            }
        } catch (e: Exception) { }
        return size
    }

    private fun toggleDesktopMode() {
        val isDesktop = webView.settings.userAgentString.contains("Windows NT")
        if (!isDesktop) {
            webView.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"
            Toast.makeText(this, "Desktop Site Enabled", Toast.LENGTH_SHORT).show()
        } else {
            webView.settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
            Toast.makeText(this, "Mobile Site Enabled", Toast.LENGTH_SHORT).show()
        }
        webView.reload()
    }

    private fun startVideoDownloader() {
        Toast.makeText(this, "Searching for videos...", Toast.LENGTH_SHORT).show()

        val jsCode = """
            (function() {
                var videos = document.querySelectorAll('video');
                for(var i=0; i<videos.length; i++) {
                    if(videos[i].src) return videos[i].src;
                    var sources = videos[i].querySelectorAll('source');
                    for(var j=0; j<sources.length; j++) {
                        if(sources[j].src) return sources[j].src;
                    }
                }
                return "";
            })()
        """.trimIndent()

        webView.evaluateJavascript(jsCode) { result ->
            val videoUrl = result?.replace("\"", "")?.trim()

            if (!videoUrl.isNullOrEmpty() && videoUrl.startsWith("http")) {
                downloadVideoFile(videoUrl)
            } else {
                Toast.makeText(this, "No downloadable video found on this page.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun downloadVideoFile(videoUrl: String) {
        try {
            val fileName = "Kryptos_Video_${System.currentTimeMillis()}.mp4"
            val request = DownloadManager.Request(Uri.parse(videoUrl))
            request.setMimeType("video/mp4")
            request.addRequestHeader("User-Agent", webView.settings.userAgentString)
            val cookie = CookieManager.getInstance().getCookie(videoUrl)
            if (cookie != null) request.addRequestHeader("Cookie", cookie)
            request.setTitle(fileName)
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)

            val fullPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/" + fileName
            downloadDb.addDownload(fileName, videoUrl, fullPath)
            Toast.makeText(this, "Video Download Started...", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleReaderMode() {
        isReaderMode = !isReaderMode
        if (isReaderMode) {
            val readerJS = """
                (function() {
                    var elementsToRemove = document.querySelectorAll('header, footer, nav, aside, .ad, .ads, .advertisement, .sidebar, script, iframe, noscript, [role="banner"], [role="navigation"]');
                    for (var i = 0; i < elementsToRemove.length; i++) elementsToRemove[i].style.display = 'none';
                    var style = document.createElement('style');
                    style.innerHTML = `
                        html, body, div, article, main, section, span, p, h1, h2, h3, h4, h5, h6, li, table, tr, td { background-color: #0B0B0D !important; color: #FFFFFF !important; border-color: #242429 !important; font-family: sans-serif !important; }
                        a { color: #00E676 !important; text-decoration: none !important; }
                        img { max-width: 100% !important; height: auto !important; border-radius: 8px !important; }
                        body { padding: 20px !important; max-width: 800px !important; margin: 0 auto !important; font-size: 18px !important; line-height: 1.6 !important; }
                    `;
                    document.head.appendChild(style);
                })();
            """.trimIndent()
            webView.evaluateJavascript(readerJS, null)
            Toast.makeText(this, "Reader Mode ON", Toast.LENGTH_SHORT).show()
        } else {
            webView.reload()
            Toast.makeText(this, "Reader Mode OFF", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleImmersiveMode() {
        isImmersiveMode = !isImmersiveMode
        if (isImmersiveMode) hideUIForFullscreen() else showUIBackFromFullscreen()
    }

    private fun hideUIForFullscreen() {
        isImmersiveMode = true
        findViewById<View>(R.id.top_bar)?.visibility = View.GONE
        findViewById<View>(R.id.progress_bar)?.visibility = View.GONE
        bottomDock?.visibility = View.GONE
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN)
        if (this::dockController.isInitialized) { dockController.setHomePage(false); dockController.hideDockAndShowPill() }
    }

    private fun showUIBackFromFullscreen() {
        isImmersiveMode = false
        findViewById<View>(R.id.top_bar)?.visibility = View.VISIBLE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        if (homepageContainer?.visibility == View.VISIBLE) {
            if (this::dockController.isInitialized) dockController.setHomePage(true)
            bottomDock?.visibility = View.VISIBLE
        } else {
            if (this::dockController.isInitialized) { dockController.setHomePage(false); dockController.hideDockAndShowPill() }
        }
    }

    private fun startCustomVoiceSearch() {
        addressBar?.clearFocus()
        hideSuggestions()

        voiceSearchDialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        voiceSearchDialog?.requestWindowFeature(Window.FEATURE_NO_TITLE)
        voiceSearchDialog?.setContentView(R.layout.dialog_voice_search)
        voiceSearchDialog?.setCancelable(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) voiceSearchDialog?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)

        val txtStatus = voiceSearchDialog?.findViewById<TextView>(R.id.txt_listening_status)
        val btnCancel = voiceSearchDialog?.findViewById<FrameLayout>(R.id.btn_cancel_voice)
        val outerCircle = voiceSearchDialog?.findViewById<ImageView>(R.id.img_circle_outer)
        val innerCircle = voiceSearchDialog?.findViewById<ImageView>(R.id.img_circle_inner)

        if (outerCircle != null && innerCircle != null) {
            val rotateOuter = android.animation.ObjectAnimator.ofFloat(outerCircle, "rotation", 0f, 360f).apply { duration = 4000; repeatCount = android.animation.ObjectAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator() }
            val rotateInner = android.animation.ObjectAnimator.ofFloat(innerCircle, "rotation", 360f, 0f).apply { duration = 3000; repeatCount = android.animation.ObjectAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator() }
            rotateOuter.start(); rotateInner.start()
        }

        btnCancel?.setOnClickListener {
            speechRecognizer?.stopListening()
            voiceSearchDialog?.dismiss()
        }

        voiceSearchDialog?.show()

        if (speechRecognizer == null) speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { txtStatus?.text = "Listening..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { txtStatus?.text = "Processing..." }
            override fun onError(error: Int) { voiceSearchDialog?.dismiss(); Toast.makeText(this@MainActivity, "Didn't catch that.", Toast.LENGTH_SHORT).show() }
            override fun onResults(results: Bundle?) {
                voiceSearchDialog?.dismiss()
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    isUpdatingUrl = true
                    addressBar?.setText(matches[0])
                    isUpdatingUrl = false
                    loadUrlOrSearch(matches[0])
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) txtStatus?.text = matches[0]
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        speechRecognizer?.startListening(intent)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startCustomVoiceSearch() else Toast.makeText(this, "Microphone permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private fun backupNormalCookies() {
        normalCookiesBackup.clear()
        val cookieManager = CookieManager.getInstance()
        for (tab in TabManager.tabsList.filter { !it.isIncognito }) {
            val cookie = cookieManager.getCookie(tab.url)
            if (cookie != null) normalCookiesBackup[tab.url] = cookie
        }
        val commonSites = listOf("https://www.youtube.com", "https://github.com", "https://www.reddit.com", "https://www.google.com")
        for (site in commonSites) {
            val cookie = cookieManager.getCookie(site)
            if (cookie != null) normalCookiesBackup[site] = cookie
        }
    }

    private fun clearAllCookies(onComplete: (() -> Unit)? = null) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies {
            cookieManager.flush()
            onComplete?.invoke()
        }
        WebStorage.getInstance().deleteAllData()
    }

    private fun restoreNormalCookies() {
        val cookieManager = CookieManager.getInstance()
        for ((url, cookie) in normalCookiesBackup) cookieManager.setCookie(url, cookie)
        cookieManager.flush()
    }

    fun executeIncognitoKillNow() {
        if (!isWipingAndKilling.compareAndSet(false, true)) {
            abortAndRemoveTaskSilently()
            return
        }

        screenOffCheckHandler.removeCallbacksAndMessages(null)
        prefs.edit().putBoolean("wipe_on_next_launch", true).putBoolean("pending_incognito_exit", true).commit()
        TabManager.resetAllTabs()

        runOnUiThread {
            try {
                window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
                findViewById<View>(android.R.id.content)?.visibility = View.INVISIBLE

                if (this::webView.isInitialized) {
                    webView.visibility = View.INVISIBLE
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.clearHistory()
                    webView.clearFormData()
                    webView.clearCache(true)
                    webView.clearSslPreferences()
                }

                val cookieManager = CookieManager.getInstance()
                cookieManager.removeAllCookies { cookieManager.flush() }
                cookieManager.flush()
                WebStorage.getInstance().deleteAllData()
            } catch (e: Exception) { e.printStackTrace() }
            abortAndRemoveTaskSilently()
        }
    }

    override fun onRestart() {
        super.onRestart()
        if (prefs.getBoolean("pending_incognito_exit", false) || isWipingAndKilling.get()) abortAndRemoveTaskSilently()
    }

    override fun onStart() {
        super.onStart()
        if (prefs.getBoolean("pending_incognito_exit", false) || isWipingAndKilling.get()) {
            abortAndRemoveTaskSilently()
            return
        }
    }

    override fun onResume() {
        super.onResume()
        isBrowserPaused = false

        if (prefs.getBoolean("pending_incognito_exit", false) || isWipingAndKilling.get()) {
            abortAndRemoveTaskSilently()
            return
        }

        userLeftViaHomeOrRecents = false
        screenOffCheckHandler.removeCallbacksAndMessages(null)

        if (prefs.getBoolean("backup_normal_data", false)) {
            backupNormalCookies()
            clearAllCookies()
            prefs.edit().putBoolean("backup_normal_data", false).apply()
        }

        if (prefs.getBoolean("wipe_incognito_data", false)) {
            prefs.edit().putBoolean("wipe_incognito_data", false).apply()
            clearAllCookies {
                restoreNormalCookies()
                runOnUiThread {
                    val currentTab = TabManager.getActiveTab()
                    if (currentTab?.url == "kryptos://home") showHomepageUI() else if (currentTab != null) loadUrlOrSearch(currentTab.url)
                }
            }
        }

        findViewById<View>(android.R.id.content)?.visibility = View.VISIBLE
        if (this::webView.isInitialized && webView.visibility != View.VISIBLE) webView.visibility = View.VISIBLE
        updateSecureFlag()
        applyForceDarkMode()

        // Tor: agar enabled hai aur running hai par proxy apply nahi hua (edge case),
        // toh port leke apply kar do. Normally onConnected callback handle karta hai.
        if (AppPreferences.isTorEnabled(this) && TorManager.isTorRunning()) {
            try {
                val port = org.torproject.jni.TorService.socksPort
                if (port > 0) TorManager.applyProxy(this, port)
            } catch (e: Throwable) { /* ignore */ }
        }

        val isFullscreenEnabled = prefs.getBoolean("fullscreen_mode", false)
        if (isFullscreenEnabled && !isImmersiveMode) hideUIForFullscreen()
        else if (!isFullscreenEnabled && isImmersiveMode) showUIBackFromFullscreen()

        updateTabCountUI()
        renderSpeedDials()

        val activeTab = TabManager.getActiveTab()
        if (activeTab != null) {
            // Save current tab's WebView state before switching
            if (lastActiveTabId != null && lastActiveTabId != activeTab.id) {
                val oldTab = TabManager.tabsList.find { it.id == lastActiveTabId }
                if (oldTab != null && this::webView.isInitialized) {
                    oldTab.webViewState = Bundle().also { webView.saveState(it) }
                }
            }

            if (activeTab.url == "kryptos://home") {
                // Already on homepage? Reload mat karo
                if (webView.url != "about:blank") {
                    showHomepageUI()
                }
            } else if (this::webView.isInitialized) {
                // Already correct page loaded? Kuch mat karo (no reload!)
                val currentUrl = webView.url
                if (currentUrl != null && currentUrl == activeTab.url) {
                    // skip — already showing this page
                } else {
                    val savedState = activeTab.webViewState
                    if (savedState != null) {
                        webView.restoreState(savedState)
                    } else {
                        loadUrlOrSearch(activeTab.url)
                    }
                }
            }
            lastActiveTabId = activeTab.id
        }
        startTrackingTime()
    }

    override fun onPause() {
        isBrowserPaused = true
        stopTrackingTime()

        if (TabManager.hasIncognitoTabs()) {
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            if (this::webView.isInitialized) webView.visibility = View.INVISIBLE
        }

        if (isScreenOffOrLocked() && shouldKillIncognito()) executeIncognitoKillNow()
        if (!isWipingAndKilling.get()) TabManager.saveTabsToPrefs(this)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (TabManager.hasIncognitoTabs() || isWipingAndKilling.get()) {
            outState.clear()
            return
        }
        outState.clear()
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        screenOffCheckHandler.removeCallbacksAndMessages(null)
        try {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.unregisterDisplayListener(displayListener)
        } catch (e: Exception) { }

        try {
            unregisterReceiver(screenOffReceiver)
        } catch (e: Exception) { }

        // Tor listener unregister — memory leak avoid
        TorManager.removeListener(torStatusListener)

        TabManager.clearIncognitoTabs()
        speechRecognizer?.destroy()

        if (this::webView.isInitialized) {
            try {
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView.destroy()
            } catch (e: Exception) { }
        }
        super.onDestroy()
    }

    inner class KryptosWebViewClient : WebViewClient() {

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val url = request?.url?.toString()?.lowercase() ?: return super.shouldInterceptRequest(view, request)
            for (domain in TrackerList.blockedDomains) {
                if (url.contains(domain)) {
                    trackerCount++
                    prefs.edit().putInt("tracker_count", trackerCount).apply()
                    runOnUiThread { updateTrackerUI() }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream("".toByteArray()))
                }
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url?.toString() ?: return false

            if (url.startsWith("tel:") || url.startsWith("mailto:") || url.startsWith("sms:") || url.startsWith("geo:") || url.startsWith("intent:") || url.startsWith("whatsapp:")) {
                confirmAndOpenExternalUrl(url)
                return true
            }

            if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("about:") && !url.startsWith("kryptos://")) return true

            val downloadExtensions = listOf(
                ".apk", ".aab", ".xapk", ".zip", ".rar", ".7z", ".tar", ".gz", ".bz2", ".xz",
                ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx", ".txt", ".csv", ".rtf", ".odt",
                ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".bmp", ".tiff", ".heic",
                ".mp4", ".mkv", ".avi", ".mov", ".wmv", ".flv", ".webm", ".3gp",
                ".mp3", ".wav", ".aac", ".flac", ".ogg", ".m4a", ".opus",
                ".exe", ".msi", ".dmg", ".iso", ".bin",
                ".epub", ".mobi", ".azw3", ".torrent", ".ttf", ".otf", ".woff", ".woff2"
            )

            val isDownload = downloadExtensions.any { url.lowercase().endsWith(it) } || url.contains("release-assets.githubusercontent.com")
            if (isDownload) {
                if (AppPreferences.isTorEnabled(this@MainActivity) && TorManager.isTorRunning()) {
                    Toast.makeText(this@MainActivity, "Downloads disabled in Tor mode. Toggle Tor off.", Toast.LENGTH_LONG).show()
                    return true
                }
                try {
                    val rawName = URLUtil.guessFileName(url, null, null)
                    val fileName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    if (fileName.isEmpty() || fileName.contains("..")) {
                        Toast.makeText(this@MainActivity, "Invalid filename", Toast.LENGTH_SHORT).show()
                        return true
                    }
                    val dmRequest = DownloadManager.Request(Uri.parse(url))
                    val ext = fileName.substringAfterLast('.', "").lowercase()
                    val mime = android.webkit.MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                    dmRequest.setMimeType(mime)
                    dmRequest.addRequestHeader("User-Agent", request.requestHeaders?.get("User-Agent") ?: webView.settings.userAgentString)
                    if (url.startsWith("https://")) {
                        val cookie = CookieManager.getInstance().getCookie(url)
                        if (cookie != null) dmRequest.addRequestHeader("Cookie", cookie)
                    }
                    dmRequest.setTitle(fileName)
                    dmRequest.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    dmRequest.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

                    val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.enqueue(dmRequest)

                    val fullPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/" + fileName
                    downloadDb.addDownload(fileName, url, fullPath)

                    Toast.makeText(this@MainActivity, "Download Started...", Toast.LENGTH_SHORT).show()
                    return true
                } catch (e: Exception) { e.printStackTrace() }
            }

                        // HTTP intercept — must happen BEFORE defang so dialog gets clean URL
            if (url.startsWith("http://")) {
                handleHttpUrl(url)
                return true
            }

            val defangedUrl = defangUrl(url)
            if (url != defangedUrl) {
                view?.loadUrl(defangedUrl)
                return true
            }
            return false
        }
        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)

            val newDomain = UrlUtils.getBaseDomain(url ?: "")
            if (newDomain != null && newDomain != currentSessionDomain) {
                stopTrackingTime()
                currentSessionDomain = newDomain
                startTrackingTime()
            } else if (newDomain != null) {
                startTrackingTime()
            }

            // Kryptos Search Mode detection — per-URL, no global state
            val activeTab = TabManager.getActiveTab()
            if (activeTab != null && url != null && url != "about:blank") {
                val isKryptosUrl = activeTab.kryptosSearchUrls.contains(url)
                val isBraveSearch = url.startsWith("https://search.brave.com/search")
                when {
                    isKryptosUrl -> activeTab.searchMode = true
                    isBraveSearch && activeTab.searchMode -> {
                        // Continuing within session (pagination / related search)
                        activeTab.kryptosSearchUrls.add(url)
                    }
                    else -> activeTab.searchMode = false
                }
            }

            // Address bar — `kryptos ⋅ X` in Kryptos mode, real URL otherwise
            isUpdatingUrl = true
            val displayUrl = when {
                activeTab?.searchMode == true && url != null && url.startsWith("https://search.brave.com/search") -> {
                    val q = Uri.parse(url).getQueryParameter("q") ?: ""
                    "kryptos ⋅ $q"
                }
                url == null || url == "about:blank" -> "kryptos://home"
                else -> url
            }
            addressBar?.setText(displayUrl)
            isUpdatingUrl = false
            errorContainer?.visibility = View.GONE
        }
        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            progressBar?.visibility = View.GONE

            if (url == "about:blank" || url == "kryptos://home" || url == null) return

            val activeTab = TabManager.getActiveTab()
            if (activeTab?.url == "kryptos://home") return

            val title = view?.title ?: "New Tab"
            TabManager.updateActiveTabTitle(title, url)

            if (activeTab?.isIncognito != true) {
                val lowerUrl = url.lowercase()
                val isSearch = lowerUrl.contains("?q=") || lowerUrl.contains("&q=") || lowerUrl.contains("/search?") || lowerUrl.contains("?p=")
                if (!isSearch) {
                    try { dbHelper.addHistory(title, url) } catch (e: Exception) { e.printStackTrace() }
                }
            }

            try {
                if (bookmarkDb.isBookmarked(url)) btnBookmark?.setImageResource(R.drawable.ic_star_filled)
                else btnBookmark?.setImageResource(R.drawable.ic_star_empty)
            } catch (e: Exception) { e.printStackTrace() }

            if (this@MainActivity::dockController.isInitialized) dockController.updatePillColor()

            startTrackingTime()
            renderSpeedDials()
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            lastFailedUrl = request.url?.toString()
            errorContainer?.visibility = View.VISIBLE
                homepageContainer?.visibility = View.GONE
            }
        }
    }

    inner class KryptosWebChromeClient : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            super.onProgressChanged(view, newProgress)
            if (newProgress < 100) {
                progressBar?.visibility = View.VISIBLE
                progressBar?.progress = newProgress
            } else {
                progressBar?.visibility = View.GONE
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (customView != null) {
                onHideCustomView()
                return
            }
            customView = view
            customViewCallback = callback

            val fullscreenContainer = findViewById<FrameLayout>(R.id.fullscreen_container)
            fullscreenContainer.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            fullscreenContainer.visibility = View.VISIBLE

            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            hideUIForFullscreen()
        }

        override fun onHideCustomView() {
            if (customView == null) return
            val fullscreenContainer = findViewById<FrameLayout>(R.id.fullscreen_container)
            fullscreenContainer.removeView(customView)
            fullscreenContainer.visibility = View.GONE
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null

            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            showUIBackFromFullscreen()
        }
    }
}
