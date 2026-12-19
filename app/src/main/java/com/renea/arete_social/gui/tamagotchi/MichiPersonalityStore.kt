package com.renea.arete_social.gui.tamagotchi

import android.content.Context
import com.renea.arete_social.feature.personajes.model.Temperamento
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.logic.tieneRasgo
import com.renea.arete_social.feature.tamagotchi.model.*
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray

internal fun PetEntity.brainStyle(): MichiStyle = (when (temperamento) {
    Temperamento.ENERGETICO -> MichiStyles.energetic
    Temperamento.TRANQUILO -> MichiStyles.quiet
    Temperamento.CURIOSO -> MichiStyles.curious
    Temperamento.SOCIABLE -> MichiStyles.social
    Temperamento.GLOTON -> MichiStyles.foodie
    Temperamento.ARTISTA -> MichiStyles.artist
}).copy(nocturnal = tieneRasgo(RasgoPet.NOCTAMBULA))

internal data class MichiPersonalitySettings(val autonomy: Boolean = true,
    val learning: Boolean = true, val thoughts: MichiThoughtFrequency = MichiThoughtFrequency.NORMAL,
    val preferences: MichiPreferences = MichiPreferences(), val initiative: Boolean = false,
    val suggestions: Boolean = false)

/** Private on-device storage, separated by owner, character and birth. No public profile fields. */
internal class MichiPersonalityStore(context: Context, private val pet: PetEntity) {
    private val prefs = context.applicationContext.getSharedPreferences("michi_personality_v1", Context.MODE_PRIVATE)
    private val key = clavePara(pet.ownerId, pet.personajeId, pet.birthMillis)
    fun read(): MichiPersonalitySettings {
        if (MichiBloqueo.bloqueado(pet.ownerId)) return MichiPersonalitySettings(autonomy = false, learning = false, thoughts = MichiThoughtFrequency.OFF)
        return try {
        val json = JSONObject(MichiStoragePolicy.checked(prefs.getString(key, null), MichiStoragePolicy.PERSONALITY_CHARS) ?: "{}")
        val values = json.optJSONObject("preferences") ?: JSONObject()
        val entries = MichiObject.entries.mapNotNull { kind ->
            val item = values.optJSONObject(kind.name) ?: return@mapNotNull null
            val count = item.optInt("count", 0)
            val time = item.optLong("time", -1)
            if (count in 1..MichiPreferences.MAX_COUNT && time >= 0) kind to MichiPreference(count, time) else null
        }.toMap()
        val ids = json.optJSONArray("receipts") ?: JSONArray()
        val receipts = (maxOf(0, ids.length() - MichiPreferences.MAX_RECEIPTS) until ids.length())
            .map { ids.optString(it) }.filter { it.isNotBlank() && it.length <= 80 }.distinct()
        MichiPersonalitySettings(json.optBoolean("autonomy", true), json.optBoolean("learning", true),
            MichiThoughtFrequency.entries.firstOrNull { it.name == json.optString("thoughts") } ?: MichiThoughtFrequency.NORMAL,
            MichiPreferences(entries, receipts), json.optBoolean("initiative", false), json.optBoolean("suggestions", false))
        } catch (_: Exception) { MichiPersonalitySettings(autonomy = false, learning = false, thoughts = MichiThoughtFrequency.OFF) }
    }

    fun write(state: MichiPersonalitySettings) {
        if (MichiBloqueo.bloqueado(pet.ownerId)) return
        val values = JSONObject()
        state.preferences.entries.forEach { (kind, pref) ->
            values.put(kind.name, JSONObject().put("count", pref.count).put("time", pref.observedAt))
        }
        val ids = JSONArray(); state.preferences.recentReceipts.forEach { ids.put(it) }
        prefs.edit().putString(key, JSONObject().put("autonomy", state.autonomy).put("learning", state.learning)
            .put("suggestions", state.suggestions).put("initiative", state.initiative).put("thoughts", state.thoughts.name).put("preferences", values).put("receipts", ids).toString()).apply()
    }

    companion object {
        fun clavePara(ownerId: String, personajeId: String, birthMillis: Long): String =
            MessageDigest.getInstance("SHA-256").digest(
                "${ownerId.length}:$ownerId:${personajeId.length}:$personajeId:$birthMillis".toByteArray(Charsets.UTF_8)
            ).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}

internal fun HabitatCareKind.preferenceObject(): MichiObject? = when (this) {
    HabitatCareKind.FEED, HabitatCareKind.SOLAR -> MichiObject.BOWL
    HabitatCareKind.DRINK -> MichiObject.FOUNTAIN
    HabitatCareKind.PLAY -> MichiObject.SCRATCH
    HabitatCareKind.CLEAN -> MichiObject.TERMINAL
    HabitatCareKind.SLEEP -> MichiObject.BED
    HabitatCareKind.WAKE, HabitatCareKind.HEAL -> null
}
