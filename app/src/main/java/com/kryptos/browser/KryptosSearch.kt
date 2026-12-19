package com.kryptos.browser

import android.webkit.JavascriptInterface

object KryptosSearch {

    class ModeBridge {
        @JavascriptInterface
        fun isSearchMode(): Boolean = TabManager.getActiveTab()?.searchMode == true
    }

    val BRAVE_ORIGINS = setOf(
        "https://search.brave.com",
        "https://www.search.brave.com"
    )

    /** TODO: apni custom CSS yahan daal */
    private const val CUSTOM_CSS = """
"""

    private fun jsString(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""

    val DOC_START_JS: String = """
(function() {
    try {
        if (!window.KryptosMode || !window.KryptosMode.isSearchMode()) return;
    } catch (e) { return; }

    var css = ${jsString(CUSTOM_CSS)};

    function injectStyle() {
        if (document.getElementById('kryptos-search-style')) return;
        var s = document.createElement('style');
        s.id = 'kryptos-search-style';
        s.textContent = css;
        (document.head || document.documentElement).appendChild(s);
    }

    injectStyle();
    var observer = new MutationObserver(function() { injectStyle(); });
    observer.observe(document.documentElement, { childList: true, subtree: true });
})();
""".trimIndent()
}
