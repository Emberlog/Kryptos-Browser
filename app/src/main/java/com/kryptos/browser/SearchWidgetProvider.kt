package com.kryptos.browser

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class SearchWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_search)
            
            // 1. Main Search Bar Click
            val searchIntent = Intent(context, MainActivity::class.java).apply {
                action = "ACTION_OPEN_SEARCH"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val searchPending = PendingIntent.getActivity(context, 0, searchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_search_container, searchPending)

            // 2. Mic Button Click (Starts Voice Search)
            val micIntent = Intent(context, MainActivity::class.java).apply {
                action = "ACTION_VOICE_SEARCH"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val micPending = PendingIntent.getActivity(context, 2, micIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_mic_btn, micPending)

            // 3. Incognito Button Click (Opens Incognito Tab)
            val incogIntent = Intent(context, MainActivity::class.java).apply {
                action = "ACTION_OPEN_INCOGNITO"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val incogPending = PendingIntent.getActivity(context, 3, incogIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_incognito_btn, incogPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
