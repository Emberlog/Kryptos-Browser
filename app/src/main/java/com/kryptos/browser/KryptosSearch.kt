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

    private const val CUSTOM_CSS = """
:root {
  --bg-page: #0c0f12;
  --bg-card: #171a1e;
  --bg-chip: #1e2329;
  --border-card: #272c33;
  --text-main: #eef2f6;
  --text-muted: #9aa3ad;
  --accent: #22b8cf;
}

body.kryptos-search-theme {
  background: var(--bg-page) !important;
  color: var(--text-main) !important;
  font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif !important;
  margin: 0 !important;
  padding: 16px !important;
}

.kryptos-header {
  margin: 8px 0 14px !important;
  padding: 0 !important;
}

.kryptos-title {
  margin: 0 !important;
  font-size: 20px !important;
  font-weight: 800 !important;
  letter-spacing: 0.4px !important;
  text-transform: uppercase !important;
  color: var(--text-main) !important;
}

.kryptos-title span {
  color: var(--accent) !important;
}

.kryptos-subtitle {
  margin: 4px 0 0 !important;
  font-size: 13px !important;
  color: var(--text-muted) !important;
}

.kryptos-count {
  margin: 12px 0 16px !important;
  font-size: 14px !important;
  color: var(--text-muted) !important;
}

.kryptos-card {
  background: var(--bg-card) !important;
  border: 1px solid var(--border-card) !important;
  border-radius: 16px !important;
  padding: 16px !important;
  margin-bottom: 14px !important;
  display: block !important;
  box-shadow: none !important;
}

.kryptos-card-title {
  margin: 0 0 6px !important;
  font-size: 18px !important;
  line-height: 1.3 !important;
  font-weight: 600 !important;
  color: var(--text-main) !important;
  text-decoration: none !important;
}

.kryptos-card-url {
  margin: 0 0 12px !important;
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
  line-height: 1.5 !important;
  color: #d6dde3 !important;
}

.kryptos-tags {
  display: flex !important;
  flex-wrap: wrap !important;
  gap: 8px !important;
  margin-top: 14px !important;
}

.kryptos-tag {
  background: var(--bg-chip) !important;
  border: 1px solid #303741 !important;
  color: #cfd6dd !important;
  font-size: 12px !important;
  padding: 6px 12px !important;
  border-radius: 999px !important;
  text-decoration: none !important;
}

/* Hide Brave-branded chrome that conflicts with custom header */
body.kryptos-search-theme header,
body.kryptos-search-theme [role="banner"] {
  background: var(--bg-page) !important;
  border-color: var(--border-card) !important;
  color: var(--text-main) !important;
}

/* Links — accent color */
body.kryptos-search-theme a {
  color: var(--accent) !important;
}
body.kryptos-search-theme .kryptos-card a,
body.kryptos-search-theme .kryptos-card-title {
  color: var(--text-main) !important;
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

    function addBodyClass() {
        if (document.body && !document.body.classList.contains('kryptos-search-theme')) {
            document.body.classList.add('kryptos-search-theme');
        }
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
            // Must have meaningful content
            if (!card.querySelector('a, h2, h3')) return;

            card.classList.add('kryptos-card');

            var title = card.querySelector('h2, h3, [class*="title"]');
            if (title && !title.classList.contains('kryptos-card-title')) {
                title.classList.add('kryptos-card-title');
            }

            var url = card.querySelector('cite, [class*="url"]');
            if (url && !url.classList.contains('kryptos-card-url')) {
                url.classList.add('kryptos-card-url');
            }

            var snippet = card.querySelector('[class*="description"], p');
            if (snippet && !snippet.classList.contains('kryptos-card-snippet')) {
                snippet.classList.add('kryptos-card-snippet');
            }

            var thumb = card.querySelector('img');
            if (thumb && !thumb.classList.contains('kryptos-card-thumb')) {
                thumb.classList.add('kryptos-card-thumb');
            }

            // Tags inside card
            var tags = card.querySelectorAll('[class*="tag"], [class*="chip"], [class*="pill"]');
            tags.forEach(function(t) {
                if (!t.classList.contains('kryptos-tag') && t.children.length <= 1) {
                    t.classList.add('kryptos-tag');
                }
            });
        });
    }

    var running = false;
    var pending = false;

    function apply() {
        if (running) { pending = true; return; }
        running = true;
        try {
            injectStyle();
            addBodyClass();
            if (document.body) {
                injectHeader();
                decorateCount();
                decorateCards();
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
}
