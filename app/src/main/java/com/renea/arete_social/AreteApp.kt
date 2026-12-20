package com.renea.arete_social

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.feature.auth.GestorSesionLocal
import com.renea.arete_social.gui.auth.perfil.CargadorFotosBitacora
import org.osmdroid.config.Configuration
import java.io.File

/**
 * Punto de composición de dependencias de la aplicación.
 *
 * Arquitectura 100% soberana y descentralizada (local-first). Toda la persistencia,
 * enrutamiento Mesh P2P y criptografía operan directamente en el dispositivo sin
 * depender de servidores centrales ni servicios propietarios.
 */
class AreteApp : Application(), ImageLoaderFactory {
    var contenedor: ContenedorApp? = null
        private set

    var errorConfiguracion: String? = null
        private set

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            val cargador = CargadorFotosBitacora(AlmacenMediaPerfil::esArchivoFotoBitacora) { archivo ->
                AlmacenMediaPerfil.leerFotoBitacoraParaMostrar(archivo, GestorSesionLocal.obtenerUltimoUsuario())
            }
            add(cargador as coil.fetch.Fetcher.Factory<File>)
            add(cargador as coil.intercept.Interceptor)
        }
        .build()

    override fun onCreate() {
        super.onCreate()

        // OSMDroid se configura al inicio: el mapa no depende de servidores
        configurarOsmdroid()

        // Inicialización de sesiones e intereses locales antes de componer servicios
        com.renea.arete_social.feature.auth.GestorSesionLocal.inicializar(
            this, com.renea.arete_social.data.local.media.AlmacenMediaPerfil::migrarSiEsDataUrl
        )
        com.renea.arete_social.data.local.perfil.GestorInteresesUsuario.inicializar(this)

        // Arquitectura 100% Descentralizada / Local-First soberana
        contenedor = ContenedorApp(this)
    }

    /**
     * Configuración global de OSMDroid. El userAgent es obligatorio: los servidores de teselas
     * de OpenStreetMap bloquean los clientes anónimos.
     *
     * Persistencia y resiliencia offline:
     * - Las teselas se almacenan en `filesDir/osmdroid` para que el sistema operativo o limpiadores
     *   de Xiaomi/Samsung no las borren al limpiar la caché temporal.
     * - Parámetros adaptativos: en dispositivos de gama baja (<= 3GB RAM o Android Go) se reducen
     *   los hilos a 2 y la cola a 16 para prevenir picos de memoria (OOM).
     */
    private fun configurarOsmdroid() {
        val esGamaBaja = com.renea.arete_social.util.GestorCompatibilidadFabricantes.esDispositivoGamaBaja(this)
        val baseDir = File(filesDir, "osmdroid").apply { mkdirs() }
        val tilesDir = File(baseDir, "tiles").apply { mkdirs() }
        val osmdroidPrefs = getSharedPreferences("osmdroid_config_prefs", MODE_PRIVATE)

        Configuration.getInstance().apply {
            // Cargar preferencias primero para que ningún init posterior de MapView sobrescriba nuestras rutas internas.
            load(this@AreteApp, osmdroidPrefs)
            userAgentValue = "AreteSocial/${BuildConfig.VERSION_NAME} ($packageName; Android ${android.os.Build.VERSION.RELEASE})"
            osmdroidBasePath = baseDir
            osmdroidTileCache = tilesDir

            if (esGamaBaja) {
                tileFileSystemCacheMaxBytes  = 150L * 1024 * 1024
                tileFileSystemCacheTrimBytes = 120L * 1024 * 1024
                tileDownloadThreads          = 2
                tileDownloadMaxQueueSize     = 16
            } else {
                tileFileSystemCacheMaxBytes  = 350L * 1024 * 1024
                tileFileSystemCacheTrimBytes = 300L * 1024 * 1024
                // Máx. 2 hilos paralelos para respetar la política de tile.openstreetmap.org y evitar HTTP 429
                tileDownloadThreads          = 2
                tileDownloadMaxQueueSize     = 32
            }

            // Las teselas guardadas no caducan → modo offline siempre las sirve.
            expirationExtendedDuration = Long.MAX_VALUE / 2
            save(this@AreteApp, osmdroidPrefs)
        }
    }
}
