    fun recordVisit(domain: String, title: String, url: String, activeDurationSec: Long) {
        // 1. Ignore short/accidental visits
        if (activeDurationSec < 5) return 

        // 2. Ignore internal pages
        if (domain.isEmpty() || domain == "about" || url.startsWith("about:") || url.startsWith("kryptos://")) return
        
        // 3. Ignore search engines completely (NEW FIX)
        val searchDomains = setOf("google.com", "bing.com", "duckduckgo.com", "search.brave.com", "yahoo.com", "ecosia.org")
        if (searchDomains.any { domain.contains(it) }) return

        val lowerUrl = url.lowercase()
        val isSearch = lowerUrl.contains("?q=") || lowerUrl.contains("&q=") || lowerUrl.contains("/search?") || lowerUrl.contains("?p=")
        if (isSearch) return

        val db = this.writableDatabase
        val cursor = db.rawQuery("SELECT * FROM smart_dials WHERE domain=?", arrayOf(domain))
        
        val now = System.currentTimeMillis()
        val todayStart = now - (now % (24 * 60 * 60 * 1000))

        if (cursor.moveToFirst()) {
            val currentCount = cursor.getInt(cursor.getColumnIndexOrThrow("visit_count"))
            val currentDays = cursor.getInt(cursor.getColumnIndexOrThrow("days_visited"))
            val lastVisitTime = cursor.getLong(cursor.getColumnIndexOrThrow("last_visit_timestamp"))
            val totalDuration = cursor.getLong(cursor.getColumnIndexOrThrow("total_duration_sec"))
            
            val lastVisitDay = lastVisitTime - (lastVisitTime % (24 * 60 * 60 * 1000))
            val newDaysCount = if (todayStart > lastVisitDay) currentDays + 1 else currentDays

            val values = ContentValues().apply {
                put("visit_count", currentCount + 1)
                put("days_visited", newDaysCount)
                put("last_visit_timestamp", now)
                put("total_duration_sec", totalDuration + activeDurationSec)
                put("title", title)
                put("url", url)
            }
            db.update("smart_dials", values, "domain=?", arrayOf(domain))
        } else {
            val values = ContentValues().apply {
                put("domain", domain)
                put("title", title)
                put("url", url)
                put("visit_count", 1)
                put("days_visited", 1)
                put("last_visit_timestamp", now)
                put("first_visit_date", now)
                put("total_duration_sec", activeDurationSec)
                put("score", 0.0)
            }
            db.insert("smart_dials", null, values)
        }
        cursor.close()
        
        updateAllScoresAndLimit(db)
        db.close()
    }
