package com.kryptos.browser

import android.content.Context
import android.webkit.JavascriptInterface

object KryptosSearch {

    class ModeBridge(private val appContext: Context) {
        @JavascriptInterface
        fun isSearchMode(): Boolean = TabManager.getActiveTab()?.searchMode == true

        @JavascriptInterface
        fun isLightTheme(): Boolean {
            return !appContext.getSharedPreferences("kryptos_prefs", Context.MODE_PRIVATE)
                .getBoolean("dark_mode", false)
        }
    }

    val BRAVE_ORIGINS = setOf(
        "https://search.brave.com",
        "https://www.search.brave.com"
    )

    private const val CUSTOM_CSS = """
/* === Base: Dark theme (default) === */
body.kryptos-search-theme {
  --bg-page: #0c0f12;
  --bg-card: #171a1e;
  --bg-chip: #1e2329;
  --border-card: #272c33;
  --text-main: #eef2f6;
  --text-muted: #9aa3ad;
  --accent: #22b8cf;
  background: var(--bg-page) !important;
  color: var(--text-main) !important;
  font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif !important;
  margin: 0 !important;
  padding: 20px !important;
}

/* === Light theme override === */
body.kryptos-search-theme.kryptos-light {
  --bg-page: #F8F9FA;
  --bg-card: #FFFFFF;
  --bg-chip: #F3F4F6;
  --border-card: #E5E7EB;
  --text-main: #111827;
  --text-muted: #6B7280;
  --accent: #00C853;
}

/* Header */
.kryptos-header {
  margin: 8px 0 20px !important;
  padding: 0 !important;
}

.kryptos-title {
  margin: 0 !important;
  font-size: 21px !important;
  font-weight: 800 !important;
  letter-spacing: 0.4px !important;
  text-transform: uppercase !important;
  color: var(--text-main) !important;
}

.kryptos-title span {
  color: var(--accent) !important;
}

.kryptos-subtitle {
  margin: 6px 0 0 !important;
  font-size: 13px !important;
  color: var(--text-muted) !important;
}

.kryptos-count {
  margin: 16px 0 20px !important;
  font-size: 14px !important;
  color: var(--text-muted) !important;
}

/* Cards — larger spacing for less congestion */
.kryptos-card {
  background: var(--bg-card) !important;
  border: 1px solid var(--border-card) !important;
  border-radius: 16px !important;
  padding: 18px !important;
  margin-bottom: 18px !important;
  display: block !important;
  box-shadow: none !important;
}

.kryptos-card-title {
  margin: 0 0 8px !important;
  font-size: 19px !important;
  line-height: 1.35 !important;
  font-weight: 600 !important;
  color: var(--text-main) !important;
  text-decoration: none !important;
}

.kryptos-card-url {
  margin: 0 0 14px !important;
  font-size: 13px !important;
  color: var(--text-muted) !important;
  word-break: break-all !important;
  font-style: normal !important;
}

.kryptos-card-thumb {
  width: 96px !important;
  height: 72px !important;
  flex-shrink: 0 !important;
  object-fit: cover !important;
  border-radius: 10px !important;
  background: var(--bg-chip) !important;
}

.kryptos-card-snippet {
  margin: 0 !important;
  font-size: 14px !important;
  line-height: 1.6 !important;
  color: var(--text-main) !important;
  opacity: 0.85 !important;
}

/* Tags */
.kryptos-tags {
  display: flex !important;
  flex-wrap: wrap !important;
  gap: 8px !important;
  margin-top: 16px !important;
}

.kryptos-tag {
  background: var(--bg-chip) !important;
  border: 1px solid var(--border-card) !important;
  color: var(--text-main) !important;
  font-size: 12px !important;
  padding: 6px 12px !important;
  border-radius: 999px !important;
  text-decoration: none !important;
  opacity: 0.85 !important;
}

/* Hide Brave-branded logos on search bar (JS injects Kryptos 'K') */
body.kryptos-search-theme img[alt*="Brave" i],
body.kryptos-search-theme img[alt*="brave" i],
body.kryptos-search-theme [class*="brave-logo" i],
body.kryptos-search-theme [class*="braveLogo" i] {
  display: none !important;
}

.kryptos-logo-text {
  display: inline-flex !important;
  align-items: center !important;
  justify-content: center !important;
  font-weight: 800 !important;
  font-size: 22px !important;
  color: var(--accent) !important;
  margin: 0 8px !important;
}

/* Links */
body.kryptos-search-theme a {
  color: var(--accent) !important;
}
body.kryptos-search-theme .kryptos-card a,
body.kryptos-search-theme .kryptos-card-title {
  color: var(--text-main) !important;
}

/* In-page search bar (Brave's own) — background theme match */
body.kryptos-search-theme form input[type="search"],
body.kryptos-search-theme form input[name="q"] {
  background: var(--bg-chip) !important;
  color: var(--text-main) !important;
  border-color: var(--border-card) !important;
}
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

    function applyTheme() {
        if (!document.body) return;
        var isLight = false;
        try { isLight = window.KryptosMode && window.KryptosMode.isLightTheme(); } catch (e) {}
        if (isLight) document.body.classList.add('kryptos-light');
        else document.body.classList.remove('kryptos-light');
        document.body.classList.add('kryptos-search-theme');
    }

    function injectHeader() {
        if (document.querySelector('.kryptos-header')) return;
        var header = document.createElement('div');
        header.className = 'kryptos-header';
        header.innerHTML =
            '<h1 class="kryptos-title">KRYPTOS <span>SEARCH</span></h1>' +
            '<p class="kryptos-subtitle">Privacy-First Search Engine</p>';

        var anchor = document.querySelector('[data-type="web"]') ||
                     document.querySelector('.snippet') ||
                     document.querySelector('#results');
        if (anchor && anchor.parentNode) {
            anchor.parentNode.insertBefore(header, anchor);
        } else if (document.body) {
            document.body.insertBefore(header, document.body.firstChild);
        }
    }

    function decorateCount() {
        if (document.querySelector('.kryptos-count')) return;
        var nodes = document.querySelectorAll('div, p, span');
        for (var i = 0; i < nodes.length; i++) {
            var n = nodes[i];
            if (n.children.length > 0) continue;
            var txt = (n.textContent || '').trim();
            if (/^about\s+[\d,]+\s+results?$/i.test(txt)) {
                n.classList.add('kryptos-count');
                return;
            }
        }
    }

    function decorateCards() {
        var cards = document.querySelectorAll('[data-type="web"]');
        if (cards.length === 0) cards = document.querySelectorAll('.snippet');

        cards.forEach(function(card) {
            if (card.classList.contains('kryptos-card')) return;
            if (!card.querySelector('a, h2, h3')) return;

            card.classList.add('kryptos-card');

            var title = card.querySelector('h2, h3, [class*="title"]');
            if (title && !title.classList.contains('kryptos-card-title')) title.classList.add('kryptos-card-title');

            var url = card.querySelector('cite, [class*="url"]');
            if (url && !url.classList.contains('kryptos-card-url')) url.classList.add('kryptos-card-url');

            var snippet = card.querySelector('[class*="description"], p');
            if (snippet && !snippet.classList.contains('kryptos-card-snippet')) snippet.classList.add('kryptos-card-snippet');

            var thumb = card.querySelector('img');
            if (thumb && !thumb.classList.contains('kryptos-card-thumb')) thumb.classList.add('kryptos-card-thumb');

            var tags = card.querySelectorAll('[class*="tag"], [class*="chip"], [class*="pill"]');
            tags.forEach(function(t) {
                if (!t.classList.contains('kryptos-tag') && t.children.length <= 1) t.classList.add('kryptos-tag');
            });
        });
    }

    function replaceBraveLogos() {
        var selectors = [
            'img[alt*="Brave" i]',
            'img[alt*="brave" i]',
            '[class*="brave-logo" i]',
            '[class*="braveLogo" i]',
            '[aria-label*="Brave" i]',
            '[data-testid*="brave-logo" i]'
        ];
        selectors.forEach(function(sel) {
            try {
                document.querySelectorAll(sel).forEach(function(el) {
                    if (el.dataset.kryptosReplaced) return;
                    if (el.closest && el.closest('.kryptos-card')) return;
                    el.dataset.kryptosReplaced = '1';
                    el.style.setProperty('display', 'none', 'important');
                    var k = document.createElement('span');
                    k.className = 'kryptos-logo-text';
                    k.textContent = 'K';
                    if (el.parentNode) el.parentNode.insertBefore(k, el);
                });
            } catch (e) {}
        });
    }

    var running = false, pending = false;

    function apply() {
        if (running) { pending = true; return; }
        running = true;
        try {
            injectStyle();
            if (document.body) {
                applyTheme();
                injectHeader();
                decorateCount();
                decorateCards();
                replaceBraveLogos();
            }
        } catch (e) {}
        running = false;
        if (pending) { pending = false; setTimeout(apply, 30); }
    }

    apply();
    document.addEventListener('DOMContentLoaded', apply);

    var observer = new MutationObserver(apply);
    observer.observe(document.documentElement, { childList: true, subtree: true });
})();
""".trimIndent()
}s
