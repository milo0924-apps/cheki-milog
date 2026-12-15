package com.chekilog.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OshiColorOption(
    val key: String,
    val label: String,
    val primaryColor: Color,
    val aliasClassName: String
) {
    PINK("pink", "櫻花粉", Color(0xFFEC4899), "com.chekilog.app.icon.IconPink"),
    RED("red", "應援紅", Color(0xFFEF4444), "com.chekilog.app.icon.IconRed"),
    LIGHT_BLUE("lightblue", "天空藍", Color(0xFF0EA5E9), "com.chekilog.app.icon.IconLightBlue"),
    BLUE("blue", "皇家藍", Color(0xFF2563EB), "com.chekilog.app.icon.IconBlue"),
    PURPLE("purple", "薰衣草紫", Color(0xFF8B5CF6), "com.chekilog.app.icon.IconPurple"),
    GREEN("green", "應援綠", Color(0xFF10B981), "com.chekilog.app.icon.IconGreen"),
    YELLOW("yellow", "檸檬黃", Color(0xFFEAB308), "com.chekilog.app.icon.IconYellow"),
    WHITE("white", "純淨白", Color(0xFF475569), "com.chekilog.app.icon.IconWhite"),
    BLACK("black", "暗夜黑", Color(0xFF18181B), "com.chekilog.app.icon.IconBlack");

    companion object {
        fun fromKey(key: String?): OshiColorOption =
            entries.find { it.key == key } ?: PINK
    }
}

enum class MemberViewMode(val key: String, val label: String) {
    SMALL_GRID("small_grid", "小圖示"),
    MEDIUM_GRID("medium_grid", "中圖示"),
    DETAILED("detailed", "詳細資料");

    companion object {
        fun fromKey(key: String?): MemberViewMode =
            entries.find { it.key == key } ?: MEDIUM_GRID
    }
}

enum class MemberSortMode(val key: String, val label: String) {
    CHEKI_DESC("cheki_desc", "Cheki 數由多至少"),
    LAST_MET_DESC("last_met_desc", "最近見面日子"),
    MEET_DAYS_DESC("meet_days_desc", "見面日數量"),
    MANUAL("manual", "手動自訂順序");

    companion object {
        fun fromKey(key: String?): MemberSortMode =
            entries.find { it.key == key } ?: CHEKI_DESC
    }
}

data class UserSettings(
    val themeColor: OshiColorOption = OshiColorOption.PINK,
    val appIconColor: OshiColorOption = OshiColorOption.PINK,
    val themeMode: Int = 0, // 0=System, 1=Light, 2=Dark
    val currencySymbol: String = "HK$",
    val defaultChekiPrice: Int = 70,
    val defaultMonthlyBudget: Int = 3000,
    val mergeSamePerson: Boolean = true,
    val memberViewMode: MemberViewMode = MemberViewMode.MEDIUM_GRID,
    val memberSortMode: MemberSortMode = MemberSortMode.CHEKI_DESC,
    val pinFavoritesFirst: Boolean = true,
    val autoSyncEnabled: Boolean = true,
    val lastSyncedAt: Long = 0L,
    val localUpdatedAt: Long = 0L
)

class AppPreferences(private val context: Context) {
    private val prefs = context.getSharedPreferences("chekilog_prefs", Context.MODE_PRIVATE)

    init {
        // One-time v1.1 default upgrade to HK$ & HK$70
        if (!prefs.getBoolean("migrated_v1_1_hkd70", false)) {
            prefs.edit()
                .putString("currency_symbol", "HK$")
                .putInt("default_cheki_price", 70)
                .putBoolean("migrated_v1_1_hkd70", true)
                .apply()
        }
    }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private fun load(): UserSettings {
        return UserSettings(
            themeColor = OshiColorOption.fromKey(prefs.getString("theme_color", "pink")),
            appIconColor = OshiColorOption.fromKey(prefs.getString("app_icon_color", "pink")),
            themeMode = prefs.getInt("theme_mode", 0),
            currencySymbol = prefs.getString("currency_symbol", "HK$") ?: "HK$",
            defaultChekiPrice = prefs.getInt("default_cheki_price", 70),
            defaultMonthlyBudget = prefs.getInt("default_monthly_budget", 3000),
            mergeSamePerson = prefs.getBoolean("merge_same_person", true),
            memberViewMode = MemberViewMode.fromKey(prefs.getString("member_view_mode", "medium_grid")),
            memberSortMode = MemberSortMode.fromKey(prefs.getString("member_sort_mode", "cheki_desc")),
            pinFavoritesFirst = prefs.getBoolean("pin_favorites_first", true),
            autoSyncEnabled = prefs.getBoolean("auto_sync_enabled", true),
            lastSyncedAt = prefs.getLong("last_synced_at", 0L),
            localUpdatedAt = prefs.getLong("local_updated_at", 0L)
        )
    }

    fun setThemeColor(option: OshiColorOption) {
        prefs.edit().putString("theme_color", option.key).apply()
        _settings.value = _settings.value.copy(themeColor = option)
    }

    fun setThemeMode(mode: Int) {
        prefs.edit().putInt("theme_mode", mode).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setCurrencySymbol(symbol: String) {
        prefs.edit().putString("currency_symbol", symbol).apply()
        _settings.value = _settings.value.copy(currencySymbol = symbol)
    }

    fun setDefaultChekiPrice(price: Int) {
        val safe = price.coerceAtLeast(0)
        prefs.edit().putInt("default_cheki_price", safe).apply()
        _settings.value = _settings.value.copy(defaultChekiPrice = safe)
    }

    fun setMemberViewMode(mode: MemberViewMode) {
        prefs.edit().putString("member_view_mode", mode.key).apply()
        _settings.value = _settings.value.copy(memberViewMode = mode)
    }

    fun setMemberSortMode(mode: MemberSortMode) {
        prefs.edit().putString("member_sort_mode", mode.key).apply()
        _settings.value = _settings.value.copy(memberSortMode = mode)
    }

    fun setPinFavoritesFirst(pin: Boolean) {
        prefs.edit().putBoolean("pin_favorites_first", pin).apply()
        _settings.value = _settings.value.copy(pinFavoritesFirst = pin)
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("auto_sync_enabled", enabled).apply()
        _settings.value = _settings.value.copy(autoSyncEnabled = enabled)
    }

    fun setSyncTimestamps(lastSyncedAt: Long? = null, localUpdatedAt: Long? = null) {
        val editor = prefs.edit()
        var next = _settings.value
        if (lastSyncedAt != null) {
            editor.putLong("last_synced_at", lastSyncedAt)
            next = next.copy(lastSyncedAt = lastSyncedAt)
        }
        if (localUpdatedAt != null) {
            editor.putLong("local_updated_at", localUpdatedAt)
            next = next.copy(localUpdatedAt = localUpdatedAt)
        }
        editor.apply()
        _settings.value = next
    }

    fun isV11EventCleanupDone(): Boolean = prefs.getBoolean("v1_1_event_cleanup_done", false)

    fun markV11EventCleanupDone() {
        prefs.edit().putBoolean("v1_1_event_cleanup_done", true).apply()
    }

    fun setDefaultMonthlyBudget(amount: Int) {
        prefs.edit().putInt("default_monthly_budget", amount.coerceAtLeast(0)).apply()
        _settings.value = _settings.value.copy(defaultMonthlyBudget = amount.coerceAtLeast(0))
    }

    fun setMergeSamePerson(enabled: Boolean) {
        prefs.edit().putBoolean("merge_same_person", enabled).apply()
        _settings.value = _settings.value.copy(mergeSamePerson = enabled)
    }

    fun setAppIcon(option: OshiColorOption) {
        val pm = context.packageManager
        // Enable target first so launcher never sees 0 enabled launcher activities
        pm.setComponentEnabledSetting(
            ComponentName(context.packageName, option.aliasClassName),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        OshiColorOption.entries.forEach { other ->
            if (other != option) {
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, other.aliasClassName),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
        prefs.edit().putString("app_icon_color", option.key).apply()
        _settings.value = _settings.value.copy(appIconColor = option)
    }
}
