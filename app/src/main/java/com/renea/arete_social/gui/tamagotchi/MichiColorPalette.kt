package com.renea.arete_social.gui.tamagotchi

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import kotlin.random.Random

/**
 * Eight local fur/shell palettes for the user's Michi, preserving fixed heterochromia
 * (right eye electric cyan, left eye amber gold) and pink inner-ear/nose accents.
 */
enum class MichiFurPalette(
    val id: String,
    val label: String,
    val swatchHex: Long,
    val targetHue: Float,
    val saturationScale: Float,
    val valueScale: Float,
    val achromatic: Boolean
) {
    VIOLET("violet", "Violeta", 0xFF7B3FE4, 268f, 1.0f, 1.0f, false),
    GRAPHITE("graphite", "Negro", 0xFF2B303A, 220f, 0.16f, 0.44f, true),
    CRIMSON("crimson", "Carmesí", 0xFFB82532, 355f, 1.05f, 0.92f, false),
    COBALT("cobalt", "Azul", 0xFF1E5EE8, 220f, 1.05f, 0.98f, false),
    EMERALD("emerald", "Esmeralda", 0xFF158A6E, 162f, 0.95f, 0.92f, false),
    MAGENTA("magenta", "Fucsia", 0xFFC21E6B, 328f, 1.02f, 0.95f, false),
    SNOW("snow", "Blanco", 0xFFE6ECF7, 225f, 0.14f, 1.35f, true),
    AMBER("amber", "Ámbar", 0xFFD47422, 28f, 1.05f, 1.04f, false);

    companion object {
        fun fromId(id: String?): MichiFurPalette? = entries.firstOrNull { it.id == id }
    }
}

internal object MichiColorPolicy {
    fun resolveInitial(existingId: String?, randomIndex: Int): MichiFurPalette {
        MichiFurPalette.fromId(existingId)?.let { return it }
        val entries = MichiFurPalette.entries
        val safeIndex = ((randomIndex % entries.size) + entries.size) % entries.size
        return entries[safeIndex]
    }
}

internal object MichiColorBus {
    val revision = mutableIntStateOf(0)
    fun notifyChanged() {
        revision.intValue++
    }
}

/** Private on-device color persistence per (ownerId, personajeId, birthMillis). */
internal class MichiColorStore(context: Context, private val pet: PetEntity) {
    private val prefs = context.applicationContext.getSharedPreferences("michi_color_v1", Context.MODE_PRIVATE)
    private val key = MichiPersonalityStore.clavePara(pet.ownerId, pet.personajeId, pet.birthMillis)

    fun readOrAssign(): MichiFurPalette {
        val stored = prefs.getString(key, null)
        val resolved = MichiColorPolicy.resolveInitial(stored, Random.nextInt(MichiFurPalette.entries.size))
        if (stored != resolved.id) {
            prefs.edit().putString(key, resolved.id).apply()
        }
        return resolved
    }

    fun write(palette: MichiFurPalette) {
        prefs.edit().putString(key, palette.id).apply()
        MichiColorBus.notifyChanged()
    }
}

internal object MichiSpriteRecolor {
    private val cache = object : LruCache<Long, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: ImageBitmap): Int =
            value.asAndroidBitmap().allocationByteCount
    }

    fun apply(resId: Int, source: ImageBitmap, palette: MichiFurPalette): ImageBitmap {
        if (palette == MichiFurPalette.VIOLET) return source
        val cacheKey = (resId.toLong() shl 8) or (palette.ordinal.toLong() and 0xFFL)
        cache.get(cacheKey)?.let { return it }

        val src = source.asAndroidBitmap()
        val width = src.width
        val height = src.height
        val pixels = IntArray(width * height)
        src.getPixels(pixels, 0, width, 0, 0, width, height)

        val hsv = FloatArray(3)
        for (i in pixels.indices) {
            val argb = pixels[i]
            val a = (argb ushr 24) and 0xFF
            if (a == 0) continue
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF

            // Guard: only recolor violet/purple/lavender fur pixels (b > g and r >= 0.9*g).
            // Cyan iris (~185-215°), gold iris (~35-55°), and pink inner ears/nose (~330-358°) stay untouched.
            if (b <= g || r < (g * 0.90f).toInt()) continue

            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val value = hsv[2]
            if (hue !in 236f..318f || sat < 0.08f || value < 0.06f) continue

            if (palette.achromatic) {
                hsv[0] = palette.targetHue
                hsv[1] = (sat * palette.saturationScale).coerceIn(0f, 1f)
                hsv[2] = if (palette == MichiFurPalette.SNOW) {
                    (0.32f + value * 0.66f).coerceIn(0.32f, 0.98f)
                } else {
                    (value * palette.valueScale).coerceIn(0.05f, 0.72f)
                }
            } else {
                val hueOffset = (hue - 268f) * 0.25f
                hsv[0] = ((palette.targetHue + hueOffset) % 360f + 360f) % 360f
                hsv[1] = (sat * palette.saturationScale).coerceIn(0f, 1f)
                hsv[2] = (value * palette.valueScale).coerceIn(0f, 1f)
            }
            pixels[i] = android.graphics.Color.HSVToColor(a, hsv)
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        val result = out.asImageBitmap()
        cache.put(cacheKey, result)
        return result
    }
}
