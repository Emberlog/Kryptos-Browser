<div align="center">
  <img src="app/src/main/res/drawable/app_icon.png" width="120" alt="Kryptos Browser Logo">
  
  <h1>Kryptos Browser</h1>
  <p><b>Next-Gen Privacy. Dark Sci-Fi UI. Unmatched Speed.</b></p>

  <p>
    <a href="https://github.com/RishabhIsGreat77/Kryptos-Browser/releases/latest">
      <img src="https://img.shields.io/badge/Version-6.0.0-00E676?style=for-the-badge&logo=android" alt="Version 6.0.0">
    </a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+">
    <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
    <img src="https://img.shields.io/badge/Status-Stable-00E676?style=for-the-badge" alt="Stable">
  </p>

  <br>

  <a href="https://www.buymeacoffee.com/Emberlog" target="_blank">
    <img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me A Coffee" style="height: 50px !important;width: 180px !important;" >
  </a>
</div>

---

## 📖 Overview

**Kryptos** is a high-performance, privacy-centric Android browser engineered for speed and security. Built with a deep matte-black and neon-green dark sci-fi aesthetic, it provides a seamless, feature-rich browsing experience without the bloatware.

Developed entirely from an Android mobile device using cloud-based CI/CD (GitHub Actions), Kryptos proves that enterprise-grade software can be built anywhere.

---

## 🚀 What's New in V6 (The Ultimate Upgrade)

V6 transforms Kryptos into a fully-fledged, power-user browser with advanced security and utility features.

*   **🎭 Edge Panel UI:** The classic 3-dots menu is replaced with a sleek, slide-out Edge Panel, giving you quick access to History, Bookmarks, Downloads, and Tools.
*   **🔐 Local Password Manager:** Securely save, manage, and auto-fill passwords. All data is encrypted locally using AES-256 encryption (Zero-Knowledge architecture).
*   **📱 Home Screen Widgets:** Includes a Quick Search Widget and a dedicated Incognito Widget for instant, private browsing right from your home screen.
*   **📹 In-Built Video Downloader:** Automatically detects and downloads MP4 videos directly from websites using the Edge Panel.
*   **🐞 In-App Bug Reporting:** Found an issue? Report it directly from Settings. The app automatically attaches device details and securely sends the report via Discord Webhook.
*   **⚡ Performance Boost:** Upgraded tracker blocking using `HashSet` for O(1) lookups, WebView hardware acceleration, and aggressive caching for lightning-fast page loads.

---

## 🔒 Core Privacy & Security Features

*   **Incognito Auto-Kill (Android 12-16 compliant):** Advanced lifecycle management ensures that when the screen turns off, all incognito data is instantly wiped, and the app removes itself from the Recent Apps menu.
*   **Advanced Ad-Blocker:** Built-in integration of 500+ blacklisted domains.
*   **Link Defanger:** Automatically strips tracking parameters (e.g., `utm_source`, `fbclid`) from URLs.
*   **Mixed Content Blocker:** Blocks insecure `http://` trackers from loading on secure `https://` websites.
*   **Secure Auto-Updater:** Uses permanent Keystore signing and GitHub Secrets to ensure seamless, data-retaining updates.

## ✨ Core Browser Features

*   **Smart Speed Dial:** A custom algorithm ranking sites by Frequency, Recency, Duration, and Engagement. Only the top 8 are displayed.
*   **Reader Mode:** Injects custom CSS/JS to strip ads and format articles into a clean, dark, readable layout.
*   **Custom Voice Search:** Live-transcription voice search with a glowing dark-themed UI dialog.
*   **Force Dark Mode:** Forces all websites to render in a dark theme.
*   **Export/Import Bookmarks:** Full JSON backup and restore functionality.

---

## 🏗️ Architecture & Tech Stack

| Component | Technology |
| :--- | :--- |
| **Language** | Kotlin |
| **UI Framework** | Native Android XML (ConstraintLayout, Material Design) |
| **Local Storage** | SQLite (`SQLiteOpenHelper`) for Passwords, Smart Dials, History, & Bookmarks |
| **Security** | AES-256 Encryption, Android Keystore, Base64 Obfuscation |
| **Cloud Build** | GitHub Actions (JDK 17, Gradle 8.7) |
| **Min SDK** | 26 (Android 8.0) |
| **Target SDK** | 34 (Android 14) |

---

## 📂 Key Architecture Files

*   `MainActivity.kt`: Core WebView logic, Edge Panel, Auto-Fill JS Injection, Lifecycle management.
*   `SettingsActivity.kt`: Card-based UI, Auto-Updater, Bug Reporting (Discord API).
*   `PasswordDatabaseHelper.kt`: AES Encrypted SQLite management for credentials.
*   `SmartSpeedDialDatabaseHelper.kt`: Algorithmic scoring engine for Speed Dial.
*   `DockController.kt`: Handles the auto-hiding floating dock animations.

---

## 🛠️ Building the Project

Kryptos utilizes a fully cloud-based CI/CD pipeline. **No local PC or Android Studio is required.**

1. **Fork/Clone** the repository.
2. Make your desired code changes directly via the GitHub Web UI.
3. Commit your changes to the `main` branch.
4. Navigate to the **Actions** tab.
5. The `Build Debug APK` workflow will automatically compile the code and securely inject your Keystore and API keys.
6. Download the `.apk` artifact once the build succeeds.

---

## 🤝 Connect & Support

If you love Kryptos, consider supporting the development! Your support keeps this project alive and ad-free.

<a href="https://www.buymeacoffee.com/Emberlog" target="_blank">
  <img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me A Coffee" style="height: 40px !important;width: 145px !important;" >
</a>

<br><br>

**Follow the Developer for Updates & Announcements:**

<p>
  <a href="https://reddit.com/u/Emberlog_">
    <img src="https://img.shields.io/badge/Reddit-Emberlog_-FF4500?style=for-the-badge&logo=reddit&logoColor=white" alt="Reddit">
  </a>
  <a href="https://instagram.com/emberlog_">
    <img src="https://img.shields.io/badge/Instagram-@emberlog_-E4405F?style=for-the-badge&logo=instagram&logoColor=white" alt="Instagram">
  </a>
</p>

---

<div align="center">
  <p>Developed with ❤️ by <b>Rishabh</b>.</p>
  <p><i>Built with passion, purely from an Android Phone.</i> 📱</p>
</div>
