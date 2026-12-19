package com.kryptos.browser

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.widget.LinearLayout
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.view.Window
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.FileProvider
import com.kryptos.browser.data.prefs.AppPreferences
import com.kryptos.browser.tor.TorManager
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: android.content.SharedPreferences
    private var pendingUpdateFile: File? = null
    private var txtTorStatus: TextView? = null

    // Tor status listener — onStart pe register, onStop pe unregister
    private val torStatusListener = object : TorManager.TorStatusListener {
        override fun onStarting() {
            txtTorStatus?.text = getString(R.string.tor_status_starting)
        }

        override fun onConnected(socksPort: Int) {
            txtTorStatus?.text = getString(R.string.tor_status_connected)
            // Proxy apply globally — Settings se Tor on karte hi MainActivity ka WebView
            // background mein bhi pick up kar lega jab resume hoga
            TorManager.applyProxy(this@SettingsActivity, socksPort)
        }

        override fun onStopped() {
            txtTorStatus?.text = getString(R.string.tor_status_off)
        }

        override fun onFailed(reason: String) {
            txtTorStatus?.text = getString(R.string.tor_status_failed)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        prefs = getSharedPreferences("kryptos_prefs", Context.MODE_PRIVATE)

        // UI Bindings
        val switchSuggestions = findViewById<Switch>(R.id.switch_suggestions)
        val switchDarkMode = findViewById<Switch>(R.id.switch_dark_mode)
        val switchIncognitoKill = findViewById<Switch>(R.id.switch_incognito_kill)
        val switchForceDark = findViewById<Switch>(R.id.switch_force_dark)
        val switchFullscreen = findViewById<Switch>(R.id.switch_fullscreen)
        val switchTor = findViewById<Switch>(R.id.switch_tor)
        txtTorStatus = findViewById(R.id.txt_tor_status)

        val txtClearData = findViewById<LinearLayout>(R.id.txt_clear_data_settings)
        val txtSetDefault = findViewById<LinearLayout>(R.id.txt_set_default_browser)
        val txtCheckUpdates = findViewById<LinearLayout>(R.id.txt_check_updates)
        val txtBuyMeCoffee = findViewById<LinearLayout>(R.id.txt_buy_me_coffee)
        val txtPasswordManager = findViewById<LinearLayout>(R.id.txt_password_manager)
        val txtReportBug = findViewById<android.widget.LinearLayout>(R.id.txt_report_bug)

        // Load Saved States
        switchSuggestions.isChecked = prefs.getBoolean("search_suggestions", true)
        switchDarkMode.isChecked = prefs.getBoolean("dark_mode", false)
        switchIncognitoKill.isChecked = prefs.getBoolean("incognito_kill", true)
        switchForceDark.isChecked = prefs.getBoolean("force_dark_mode", false)
        switchFullscreen.isChecked = prefs.getBoolean("fullscreen_mode", false)
        switchTor.isChecked = AppPreferences.isTorEnabled(this)

        // Tor: agar enabled hai par abhi chal nahi raha (e.g., MainActivity background mein hai),
        // toh yahin se start kar do. TorManager idempotent hai — already running ho toh no-op.
        if (AppPreferences.isTorEnabled(this) && !TorManager.isTorRunning()) {
            TorManager.startTor(this)
        }
        updateTorStatusText()

        // Tor Switch Listener
        switchTor.setOnCheckedChangeListener { _, isChecked ->
            AppPreferences.setTorEnabled(this, isChecked)
            if (isChecked) {
                TorManager.startTor(this)
                Toast.makeText(this, R.string.tor_toast_enabled, Toast.LENGTH_SHORT).show()
            } else {
                TorManager.stopTor(this)
                TorManager.clearProxy(this)
                Toast.makeText(this, R.string.tor_toast_disabled, Toast.LENGTH_SHORT).show()
            }
        }

        // Listeners for Switches
        switchSuggestions.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("search_suggestions", isChecked).apply()
        }

        switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("dark_mode", isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
        }

        switchIncognitoKill.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("incognito_kill", isChecked).commit()
        }

        switchForceDark.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("force_dark_mode", isChecked).apply()
        }

        switchFullscreen.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("fullscreen_mode", isChecked).apply()
        }

        // Set as Default Browser
        txtSetDefault.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = getSystemService(Context.ROLE_SERVICE) as android.app.role.RoleManager
                if (roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_BROWSER)) {
                    if (roleManager.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER)) {
                        Toast.makeText(this, "Kryptos is already your default browser!", Toast.LENGTH_SHORT).show()
                    } else {
                        val intent = roleManager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_BROWSER)
                        startActivityForResult(intent, 1234)
                    }
                }
            } else {
                val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                startActivity(intent)
            }
        }

        // Password Manager
        txtPasswordManager.setOnClickListener {
            startActivity(Intent(this, PasswordManagerActivity::class.java))
        }

        // Clear Data Option
        txtClearData.setOnClickListener {
            val dialog = Dialog(this)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setContentView(R.layout.dialog_custom)
            dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

            val title = dialog.findViewById<TextView>(R.id.dialog_title)
            val message = dialog.findViewById<TextView>(R.id.dialog_message)
            val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
            val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

            title.text = "Clear Data"
            message.text = "Are you sure you want to clear all browsing data?"
            btnConfirm.text = "Clear"

            btnCancel.setOnClickListener { dialog.dismiss() }
            btnConfirm.setOnClickListener {
                dialog.dismiss()

                WebStorage.getInstance().deleteAllData()
                val cookieManager = CookieManager.getInstance()
                cookieManager.removeAllCookies(null)
                cookieManager.flush()
                
                val historyDb = HistoryDatabaseHelper(this)
                historyDb.clearHistory()
                
                val bookmarkDb = BookmarkDatabaseHelper(this)
                bookmarkDb.clearBookmarks()
                
                deleteDatabase("KryptosSmartDials.db")
                deleteDatabase("KryptosDownloads.db")
                prefs.edit().remove("saved_tabs").apply()

                TabManager.resetAllTabs()

                showCustomToast("All browsing data cleared successfully!")
            }
            dialog.show()
        }

        // Check for Updates
        txtCheckUpdates.setOnClickListener {
            showCheckingDialog()
        }

        // Report a Bug
        txtReportBug.setOnClickListener {
            showBugReportDialog()
        }

        // Buy Me a Coffee
        txtBuyMeCoffee.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("https://www.buymeacoffee.com/Emberlog")
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        TorManager.addListener(torStatusListener)
        // Jab activity foreground mein aaye, current state ke hisaab se status text refresh kar
        updateTorStatusText()
    }

    override fun onStop() {
        super.onStop()
        TorManager.removeListener(torStatusListener)
    }

    private fun updateTorStatusText() {
        val tv = txtTorStatus ?: return
        when {
            TorManager.isTorRunning() -> tv.text = getString(R.string.tor_status_connected)
            AppPreferences.isTorEnabled(this) -> tv.text = getString(R.string.tor_status_starting)
            else -> tv.text = getString(R.string.tor_status_off)
        }
    }

    private fun verifyApkSignature(apkFile: File): Boolean {
        return try {
            val pm = packageManager
            val newInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            } ?: return false

            val newSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                newInfo.signingInfo?.apkContentsSigners ?: return false
            } else {
                @Suppress("DEPRECATION")
                newInfo.signatures ?: return false
            }

            val currentInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }

            val currentSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                currentInfo.signingInfo?.apkContentsSigners ?: return false
            } else {
                @Suppress("DEPRECATION")
                currentInfo.signatures ?: return false
            }

            if (newSigs.size != currentSigs.size) return false
            for (i in newSigs.indices) {
                if (!newSigs[i].toByteArray().contentEquals(currentSigs[i].toByteArray())) return false
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun onResume() {
        super.onResume()
        val apkToInstall = pendingUpdateFile
        if (apkToInstall != null && apkToInstall.exists()) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()) {
                pendingUpdateFile = null
                installApk(apkToInstall)
            }
        }
    }
    private fun showCheckingDialog() {
        if (AppPreferences.isTorEnabled(this) && TorManager.isTorRunning()) {
            showCustomToast("Update check disabled while Tor is active. Toggle Tor off to check.")
            return
        }
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCancelable(false)

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val message = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "Updates"
        message.text = "Checking for updates..."
        btnCancel.visibility = View.GONE
        btnConfirm.visibility = View.GONE
        dialog.show()

        Thread {
            try {
                val url = URL("https://api.github.com/repos/Emberlog/Kryptos-Browser/releases/latest")
                val connection = (url.openConnection() as HttpsURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 15000
                    setRequestProperty("Accept", "application/vnd.github.v3+json")
                    setRequestProperty("User-Agent", "KryptosBrowser-Updater")
                }

                val responseCode = connection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = org.json.JSONObject(response)
                    val rawTag = json.optString("tag_name", "")
                    val latestVersion = extractVersionNumbers(rawTag)

                    val packageInfo = packageManager.getPackageInfo(packageName, 0)
                    val currentVersion = extractVersionNumbers(packageInfo.versionName ?: "1.0.0")

                    runOnUiThread {
                        dialog.dismiss()
                        if (latestVersion.isNotEmpty() && isNewerVersion(latestVersion, currentVersion)) {
                            val assets = json.optJSONArray("assets")
                            var downloadUrl = ""
                            if (assets != null) {
                                for (i in 0 until assets.length()) {
                                    val assetObj = assets.getJSONObject(i)
                                    if (assetObj.optString("name", "").lowercase().endsWith(".apk")) {
                                        downloadUrl = assetObj.optString("browser_download_url", "")
                                        break
                                    }
                                }
                            }
                            if (downloadUrl.isNotEmpty()) {
                                showUpdateDialog(rawTag.ifEmpty { latestVersion }, downloadUrl)
                            } else {
                                showCustomToast("New release found ($rawTag), but no APK asset is attached.")
                            }
                        } else {
                            showCustomToast("You are on the latest version (v${packageInfo.versionName ?: currentVersion})")
                        }
                    }
                } else {
                    runOnUiThread {
                        dialog.dismiss()
                        showCustomToast("Could not check updates (HTTP $responseCode)")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    dialog.dismiss()
                    showCustomToast("Failed to check updates: ${e.message}")
                }
            }
        }.start()
    }

    private fun extractVersionNumbers(raw: String): String {
        val match = Regex("\\d+(\\.\\d+)*").find(raw)
        return match?.value ?: raw.replace("v", "", ignoreCase = true).trim()
    }

    private fun showBugReportDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_bug_report)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val etDescription = dialog.findViewById<android.widget.EditText>(R.id.et_bug_description)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_bug_cancel)
        val btnSubmit = dialog.findViewById<TextView>(R.id.btn_bug_submit)

        btnCancel.setOnClickListener { dialog.dismiss() }

        btnSubmit.setOnClickListener {
            val description = etDescription.text.toString().trim()
            if (description.isEmpty()) {
                Toast.makeText(this, "Please describe the bug", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialog.dismiss()
            sendBugReport(description)
        }
        dialog.show()
    }
    private fun sendBugReport(description: String) {
        if (AppPreferences.isTorEnabled(this) && TorManager.isTorRunning()) {
            showCustomToast("Bug reports disabled while Tor is active. Toggle Tor off to send.")
            return
        }
        val progressDialog = android.app.ProgressDialog(this)
        progressDialog.setMessage("Sending report...")
        progressDialog.setCancelable(false)
        progressDialog.show()

        Thread {
            try {
                val webhookUrl = BuildConfig.DISCORD_WEBHOOK_URL

                if (webhookUrl.isEmpty()) {
                    throw Exception("Webhook URL is not configured.")
                }
                if (webhookUrl.isEmpty()) {
                    throw Exception("Webhook URL is not configured.")
                }

                val packageInfo = packageManager.getPackageInfo(packageName, 0)
                val appVersion = packageInfo.versionName
                val deviceModel = android.os.Build.MODEL
                val androidVersion = android.os.Build.VERSION.RELEASE

                // Create JSON Payload for Discord Embed
                val jsonPayload = org.json.JSONObject().apply {
                    val embedsArray = org.json.JSONArray()
                    val embedObj = org.json.JSONObject().apply {
                        put("title", "🐞 New Bug Report")
                        put("description", description)
                        put("color", 1507328) // Neon Green in decimal

                        val fieldsArray = org.json.JSONArray()

                        fieldsArray.put(org.json.JSONObject().apply {
                            put("name", "App Version")
                            put("value", "v$appVersion")
                            put("inline", true)
                        })
                        fieldsArray.put(org.json.JSONObject().apply {
                            put("name", "Device")
                            put("value", deviceModel)
                            put("inline", true)
                        })
                        fieldsArray.put(org.json.JSONObject().apply {
                            put("name", "Android OS")
                            put("value", "Android $androidVersion")
                            put("inline", true)
                        })

                        put("fields", fieldsArray)
                    }
                    embedsArray.put(embedObj)
                    put("embeds", embedsArray)
                }

                // Send HTTP POST Request
                val url = java.net.URL(webhookUrl)
                val connection = url.openConnection() as javax.net.ssl.HttpsURLConnection
                connection.requestMethod = "POST"
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("User-Agent", "Kryptos-Bot")
                connection.doOutput = true

                val outputStream = connection.outputStream
                outputStream.write(jsonPayload.toString().toByteArray())
                outputStream.flush()
                outputStream.close()

                val responseCode = connection.responseCode

                runOnUiThread {
                    progressDialog.dismiss()
                    if (responseCode in 200..299) {
                        showCustomToast("Report sent successfully. Thank you!")
                    } else {
                        showCustomToast("Failed to send report (Error: $responseCode)")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    progressDialog.dismiss()
                    showCustomToast("Failed to send report: ${e.message}")
                }
            }
        }.start()
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = latest.split(".").map { it.toIntOrNull() ?: 0 }
        val currentParts = current.split(".").map { it.toIntOrNull() ?: 0 }

        val maxLength = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLength) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    private fun showUpdateDialog(version: String, downloadUrl: String) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val message = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "Update Available"
        message.text = "A new version ($version) is available. Updating will overwrite the app while keeping your bookmarks, downloads, and cookies intact."
        btnConfirm.text = "Update"
        btnConfirm.setTextColor(Color.parseColor("#00E676"))

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            downloadAndInstallApk(downloadUrl)
        }
        dialog.show()
    }

    private fun downloadAndInstallApk(apkUrl: String) {
        if (!apkUrl.startsWith("https://")) {
            showCustomToast("Update URL is not HTTPS. Aborted for security.")
            return
        }
        val progressDialog = android.app.ProgressDialog(this)
        progressDialog.setMessage("Downloading update...")
        progressDialog.setCancelable(false)
        progressDialog.show()

        Thread {
            try {
                try { CookieManager.getInstance().flush() } catch (e: Exception) { }

                val targetDir = File(cacheDir, "updates")
                if (!targetDir.exists()) targetDir.mkdirs()
                val apkFile = File(targetDir, "kryptos_update.apk")
                if (apkFile.exists()) apkFile.delete()

                var currentUrl = apkUrl
                var redirects = 0
                var connection: HttpURLConnection

                while (true) {
                    connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 20000
                        readTimeout = 30000
                        setRequestProperty("User-Agent", "KryptosBrowser-Updater")
                        setRequestProperty("Accept", "application/octet-stream")
                    }
                    connection.connect()
                    val code = connection.responseCode
                    if (code in 300..399 && redirects < 5) {
                        val location = connection.getHeaderField("Location") ?: break
                        connection.disconnect()
                        if (!location.startsWith("https://")) {
                            throw Exception("Insecure redirect detected — aborting.")
                        }
                        currentUrl = location
                        redirects++
                    } else {
                        break
                    }
                }

                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw Exception("Download failed with HTTP ${connection.responseCode}")
                }

                connection.inputStream.use { input ->
                    apkFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                if (!apkFile.exists() || apkFile.length() < 10_000L) {
                    throw Exception("Downloaded APK is incomplete or corrupted.")
                }

                runOnUiThread {
                    progressDialog.dismiss()
                    installApk(apkFile)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    progressDialog.dismiss()
                    showCustomToast("Update failed: ${e.message}")
                }
            }
        }.start()
    }

    private fun installApk(apkFile: File) {
        if (!verifyApkSignature(apkFile)) {
            showCustomToast("Update signature verification failed. Install aborted.")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!packageManager.canRequestPackageInstalls()) {
                pendingUpdateFile = apkFile
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
                return
            }
        }

        val apkUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun showCustomToast(message: String) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_custom)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val title = dialog.findViewById<TextView>(R.id.dialog_title)
        val msg = dialog.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialog.findViewById<TextView>(R.id.btn_dialog_cancel)
        val btnConfirm = dialog.findViewById<TextView>(R.id.btn_dialog_confirm)

        title.text = "Message"
        title.visibility = View.VISIBLE
        btnCancel.visibility = View.GONE
        btnConfirm.text = "OK"
        msg.text = message

        btnConfirm.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
