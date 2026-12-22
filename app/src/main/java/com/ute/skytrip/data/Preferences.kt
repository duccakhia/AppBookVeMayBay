package com.ute.skytrip.data

import android.content.Context
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.skyPreferences by preferencesDataStore(name = "skytrip")

data class UserSettings(
    val flightAlerts: Boolean = true,
    val deals: Boolean = true,
    val reminders: Boolean = true,
    val emailDeals: Boolean = false,
    val savedPromos: Set<String> = emptySet(),
    val readAlerts: Set<String> = emptySet(),
    val demoCards: Set<String> = emptySet(),
    val defaultCard: String? = null,
    val rating: Int = 0,
    val review: String = ""
)

class Preferences(context: Context) {
    private val store = context.skyPreferences
    private val session = longPreferencesKey("account")
    private val values = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val accountId = values.map { it[session] ?: 0L }
    fun settings(owner: Long) = values.map { prefs ->
        UserSettings(
            flightAlerts = prefs[flag(owner, "flight")] ?: true,
            deals = prefs[flag(owner, "deals")] ?: true,
            reminders = prefs[flag(owner, "reminders")] ?: true,
            emailDeals = prefs[flag(owner, "email")] ?: false,
            savedPromos = prefs[set(owner, "promos")].orEmpty(),
            readAlerts = prefs[set(owner, "read")].orEmpty(),
            demoCards = prefs[set(owner, "cards")].orEmpty(),
            defaultCard = prefs[string(owner, "default_card")],
            rating = prefs[string(owner, "rating")]?.toIntOrNull() ?: 0,
            review = prefs[string(owner, "review")].orEmpty()
        )
    }

    suspend fun signIn(id: Long) { store.edit { it[session] = id } }
    suspend fun signOut() { store.edit { it.remove(session) } }

    suspend fun toggle(owner: Long, name: String, enabled: Boolean) {
        store.edit { it[flag(owner, name)] = enabled }
    }

    suspend fun read(owner: Long, ids: Collection<String>) {
        val key = set(owner, "read")
        store.edit { it[key] = it[key].orEmpty() + ids }
    }

    suspend fun savePromo(owner: Long, code: String) {
        val key = set(owner, "promos")
        store.edit { it[key] = it[key].orEmpty() + code }
    }

    suspend fun addCard(owner: Long, card: String) {
        val cards = set(owner, "cards")
        val default = string(owner, "default_card")
        store.edit {
            it[cards] = it[cards].orEmpty() + card
            if (it[default] == null) it[default] = card
        }
    }

    suspend fun removeCard(owner: Long, card: String) {
        val cards = set(owner, "cards")
        val default = string(owner, "default_card")
        store.edit {
            val remaining = it[cards].orEmpty() - card
            it[cards] = remaining
            if (it[default] == card) {
                remaining.sorted().firstOrNull()?.let { first -> it[default] = first } ?: it.remove(default)
            }
        }
    }

    suspend fun defaultCard(owner: Long, card: String) {
        store.edit { if (card in it[set(owner, "cards")].orEmpty()) it[string(owner, "default_card")] = card }
    }

    suspend fun rating(owner: Long, stars: Int, review: String) {
        store.edit {
            it[string(owner, "rating")] = stars.toString()
            it[string(owner, "review")] = review
        }
    }

    private fun flag(owner: Long, name: String) = booleanPreferencesKey("${owner}_$name")
    private fun set(owner: Long, name: String) = stringSetPreferencesKey("${owner}_$name")
    private fun string(owner: Long, name: String) = stringPreferencesKey("${owner}_$name")
}
