package com.renea.arete_social.data.local.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import com.renea.arete_social.domain.repository.AlmacenFotosBitacora
import com.renea.arete_social.domain.repository.MediosDelPerfil
import com.renea.arete_social.domain.model.ProtocoloPerfilMediaBle.MAX_FOTO_BITACORA_LAN_BYTES
import com.renea.arete_social.domain.util.toHex

/**
 * Gestiona el almacenamiento local persistente en disco de medios de perfil (avatares y portadas).
 * Evita almacenar cadenas Base64 en SharedPreferences o SQLite, eliminando problemas de
 * consumo de memoria y cuellos de botella en Coil.
 */
object AlmacenMediaPerfil : AlmacenFotosBitacora, MediosDelPerfil {
    private const val MAX_BYTES_IMAGEN_LEGADA = 8 * 1024 * 1024

    private var directorioBase: File? = null
    private var cifradoFotosBitacora: CifradoFotosBitacora? = null
    private val NOMBRE_FOTO_BITACORA =
        Regex("(?:bitacora_[0-9a-f]{64}_[0-9a-f]{64}\\.[a-z0-9]{1,8}|thumb_bitacora_[0-9a-f]{64}_[0-9a-f]{64}_[0-9a-f]{12}\\.jpg)")
    private val CARPETA_BITACORA_RECIBIDA = Regex("bitacora_[0-9a-f]{64}")
    private val NOMBRE_FOTO_BITACORA_RECIBIDA = Regex("[0-9a-f]{64}\\.jpg")

    data class ResultadoMedia(
        val rutaArchivo: String,
        val hashSha256: String,
        val rutaMiniatura: String,
        val hashMiniatura: String,
        val miniaturaBytes: ByteArray
    )

    @Synchronized
    fun inicializar(context: Context) {
        if (directorioBase != null) return
        val dir = File(context.applicationContext.filesDir, "media/perfil")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        cifradoFotosBitacora = CifradoFotosBitacora(context.applicationContext)
        directorioBase = dir
    }

    @androidx.annotation.VisibleForTesting
    fun inicializarConDirectorio(directorioParaPruebas: File, contextoParaCifrado: Context? = null) {
        cifradoFotosBitacora = contextoParaCifrado?.let { CifradoFotosBitacora(it.applicationContext) }
        directorioBase = directorioParaPruebas
        if (!directorioParaPruebas.exists()) {
            directorioParaPruebas.mkdirs()
        }
    }

    private fun obtenerDirectorio(): File {
        return directorioBase ?: File("/tmp/antired_media_fallback").apply { mkdirs() }
    }

    private fun obtenerDirectorioRecibidos(): File {
        return File(obtenerDirectorio(), "recibidos").apply { mkdirs() }
    }

    /**
     * Calcula el hash SHA-256 de [bytes] devolviendo la cadena hexadecimal.
     */
    fun calcularHashSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).toHex()
    }

    /**
     * Guarda la imagen original en disco y genera su miniatura correspondiente:
     * - Avatar: máx 96×96 px, JPEG calidad 70 (~3–5 KB)
     * - Portada: máx 320×120 px, JPEG calidad 65 (~8–12 KB)
     */
    override fun guardarRutaImagen(bytes: ByteArray, esAvatar: Boolean, extension: String): String =
        guardarImagen(bytes, esAvatar, extension).rutaArchivo

    fun guardarImagen(bytes: ByteArray, esAvatar: Boolean, extension: String = "jpg"): ResultadoMedia {
        val dir = obtenerDirectorio()
        val hashOriginal = calcularHashSha256(bytes)
        val hashCorto = hashOriginal.take(12)
        val prefijo = if (esAvatar) "avatar" else "portada"

        val cleanExt = extension.removePrefix(".").lowercase()
        val extLimpia = if (cleanExt.matches(Regex("^[a-z0-9]{1,8}$"))) cleanExt else "jpg"
        val archivoOriginal = File(dir, "${prefijo}_${hashCorto}.$extLimpia")

        // Escritura atómica del archivo original
        escribirAtomicamente(archivoOriginal, bytes)

        // Generar miniatura
        val maxAncho = if (esAvatar) 96 else 320
        val maxAlto = if (esAvatar) 96 else 120
        val calidad = if (esAvatar) 70 else 65

        val miniaturaBytes = generarMiniaturaBytes(bytes, maxAncho, maxAlto, calidad)
        val hashMiniatura = calcularHashSha256(miniaturaBytes)
        val archivoMiniatura = File(dir, "thumb_${prefijo}_${hashMiniatura.take(12)}.jpg")

        escribirAtomicamente(archivoMiniatura, miniaturaBytes)

        return ResultadoMedia(
            rutaArchivo = archivoOriginal.absolutePath,
            hashSha256 = hashOriginal,
            rutaMiniatura = archivoMiniatura.absolutePath,
            hashMiniatura = hashMiniatura,
            miniaturaBytes = miniaturaBytes
        )
    }

    private val HASH_SAFE_REGEX = Regex("^[a-fA-F0-9]{8,128}$")
    private val EXT_SAFE_REGEX = Regex("^[a-zA-Z0-9]{1,10}$")

    /**
     * Guarda directamente los bytes recibidos por red (BLE o Wi-Fi) en el subdirectorio aislado de
     * recibidos, evitando mezclar medios de terceros con medios propios servibles.
     */
    fun guardarBytesConHash(bytes: ByteArray, hashSha256: String, esMiniatura: Boolean = false, extension: String = "jpg"): File {
        val dir = obtenerDirectorioRecibidos()
        val hashReal = calcularHashSha256(bytes)
        val safeHash = if (HASH_SAFE_REGEX.matches(hashSha256) && hashReal.equals(hashSha256, ignoreCase = true)) {
            hashSha256
        } else {
            hashReal
        }
        val prefijo = if (esMiniatura) "thumb_" else "media_"
        val rawExt = extension.removePrefix(".").trim()
        val extLimpia = if (EXT_SAFE_REGEX.matches(rawExt)) rawExt else "jpg"
        val archivo = File(dir, "${prefijo}${safeHash.take(12)}.$extLimpia")
        escribirAtomicamente(archivo, bytes)
        return archivo
    }

    fun guardarAvatarComunidad(bytes: ByteArray): File {
        val hash = calcularHashSha256(bytes)
        val archivo = File(obtenerDirectorioRecibidos(), "com_avatar_$hash.jpg")
        escribirAtomicamente(archivo, bytes)
        return archivo
    }

    fun guardarFotoMural(bytes: ByteArray): String {
        require(esImagenValida(bytes)) { "La foto del mural no es válida." }
        val base = checkNotNull(directorioBase) { "El almacenamiento de fotos no está disponible." }
        val archivo = File(base, "mural_${java.util.UUID.randomUUID()}.img")
        escribirImagen(archivo, bytes)
        return archivo.absolutePath
    }

    @Synchronized
    fun borrarFotoMural(ruta: String) {
        val archivo = archivoImagenLocal(ruta) ?: return
        if (archivo.parentFile == directorioBase?.canonicalFile && FOTO_MURAL.matches(archivo.name)) archivo.delete()
    }

    private val FOTO_MURAL = Regex("mural_[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\\.img")

    private fun prefijoPortadaEvento(cuenta: String, evento: String): String {
        val alcance = calcularHashSha256("${cuenta.length}:$cuenta$evento".toByteArray(Charsets.UTF_8))
        return "evento_${alcance}_"
    }

    fun guardarPortadaEventoRecibida(cuenta: String, evento: String, hash: String, bytes: ByteArray): File? {
        if (calcularHashSha256(bytes) != hash || !esImagenValida(bytes)) return null
        val dir = directorioBase ?: return null
        val archivo = File(File(dir, "recibidos"), "${prefijoPortadaEvento(cuenta, evento)}$hash.jpg")
        escribirAtomicamente(archivo, bytes)
        return archivo
    }

    fun borrarPortadaEventoRecibida(cuenta: String, evento: String, ruta: String?) {
        val archivo = ruta?.let(::archivoImagenLocal) ?: return
        val recibidos = directorioBase?.let { File(it, "recibidos").canonicalFile }
        if (archivo.parentFile == recibidos && archivo.name.startsWith(prefijoPortadaEvento(cuenta, evento))) archivo.delete()
    }

    private fun carpetaBitacoraRecibida(cuenta: String): File? = runCatching {
        val base = directorioBase?.canonicalFile ?: return null
        val carpeta = File(base, "recibidos/bitacora_${calcularHashSha256(cuenta.toByteArray(Charsets.UTF_8))}")
        carpeta.takeIf { it.canonicalFile == it }
    }.getOrNull()

    fun guardarFotoBitacoraRecibida(cuenta: String, hash: String, bytes: ByteArray): File? {
        if (!calcularHashSha256(bytes).equals(hash, ignoreCase = true)) return null
        val carpeta = carpetaBitacoraRecibida(cuenta) ?: return null
        val archivo = File(carpeta, "${hash.lowercase()}.jpg")
        return runCatching {
            if (archivo.canonicalFile != archivo) return null
            escribirImagen(archivo, bytes)
            archivo
        }.getOrNull()
    }

    fun fotoBitacoraRecibida(cuenta: String, hash: String): File? {
        if (hash.length != 64 || !HASH_SAFE_REGEX.matches(hash)) return null
        val carpeta = carpetaBitacoraRecibida(cuenta) ?: return null
        return File(carpeta, "${hash.lowercase()}.jpg").takeIf { archivoImagenLocal(it.path) == it }
    }

    fun limpiarBitacoraRecibida(cuenta: String, hashesVigentes: Set<String>) {
        val carpeta = carpetaBitacoraRecibida(cuenta) ?: return
        val archivos = carpeta.listFiles().orEmpty()
        for (archivo in archivos) {
            val hash = archivo.nameWithoutExtension
            if (archivo.extension == "jpg" && hash.length == 64 && HASH_SAFE_REGEX.matches(hash) && hash !in hashesVigentes) {
                runCatching { if (archivo.canonicalFile == archivo && archivo.isFile) archivo.delete() }
            }
        }
    }

    /**
     * Busca en disco un archivo existente cuyo nombre o contenido SHA-256 coincida con [hashSha256].
     * Si recibe un SHA-256 completo (64 hex), verifica el hash real del contenido.
     */
    fun obtenerArchivoPorHash(hashSha256: String): File? {
        val dir = obtenerDirectorio()
        val dirRecibidos = File(dir, "recibidos")
        val safeHash = hashSha256.filter { it.isLetterOrDigit() }.take(12)
        if (safeHash.isBlank()) return null
        val completo = hashSha256.length == 64 && HASH_SAFE_REGEX.matches(hashSha256)
        val candidatos = listOfNotNull(
            dir.listFiles { file -> file.isFile && file.name.contains(safeHash, ignoreCase = true) },
            dirRecibidos.takeIf { it.isDirectory }
                ?.listFiles { file -> file.isFile && file.name.contains(safeHash, ignoreCase = true) }
        ).flatMap { it.asList() }
        if (!completo) return candidatos.firstOrNull()
        return candidatos.firstOrNull { archivo ->
            val bytes = if (NOMBRE_FOTO_BITACORA.matches(archivo.name)) {
                leerImagenLocal(archivo.path, MAX_BYTES_IMAGEN_LEGADA)
            } else runCatching { archivo.readBytes() }.getOrNull()
            if (bytes == null) return@firstOrNull false
            calcularHashSha256(bytes).equals(hashSha256, ignoreCase = true)
        }
    }

    /** Verifica un archivo existente en disco que coincida con el SHA-256 completo (64 hex). */
    fun obtenerArchivoPorHashExacto(hashSha256: String): File? {
        if (hashSha256.length != 64 || !HASH_SAFE_REGEX.matches(hashSha256)) return null
        return obtenerArchivoPorHash(hashSha256)
    }

    /**
     * Busca exclusivamente en medios PROPIOS (nunca en caché recibida de terceros) un archivo de
     * miniatura seguro para envío por Bluetooth (<= 50 KB) con SHA-256 verificado.
     */
    fun obtenerMediaPropiaSeguraBle(hashSha256: String): File? {
        val dir = obtenerDirectorio()
        if (hashSha256.length != 64 || !HASH_SAFE_REGEX.matches(hashSha256)) return null
        val candidatos = dir.listFiles { file ->
            file.isFile && file.name.contains(hashSha256.take(12), ignoreCase = true)
        } ?: return null
        return candidatos.firstOrNull { archivo ->
            val bytes = leerImagenLocal(archivo.path, 50 * 1024) ?: return@firstOrNull false
            calcularHashSha256(bytes).equals(hashSha256, ignoreCase = true)
        }
    }

    /** Alias compatible: solo expone medios propios para evitar re-servir cachés de terceros. */
    fun obtenerMediaSeguraBle(hashSha256: String): File? = obtenerMediaPropiaSeguraBle(hashSha256)

    /** Abre exclusivamente imágenes de nuestro almacén, nunca ubicaciones indicadas por otro nodo. */
    fun leerImagenLocal(ruta: String, maxBytes: Int): ByteArray? = runCatching {
        val archivo = archivoImagenLocal(ruta) ?: return null
        val alcance = alcanceFotoProtegida(archivo)
        val maxEnDisco = maxBytes.toLong() + if (alcance != null) CifradoFotosBitacora.SOBRECARGA else 0
        if (archivo.length() !in 1L..maxEnDisco) return null
        val bytes = archivo.readBytes()
        val imagen = if (alcance != null && CifradoFotosBitacora.esCifrado(bytes)) {
            cifradoFotosBitacora?.leer(alcance, bytes) ?: return null
        } else bytes
        imagen.takeIf { it.size <= maxBytes && esImagenValida(it) }
    }.getOrNull()

    fun esArchivoFotoProtegida(archivo: File): Boolean =
        archivoImagenLocal(archivo.absolutePath)?.let(::alcanceFotoProtegida) != null

    fun leerFotoProtegidaParaMostrar(archivo: File, cuentaActiva: String?): ByteArray? {
        val local = archivoImagenLocal(archivo.absolutePath) ?: return null
        if (alcanceFotoProtegida(local) == null) return null
        if (esNombreFotoRecibida(local)) {
            if (local.parentFile != cuentaActiva?.let(::carpetaBitacoraRecibida)) return null
            migrarFotoLegada(local, local.nameWithoutExtension)
        } else if (FOTO_MURAL.matches(local.name)) {
            migrarFotoLegada(local)
        }
        return leerImagenLocal(local.absolutePath, MAX_BYTES_IMAGEN_LEGADA)
    }

    fun archivoImagenLocal(ruta: String): File? = runCatching {
        val base = directorioBase?.canonicalFile ?: return null
        val recibidos = File(base, "recibidos")
        File(ruta.removePrefix("file://")).canonicalFile.takeIf {
            val archivoRecibidoPorCuenta = it.parentFile?.parentFile == recibidos && esNombreFotoRecibida(it)
            (it.parentFile == base || it.parentFile == recibidos || archivoRecibidoPorCuenta) && it.isFile
        }
    }.getOrNull()

    private fun esNombreFotoRecibida(archivo: File): Boolean =
        NOMBRE_FOTO_BITACORA_RECIBIDA.matches(archivo.name) &&
            archivo.parentFile?.name?.let(CARPETA_BITACORA_RECIBIDA::matches) == true

    private fun alcanceFotoProtegida(archivo: File): String? = when {
        esNombreFotoRecibida(archivo) -> "${archivo.parentFile?.name}/${archivo.name}"
        NOMBRE_FOTO_BITACORA.matches(archivo.name) -> archivo.name
        FOTO_MURAL.matches(archivo.name) -> "mural/${archivo.name}"
        else -> null
    }

    fun esImagenValida(bytes: ByteArray): Boolean {
        val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)
        return opciones.outWidth in 1..4096 && opciones.outHeight in 1..4096 &&
            opciones.outMimeType in setOf("image/jpeg", "image/png", "image/webp")
    }

    /**
     * Obtiene el hash SHA-256 de la miniatura correspondiente al archivo dado.
     * Si el archivo ya es miniatura o si no existe, la genera en disco y devuelve su hash.
     */
    override fun obtenerOGenerarHashMiniatura(rutaArchivo: String, esAvatar: Boolean): String? {
        return runCatching {
            val base = directorioBase?.canonicalFile ?: return@runCatching null
            val f = archivoImagenLocal(rutaArchivo)?.takeIf { it.parentFile == base } ?: return@runCatching null
            val bytesOriginal = leerImagenLocal(f.path, maxBytes = MAX_BYTES_IMAGEN_LEGADA) ?: return@runCatching null
            val dir = obtenerDirectorio()

            if (f.name.startsWith("thumb_")) {
                return@runCatching calcularHashSha256(bytesOriginal)
            }

            val maxAncho = if (esAvatar) 96 else 320
            val maxAlto = if (esAvatar) 96 else 120
            val calidad = if (esAvatar) 70 else 65
            val prefijo = when {
                f.name.startsWith("bitacora_") -> f.nameWithoutExtension
                esAvatar -> "avatar"
                else -> "portada"
            }

            val miniaturaBytes = generarMiniaturaBytes(bytesOriginal, maxAncho, maxAlto, calidad)
            val hashMiniatura = calcularHashSha256(miniaturaBytes)
            val archivoMiniatura = File(dir, "thumb_${prefijo}_${hashMiniatura.take(12)}.jpg")
            escribirImagen(archivoMiniatura, miniaturaBytes)
            hashMiniatura
        }.getOrNull()
    }

    /**
     * Si la cadena recibida es una data URL en Base64 (`data:image/...;base64,...`),
     * la decodifica, la persiste en disco y devuelve la ruta absoluta del archivo local.
     * Si ya es una ruta local existente o URL web, la retorna sin modificaciones.
     */
    fun migrarSiEsDataUrl(dataUrlOPath: String?, esAvatar: Boolean): String? {
        if (dataUrlOPath.isNullOrBlank()) return null
        if (!dataUrlOPath.startsWith("data:image/")) return dataUrlOPath
        val (bytes, ext) = decodificarDataUrl(dataUrlOPath) ?: return null
        return runCatching { guardarImagen(bytes, esAvatar, ext).rutaArchivo }.getOrNull()
    }

    private fun prefijoBitacora(cuenta: String) =
        "bitacora_${calcularHashSha256(cuenta.toByteArray(Charsets.UTF_8))}_"

    fun hashFotoBitacoraLan(cuenta: String, ruta: String): String? {
        val archivo = archivoImagenLocal(ruta) ?: return null
        if (!archivo.name.startsWith(prefijoBitacora(cuenta))) return null
        return leerImagenLocal(archivo.path, MAX_FOTO_BITACORA_LAN_BYTES)?.let(::calcularHashSha256)
    }

    fun leerOriginalPerfilLan(ruta: String?, prefijo: String): ByteArray? {
        val archivo = ruta?.let(::archivoImagenLocal) ?: return null
        if (archivo.parentFile != directorioBase?.canonicalFile || !archivo.name.startsWith(prefijo)) return null
        return leerImagenLocal(archivo.path, MAX_FOTO_BITACORA_LAN_BYTES)
    }

    fun leerFotoBitacoraLan(cuenta: String, hash: String): ByteArray? {
        if (!hash.matches(Regex("[0-9a-f]{64}"))) return null
        val nombre = prefijoBitacora(cuenta) + hash
        val archivo = directorioBase?.listFiles()?.firstOrNull { it.nameWithoutExtension == nombre } ?: return null
        return leerImagenLocal(archivo.path, MAX_FOTO_BITACORA_LAN_BYTES)
            ?.takeIf { calcularHashSha256(it) == hash }
    }

    override fun guardarFotoBitacora(cuenta: String, fuente: String): String? = runCatching {
        val base = directorioBase?.canonicalFile ?: return null
        val prefijo = prefijoBitacora(cuenta)
        val (bytes, extension) = if (fuente.startsWith("data:image/")) {
            decodificarDataUrl(fuente) ?: return null
        } else {
            val local = archivoImagenLocal(fuente)?.takeIf { it.parentFile == base } ?: return null
            if (local.name.startsWith(prefijo)) {
                migrarFotoLegada(local)
                return local.absolutePath
            }
            // Una ruta gestionada por otra cuenta no es una fuente válida.
            if (local.name.startsWith("bitacora_") || local.name.startsWith("thumb_bitacora_")) return null
            val bytesLegados = leerImagenLocal(local.path, MAX_BYTES_IMAGEN_LEGADA) ?: return null
            bytesLegados to local.extension.takeIf { EXT_SAFE_REGEX.matches(it) }.orEmpty().ifEmpty { "jpg" }
        }
        val destino = File(base, "$prefijo${calcularHashSha256(bytes)}.$extension")
        escribirImagen(destino, bytes)
        destino.absolutePath
    }.getOrNull()

    /** El almacén de publicaciones llama bajo su candado y solo después de persistir la lista. */
    override fun limpiarFotosBitacora(cuenta: String, rutasVigentes: List<String>) {
        val base = runCatching { directorioBase?.canonicalFile }.getOrNull() ?: return
        val prefijo = prefijoBitacora(cuenta)
        val originales = rutasVigentes.mapNotNull { ruta ->
            archivoImagenLocal(ruta)?.takeIf { it.parentFile == base && it.name.startsWith(prefijo) }
                ?.nameWithoutExtension
        }.toSet()
        val archivos = runCatching { base.listFiles() }.getOrNull().orEmpty()
        for (archivo in archivos) {
            val nombre = archivo.name
            val grupo = when {
                nombre.startsWith(prefijo) -> archivo.nameWithoutExtension
                nombre.startsWith("thumb_$prefijo") -> archivo.nameWithoutExtension.removePrefix("thumb_").substringBeforeLast('_')
                else -> continue
            }
            if (grupo !in originales) {
                runCatching {
                    if (archivo.canonicalFile == archivo && archivo.isFile) archivo.delete()
                }
            }
        }
    }

    private fun decodificarDataUrl(dataUrlOPath: String): Pair<ByteArray, String>? {
        if (dataUrlOPath.length > 4 * ((MAX_BYTES_IMAGEN_LEGADA + 2) / 3) + 64) return null
        return runCatching {
            val comaIdx = dataUrlOPath.indexOf(",")
            if (comaIdx !in 1..64) return@runCatching null
            val encabezado = dataUrlOPath.substring(0, comaIdx)
            val ext = when (encabezado) {
                "data:image/jpeg;base64" -> "jpg"
                "data:image/png;base64" -> "png"
                "data:image/webp;base64" -> "webp"
                else -> return@runCatching null
            }
            val base64Str = dataUrlOPath.substring(comaIdx + 1)
            val bytes = Base64.decode(base64Str, Base64.DEFAULT)
            if (bytes == null || bytes.size !in 1..MAX_BYTES_IMAGEN_LEGADA || !esImagenValida(bytes)) return@runCatching null
            bytes to ext
        }.getOrNull()
    }

    @Synchronized
    private fun migrarFotoLegada(archivo: File, hashEsperado: String? = null) {
        val cifrado = cifradoFotosBitacora ?: return
        val alcance = alcanceFotoProtegida(archivo) ?: return
        if (archivo.length() !in 1L..MAX_BYTES_IMAGEN_LEGADA.toLong()) return
        runCatching {
            if (CifradoFotosBitacora.esArchivoCifrado(archivo)) return
            val bytes = archivo.readBytes()
            if (esImagenValida(bytes) && (hashEsperado == null || calcularHashSha256(bytes) == hashEsperado)) {
                cifrado.guardar(archivo, alcance, bytes)
            }
        }
    }

    private fun escribirImagen(destino: File, bytes: ByteArray) {
        val cifrado = cifradoFotosBitacora
        val alcance = alcanceFotoProtegida(destino)
        if (cifrado != null && alcance != null) {
            destino.parentFile?.mkdirs()
            cifrado.guardar(destino, alcance, bytes)
        } else escribirAtomicamente(destino, bytes)
    }

    private fun escribirAtomicamente(destino: File, bytes: ByteArray) {
        if (destino.exists() && destino.length() == bytes.size.toLong()) {
            return // Ya existe exactamente con el mismo tamaño
        }
        val parent = destino.parentFile
        parent?.mkdirs()
        val temp = File.createTempFile("${destino.name}.", ".tmp", parent)
        try {
            FileOutputStream(temp).use { it.write(bytes) }
            if (!temp.renameTo(destino)) {
                temp.copyTo(destino, overwrite = true)
            }
        } finally {
            if (temp.exists()) {
                temp.delete()
            }
        }
    }

    fun generarMiniaturaBytes(
        bytesOriginales: ByteArray,
        maxAncho: Int,
        maxAlto: Int,
        calidad: Int
    ): ByteArray {
        return runCatching {
            val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytesOriginales, 0, bytesOriginales.size, opciones)

            var ancho = opciones.outWidth
            var alto = opciones.outHeight
            if (ancho <= 0 || alto <= 0) return@runCatching bytesOriginales

            var inSampleSize = 1
            while (ancho / 2 >= maxAncho || alto / 2 >= maxAlto) {
                ancho /= 2
                alto /= 2
                inSampleSize *= 2
            }

            val opcionesDecod = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val bitmap = BitmapFactory.decodeByteArray(bytesOriginales, 0, bytesOriginales.size, opcionesDecod)
                ?: return@runCatching bytesOriginales

            val ratio = minOf(maxAncho.toFloat() / bitmap.width, maxAlto.toFloat() / bitmap.height)
            val destinoW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
            val destinoH = (bitmap.height * ratio).toInt().coerceAtLeast(1)

            val redimensionado = if (bitmap.width != destinoW || bitmap.height != destinoH) {
                Bitmap.createScaledBitmap(bitmap, destinoW, destinoH, true)
            } else {
                bitmap
            }

            val stream = ByteArrayOutputStream()
            redimensionado.compress(Bitmap.CompressFormat.JPEG, calidad, stream)
            if (redimensionado != bitmap) {
                redimensionado.recycle()
            }
            bitmap.recycle()
            stream.toByteArray()
        }.getOrDefault(bytesOriginales)
    }
}
