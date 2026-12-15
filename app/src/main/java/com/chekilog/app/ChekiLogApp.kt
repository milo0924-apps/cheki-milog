package com.chekilog.app

import android.app.Application
import com.chekilog.app.data.AppPreferences
import com.chekilog.app.data.CategoryEntity
import com.chekilog.app.data.ChekiDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ChekiLogApp : Application() {
    val database: ChekiDatabase by lazy { ChekiDatabase.getInstance(this) }
    val preferences: AppPreferences by lazy { AppPreferences(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            val dao = database.dao()
            if (dao.getAllCategories().isEmpty()) {
                dao.insertCategory(CategoryEntity(name = "拍立得", defaultUnitPrice = 0, sortOrder = 0))
                dao.insertCategory(CategoryEntity(name = "自拍", defaultUnitPrice = 0, sortOrder = 1))
            }
            if (!preferences.isV11EventCleanupDone()) {
                dao.getAllEvents()
                    .filter { it.name.contains("K團主催") }
                    .forEach { ev ->
                        dao.clearEventFromRecords(ev.id)
                        dao.deleteEvent(ev)
                    }
                preferences.markV11EventCleanupDone()
            }
        }
    }
}
