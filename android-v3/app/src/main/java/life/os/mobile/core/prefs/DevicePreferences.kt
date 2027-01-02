package life.os.mobile.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

private val Context.deviceStore by preferencesDataStore("life_os_v3_device")

data class DevicePrefs(
    val reducedMotion: Boolean = false,
    val glassLevel: Int = 2,
    val accentOverride: String = "",
    val pinnedRoutes: List<String> = emptyList(),
    val recentRoutes: List<String> = emptyList(),
    val hiddenTodayCards: List<String> = emptyList(),
    val lastOutboxCheckAt: Long = 0,
    val jarvisPreview: Boolean = false,
    val lastAccountId: String = "",
    val jarvisSpeakReplies: Boolean = false,
    val jarvisSpeechRate: Float = 1f,
)

@Singleton
class DevicePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val flow: Flow<DevicePrefs> = context.deviceStore.data.map { prefs ->
        DevicePrefs(
            reducedMotion = prefs[REDUCED_MOTION] ?: false,
            glassLevel = (prefs[GLASS_LEVEL] ?: 2).coerceIn(0, 2),
            accentOverride = prefs[ACCENT] ?: "",
            pinnedRoutes = decode(prefs[PINNED]),
            recentRoutes = decode(prefs[RECENT]),
            hiddenTodayCards = decode(prefs[HIDDEN_TODAY]),
            lastOutboxCheckAt = prefs[OUTBOX_CHECK] ?: 0L,
            jarvisPreview = prefs[JARVIS_PREVIEW] ?: false,
            lastAccountId = prefs[LAST_ACCOUNT].orEmpty(),
            jarvisSpeakReplies = prefs[JARVIS_SPEAK] ?: false,
            jarvisSpeechRate = (prefs[JARVIS_SPEECH_RATE] ?: 1f).coerceIn(0.7f, 1.6f),
        )
    }

    suspend fun setReducedMotion(value: Boolean) = context.deviceStore.edit { it[REDUCED_MOTION] = value }
    suspend fun setGlassLevel(value: Int) = context.deviceStore.edit { it[GLASS_LEVEL] = value.coerceIn(0, 2) }
    suspend fun setAccentOverride(value: String) = context.deviceStore.edit { it[ACCENT] = value }

    suspend fun togglePin(route: String) = context.deviceStore.edit { prefs ->
        val current = decode(prefs[PINNED]).toMutableList()
        if (!current.remove(route)) current.add(0, route)
        prefs[PINNED] = encode(current.take(8))
    }

    suspend fun rememberRoute(route: String) = context.deviceStore.edit { prefs ->
        val current = decode(prefs[RECENT]).toMutableList()
        current.remove(route)
        current.add(0, route)
        prefs[RECENT] = encode(current.take(8))
    }

    suspend fun toggleTodayCard(card: String) = context.deviceStore.edit { prefs ->
        val current = decode(prefs[HIDDEN_TODAY]).toMutableList()
        if (!current.remove(card)) current.add(card)
        prefs[HIDDEN_TODAY] = encode(current)
    }

    suspend fun markOutboxChecked(at: Long) = context.deviceStore.edit { it[OUTBOX_CHECK] = at }
    suspend fun setJarvisPreview(value: Boolean) = context.deviceStore.edit { it[JARVIS_PREVIEW] = value }
    suspend fun setJarvisSpeakReplies(value: Boolean) = context.deviceStore.edit { it[JARVIS_SPEAK] = value }
    suspend fun setJarvisSpeechRate(value: Float) = context.deviceStore.edit { it[JARVIS_SPEECH_RATE] = value.coerceIn(0.7f, 1.6f) }

    suspend fun setLastAccount(id: String) = context.deviceStore.edit { it[LAST_ACCOUNT] = id }

    private fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList { for (i in 0 until array.length()) add(array.getString(i)) }
        }.getOrDefault(emptyList())
    }

    private fun encode(values: List<String>): String = JSONArray(values).toString()

    companion object {
        private val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        private val GLASS_LEVEL = intPreferencesKey("glass_level")
        private val ACCENT = stringPreferencesKey("accent_override")
        private val PINNED = stringPreferencesKey("pinned_routes")
        private val RECENT = stringPreferencesKey("recent_routes")
        private val HIDDEN_TODAY = stringPreferencesKey("hidden_today_cards")
        private val OUTBOX_CHECK = androidx.datastore.preferences.core.longPreferencesKey("outbox_check_at")
        private val LAST_ACCOUNT = stringPreferencesKey("last_account")
        private val JARVIS_PREVIEW = booleanPreferencesKey("jarvis_preview")
        private val JARVIS_SPEAK = booleanPreferencesKey("jarvis_speak_replies")
        private val JARVIS_SPEECH_RATE = floatPreferencesKey("jarvis_speech_rate")
    }
}
