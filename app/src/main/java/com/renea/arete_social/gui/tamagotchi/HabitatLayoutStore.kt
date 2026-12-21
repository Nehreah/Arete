package com.renea.arete_social.gui.tamagotchi

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import org.json.JSONArray
import org.json.JSONObject

internal data class HabitatRoomInfo(
    val id: String,
    val title: String,
    val subtitle: String
)

internal object HabitatRoomCatalog {
    val rooms = listOf(
        HabitatRoomInfo("sanctuary", "Santuario", "Comedor, fuente, rascador y jardín"),
        HabitatRoomInfo("lounge", "Descanso", "Cama, recuperación y ambiente nocturno"),
        HabitatRoomInfo("arcade", "Arcade", "Túnel Miau Snake y estación de juegos"),
        HabitatRoomInfo("laboratory", "Laboratorio", "Terminal, análisis y estación médica"),
        HabitatRoomInfo("studio", "Estudio", "Mesa de trabajo, holograma y archivo")
    )
}

internal data class HabitatPropSpec(val id: String, val x: Int, val y: Int)

internal data class HabitatValidationResult(val valid: Boolean, val reason: String? = null)

internal object HabitatLayoutPolicy {
    const val MAX_PROPS_PER_ROOM = 32
    val functionalIds = setOf(
        "bowl", "sun_food", "fountain", "scratch", "bed", "medical_station", "snake_tunnel", "terminal"
    )
    val labels = mapOf(
        "terminal" to "Computador",
        "lamp" to "Lámpara",
        "plant" to "Planta",
        "tropical" to "Planta tropical",
        "cabinet" to "Gabinete",
        "fountain" to "Fuente de agua",
        "bed" to "Cama",
        "bowl" to "Comedero",
        "planter" to "Jardinera",
        "scratch" to "Rascador",
        "workstation" to "Escritorio",
        "server_a" to "Servidor",
        "kiosk_a" to "Kiosco",
        "recovery_pod" to "Cápsula",
        "hologram" to "Holograma",
        "sun_food" to "Comida solar",
        "snake_tunnel" to "Túnel Snake",
        "medical_station" to "Estación médica"
    )

    fun labelFor(id: String): String = labels[id] ?: id
}

internal object HabitatLayoutValidator {
    fun validate(
        width: Int,
        height: Int,
        baseCollision: IntArray,
        architectureCollision: IntArray,
        entryCell: HabitatCell,
        requiredFunctionalIds: Set<String>,
        proposedProps: List<HabitatPropSpec>,
        footprintOf: (String) -> Int,
        preferVerticalOf: (String) -> Boolean,
        defaultProps: Set<HabitatPropSpec> = emptySet()
    ): HabitatValidationResult {
        if (proposedProps.size > HabitatLayoutPolicy.MAX_PROPS_PER_ROOM) {
            return HabitatValidationResult(false, "Máximo ${HabitatLayoutPolicy.MAX_PROPS_PER_ROOM} muebles por sala")
        }
        val presentIds = proposedProps.map { it.id }.toSet()
        for (req in requiredFunctionalIds) {
            if (req !in presentIds) {
                return HabitatValidationResult(false, "Debe quedar al menos 1 ${HabitatLayoutPolicy.labelFor(req).lowercase()}")
            }
        }
        val combined = baseCollision.copyOf()
        for (i in combined.indices) {
            if (architectureCollision[i] != 0) combined[i] = 1
        }
        val occupied = BooleanArray(combined.size)
        for (prop in proposedProps) {
            val fw = footprintOf(prop.id).coerceIn(1, 2)
            if (prop.y !in 0 until height || prop.x < 0 || prop.x + fw > width) {
                return HabitatValidationResult(false, "Fuera de los límites de la sala")
            }
            for (cx in prop.x until prop.x + fw) {
                if (cx == entryCell.x && prop.y == entryCell.y) {
                    return HabitatValidationResult(false, "No puedes bloquear la puerta")
                }
                val idx = prop.y * width + cx
                // Original furniture can sit on blocked terrain; new placements cannot.
                if (occupied[idx] || architectureCollision[idx] != 0 ||
                    (baseCollision[idx] != 0 && prop !in defaultProps)
                ) {
                    return HabitatValidationResult(false, "Espacio ocupado")
                }
                occupied[idx] = true
                combined[idx] = 1
            }
        }
        val nav = HabitatNavigation(width, height, combined)
        if (!nav.walkable(entryCell)) {
            return HabitatValidationResult(false, "La entrada del ascensor queda bloqueada")
        }
        for (prop in proposedProps) {
            if (prop.id !in HabitatLayoutPolicy.functionalIds) continue
            val fw = footprintOf(prop.id).coerceIn(1, 2)
            val route = if (prop.id in setOf("terminal", "bed", "medical_station")) {
                nav.approachTerminal(entryCell, prop.x, prop.y, fw)
            } else {
                nav.approach(entryCell, prop.x, prop.y, fw, preferVerticalOf(prop.id) && prop.id != "scratch")
            }
            if (route == null) {
                return HabitatValidationResult(false, "Bloquea el paso hacia ${HabitatLayoutPolicy.labelFor(prop.id)}")
            }
        }
        return HabitatValidationResult(true, null)
    }
}

internal object HabitatLayoutBus {
    val revision = mutableIntStateOf(0)
    fun notifyChanged() {
        revision.intValue++
    }
}

/** Private on-device habitat furniture layout persistence per (ownerId, personajeId, birthMillis, roomId). */
internal class HabitatLayoutStore(context: Context, private val pet: PetEntity) {
    private val prefs = context.applicationContext.getSharedPreferences("michi_habitat_layout_v1", Context.MODE_PRIVATE)
    private val petKey = MichiPersonalityStore.clavePara(pet.ownerId, pet.personajeId, pet.birthMillis)

    private fun roomKey(roomId: String): String = "${petKey}_$roomId"

    fun read(roomId: String): List<HabitatPropSpec>? {
        val raw = prefs.getString(roomKey(roomId), null) ?: return null
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                HabitatPropSpec(obj.getString("id"), obj.getInt("x"), obj.getInt("y"))
            }
        } catch (_: Exception) {
            null
        }
    }

    fun write(roomId: String, props: List<HabitatPropSpec>) {
        val arr = JSONArray()
        props.forEach { prop ->
            arr.put(JSONObject().put("id", prop.id).put("x", prop.x).put("y", prop.y))
        }
        prefs.edit().putString(roomKey(roomId), arr.toString()).apply()
        HabitatLayoutBus.notifyChanged()
    }

    fun clear(roomId: String) {
        prefs.edit().remove(roomKey(roomId)).apply()
        HabitatLayoutBus.notifyChanged()
    }
}
