package com.renea.arete_social.gui.tamagotchi

import android.content.Context
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import java.security.MessageDigest
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

internal fun currentRoutineTime(): MichiRoutineTime? = runCatching {
    MichiRoutineTime.at(System.currentTimeMillis(), ZoneId.systemDefault())
}.getOrNull()

/** Only local own-pet habits. No owner location, device activity or network data. */
internal class MichiRoutineStore(context: Context, private val pet: PetEntity) {
    private val prefs = context.applicationContext.getSharedPreferences("michi_routine_v1", Context.MODE_PRIVATE)
    private val key = clavePara(pet.ownerId, pet.personajeId, pet.birthMillis)
    private fun validZone(value: String) = value.length in 1..100 && runCatching { ZoneId.of(value) }.isSuccess
    fun read(): MichiRoutineState {
        if (MichiBloqueo.bloqueado(pet.ownerId)) return MichiRoutineState(enabled = false, learning = false)
        return try {
        val json = JSONObject(MichiStoragePolicy.checked(prefs.getString(key, null), MichiStoragePolicy.ROUTINE_CHARS) ?: "{}")
        val overrides = json.optJSONObject("overrides") ?: JSONObject()
        val samples = json.optJSONArray("samples") ?: JSONArray()
        val receipts = json.optJSONArray("receipts") ?: JSONArray()
        MichiRoutineState(enabled = json.optBoolean("enabled", true), learning = json.optBoolean("learning", true),
            overrides = MichiPeriod.entries.mapNotNull { p -> MichiRoutineGoal.entries.firstOrNull { it.name == overrides.optString(p.name) }?.let { p to it } }.toMap(),
            samples = (maxOf(0, samples.length() - MichiRoutineState.MAX_SAMPLES) until samples.length()).mapNotNull { i ->
                val item = samples.optJSONObject(i) ?: return@mapNotNull null
                val period = MichiPeriod.entries.firstOrNull { it.name == item.optString("period") } ?: return@mapNotNull null
                val goal = MichiRoutineGoal.entries.firstOrNull { it.name == item.optString("goal") && it.target != null } ?: return@mapNotNull null
                val day = item.optLong("day", Long.MIN_VALUE)
                val zone = item.optString("zone")
                if (day !in -365_000_000_000L..365_000_000_000L || !validZone(zone)) null else MichiHabitSample(period, goal, day, zone)
            }.distinct(),
            receipts = (maxOf(0, receipts.length() - MichiRoutineState.MAX_RECEIPTS) until receipts.length()).map { receipts.optString(it) }.filter { it.isNotBlank() && it.length <= 80 }.distinct(),
            lastRecord = json.optLong("lastRecord", 0).coerceAtLeast(0), lastSeen = json.optLong("lastSeen", 0).coerceAtLeast(0),
            lastZone = json.optString("lastZone").takeIf(::validZone).orEmpty())
        } catch (_: Exception) { MichiRoutineState(enabled = false, learning = false) }
    }
    fun write(state: MichiRoutineState) {
        if (MichiBloqueo.bloqueado(pet.ownerId)) return
        val overrides = JSONObject(); state.overrides.forEach { (period, goal) -> overrides.put(period.name, goal.name) }
        val samples = JSONArray(); state.samples.forEach { sample -> samples.put(JSONObject().put("period", sample.period.name).put("goal", sample.goal.name).put("day", sample.day).put("zone", sample.zone)) }
        val receipts = JSONArray(); state.receipts.forEach { receipts.put(it) }
        prefs.edit().putString(key, JSONObject().put("enabled", state.enabled).put("learning", state.learning)
            .put("overrides", overrides).put("samples", samples).put("receipts", receipts)
            .put("lastRecord", state.lastRecord).put("lastSeen", state.lastSeen).put("lastZone", state.lastZone).toString()).apply()
    }
    fun checkpointOnExit() { val state = read(); if (state.enabled) write(state.checkpoint(currentRoutineTime())) }

    companion object {
        fun clavePara(ownerId: String, personajeId: String, birthMillis: Long): String =
            MessageDigest.getInstance("SHA-256").digest(
                "${ownerId.length}:$ownerId:${personajeId.length}:$personajeId:$birthMillis".toByteArray(Charsets.UTF_8)
            ).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
