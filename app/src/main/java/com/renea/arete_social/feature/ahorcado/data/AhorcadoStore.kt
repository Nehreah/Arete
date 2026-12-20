package com.renea.arete_social.feature.ahorcado.data

import android.content.Context
import com.renea.arete_social.feature.ahorcado.campaign.ProgresoCampana
import com.renea.arete_social.feature.ahorcado.content.Dificultad

/** Lo que el Ahorcado recuerda entre sesiones además de la partida guardada. */
data class AhorcadoPrefs(val dificultad: Dificultad = Dificultad.FACIL)

/** Persistencia del Ahorcado. Una interfaz para poder probar la lógica sin Android (mismo patrón que SnakeStore). */
interface AhorcadoStore {
    fun cargarPrefs(): AhorcadoPrefs
    fun guardarPrefs(prefs: AhorcadoPrefs)

    /** La partida a medias, o null si no hay o estaba dañada. */
    fun cargarPartida(): PartidaGuardada?
    fun guardarPartida(partida: PartidaGuardada)
    fun borrarPartida()

    /** Progreso de la campaña (vacío si nunca se jugó o si estaba dañado). */
    fun cargarProgreso(): ProgresoCampana
    fun guardarProgreso(progreso: ProgresoCampana)
}

class InMemoryAhorcadoStore : AhorcadoStore {
    private var prefs = AhorcadoPrefs()
    private var partida: PartidaGuardada? = null
    private var progreso = ProgresoCampana.VACIO
    override fun cargarPrefs() = prefs
    override fun guardarPrefs(prefs: AhorcadoPrefs) { this.prefs = prefs }
    override fun cargarPartida() = partida
    override fun guardarPartida(partida: PartidaGuardada) { this.partida = partida }
    override fun borrarPartida() { partida = null }
    override fun cargarProgreso() = progreso
    override fun guardarProgreso(progreso: ProgresoCampana) { this.progreso = progreso }
}

/** SharedPreferences, particionadas por usuario cuando se provee [usuarioId]. */
class SharedPrefsAhorcadoStore(context: Context, usuarioId: String? = null) : AhorcadoStore {
    private val fileName = nombreArchivo(FILE, usuarioId)
    private val sp = context.applicationContext.getSharedPreferences(fileName, Context.MODE_PRIVATE)

    override fun cargarPrefs(): AhorcadoPrefs =
        AhorcadoPrefs(dificultad = Dificultad.desdeNombre(sp.getString(KEY_DIFICULTAD, null)) ?: Dificultad.FACIL)

    override fun guardarPrefs(prefs: AhorcadoPrefs) {
        sp.edit().putString(KEY_DIFICULTAD, prefs.dificultad.name).apply()
    }

    override fun cargarPartida(): PartidaGuardada? = PartidaGuardadaCodec.decode(sp.getString(KEY_PARTIDA, null))

    override fun guardarPartida(partida: PartidaGuardada) {
        sp.edit().putString(KEY_PARTIDA, PartidaGuardadaCodec.encode(partida)).apply()
    }

    override fun borrarPartida() {
        sp.edit().remove(KEY_PARTIDA).apply()
    }

    override fun cargarProgreso(): ProgresoCampana = ProgresoCampana.deTexto(sp.getString(KEY_PROGRESO, null))

    override fun guardarProgreso(progreso: ProgresoCampana) {
        sp.edit().putString(KEY_PROGRESO, progreso.aTexto()).apply()
    }

    private companion object {
        const val FILE = "arete_ahorcado"
        const val KEY_DIFICULTAD = "dificultad_v1"
        const val KEY_PARTIDA = "partida_v1"
        const val KEY_PROGRESO = "progreso_v1"

        fun nombreArchivo(base: String, usuarioId: String?): String {
            val clean = usuarioId?.trim()?.replace(Regex("[^A-Za-z0-9_-]"), "_").orEmpty()
            return if (clean.isEmpty()) base else "${base}_$clean"
        }
    }
}
