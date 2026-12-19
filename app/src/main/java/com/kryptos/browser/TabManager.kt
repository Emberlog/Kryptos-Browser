package com.kryptos.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import android.os.Bundle

object TabManager {
    val tabsList = mutableListOf<Tab>()
    var activeTabId: String? = null

    fun addNewTab(url: String, title: String, isIncognito: Boolean = false): Tab {
        val newTab = Tab(
            id = "${System.currentTimeMillis()}_${(100..999).random()}",
            title = title,
            url = url,
            isActive = false,
            isIncognito = isIncognito
        )
        tabsList.add(newTab)
        activeTabId = newTab.id
        return newTab
    }

    fun removeTab(tab: Tab) {
        tabsList.remove(tab)
        if (tabsList.isEmpty()) {
            addNewTab("kryptos://home", "Home", false)
        } else if (activeTabId == tab.id) {
            activeTabId = tabsList.last().id
        }
    }

    fun hasIncognitoTabs(): Boolean = tabsList.any { it.isIncognito }

    fun clearIncognitoTabs() {
        tabsList.removeAll { it.isIncognito }
        if (tabsList.isEmpty()) {
            addNewTab("kryptos://home", "Home", false)
        } else if (tabsList.none { it.id == activeTabId }) {
            activeTabId = tabsList.last().id
        }
    }

    fun resetAllTabs() {
        tabsList.clear()
        activeTabId = null
        addNewTab("kryptos://home", "Home", false)
    }

    fun getActiveTab(): Tab? = tabsList.find { it.id == activeTabId }

    fun setActiveTab(tabId: String) { activeTabId = tabId }

    fun updateActiveTabTitle(title: String, url: String) {
        val active = getActiveTab()
        active?.title = if (title.isEmpty()) "New Tab" else title
        active?.url = url
    }

    // Save Normal Tabs to SharedPreferences
    fun saveTabsToPrefs(context: Context) {
        try {
            val jsonArray = JSONArray()
            val normalTabs = tabsList.filter { !it.isIncognito }
            for (tab in normalTabs) {
                val obj = JSONObject()
                obj.put("id", tab.id)
                obj.put("title", tab.title)
                obj.put("url", tab.url)
                obj.put("searchMode", tab.searchMode)
                if (tab.lockedQuery != null) obj.put("lockedQuery", tab.lockedQuery) else obj.put("lockedQuery", JSONObject.NULL)
                val urlsArr = JSONArray()
                tab.kryptosSearchUrls.forEach { urlsArr.put(it) }
                obj.put("kryptosSearchUrls", urlsArr)
                jsonArray.put(obj)
            }
            context.getSharedPreferences("kryptos_prefs", Context.MODE_PRIVATE)
                .edit().putString("saved_tabs", jsonArray.toString()).apply()
        } catch (e: Exception) { e.printStackTrace() }
    }

    // Load Normal Tabs from SharedPreferences
    fun loadTabsFromPrefs(context: Context) {
        try {
            val prefs = context.getSharedPreferences("kryptos_prefs", Context.MODE_PRIVATE)
            val jsonString = prefs.getString("saved_tabs", null) ?: return
            val jsonArray = JSONArray(jsonString)
            if (jsonArray.length() > 0) {
                tabsList.clear()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val urlsArr = obj.optJSONArray("kryptosSearchUrls")
                    val urlsSet = mutableSetOf<String>()
                    if (urlsArr != null) {
                        for (j in 0 until urlsArr.length()) urlsSet.add(urlsArr.getString(j))
                    }
                    val tab = Tab(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        url = obj.getString("url"),
                        isIncognito = false,
                        searchMode = obj.optBoolean("searchMode", false),
                        lockedQuery = if (obj.isNull("lockedQuery")) null else obj.optString("lockedQuery", null),
                        kryptosSearchUrls = urlsSet
                    )
                    tabsList.add(tab)
                }
                activeTabId = tabsList.last().id
            }
        } catch (e: Exception) { e.printStackTrace() }
    }
}

data class Tab(
    val id: String,
    var title: String,
    var url: String,
    var isActive: Boolean = false,
    var isIncognito: Boolean = false,
    var webViewState: Bundle? = null,
    var searchMode: Boolean = false,
    var lockedQuery: String? = null,
    var kryptosSearchUrls: MutableSet<String> = mutableSetOf()
)
