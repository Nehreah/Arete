# Aréte

<p align="center">
  <img src="docs/web/assets/icono.png" width="130" alt="Aréte logo" style="border-radius: 28px;"/>
</p>

<p align="center">
  <strong>La red social libre que funciona sin internet, sin saldo y sin servidores centrales.</strong><br>
  Comunícate directamente de celular a celular con las personas a tu alrededor.
</p>

<p align="center">
  <a href="https://nehreah.github.io/Arete/"><img alt="Sitio Web" src="https://img.shields.io/badge/Sitio%20Web-GitHub%20Pages-941b2c?style=for-the-badge&logo=githubpages&logoColor=white"/></a>
  <a href="docs/legal/EULA.md"><img alt="Normas y EULA" src="https://img.shields.io/badge/Normas-Adultos%20(%2B18)-orange?style=for-the-badge"/></a>
  <a href="LICENSE"><img alt="Licencia GPL-3.0" src="https://img.shields.io/badge/Licencia-GPL--3.0-blue?style=for-the-badge"/></a>
</p>

---

## 📥 Descargar la Aplicación (Para tu Celular Android)

La descarga directa está disponible en la [página del proyecto](docs/web/index.html#descarga) o desde el archivo [`docs/web/arete.apk`](docs/web/arete.apk) (compilación release firmada con el certificado de distribución, `versionCode 1`, `versionName Nika`). Si vienes de una compilación anterior de prueba o de una versión con otro `versionCode`, desinstálala antes de instalar esta versión. Desinstalar borra los datos locales y la frase de recuperación restaura la identidad, no el historial.

> ⚠️ **Aviso de Estado del Proyecto**: Esta versión es **Alpha** y **no ha sido lanzada oficialmente**. Se encuentra en desarrollo activo y pruebas comunitarias experimentales.

| Característica | Detalle |
|---|---|
| **Versión** | `Alpha` (Génesis — Pre-lanzamiento / No lanzada) |
| **Requisito del teléfono** | Cualquier celular con Android 8.0 o superior |
| **Costo** | 100% Gratis, sin pagos, sin suscripciones y sin anuncios |
| **Conexión requerida** | Para la malla local, Bluetooth LE o una red Wi‑Fi compartida. Internet es opcional para los relays y las teselas del mapa. |
| **Edad requerida** | Exclusiva para mayores de 18 años (+18) |

---

## ¿Qué es Aréte? (Explicado para Todos)

Imagina que estás en un concierto, en una manifestación, en el metro, en la universidad, en el campo o en medio de un apagón y **se cae la señal de tu celular** o te quedas sin saldo.

Las redes sociales tradicionales (como WhatsApp, Instagram o X) dejan de funcionar por completo porque dependen de computadores gigantes (servidores) al otro lado del mundo.

**Aréte no necesita nada de eso.**

Tu teléfono ya tiene antenas potentes para Bluetooth y Wi-Fi. Aréte aprovecha esas antenas para que los celulares se comuniquen **directamente entre sí por el aire**:

```
[ Tu Celular ]  ────── Bluetooth / Wi-Fi ──────>  [ Celular de tu Amigo ]
       │                                                    ▲
       │  (Si está lejos, pasa por vecinos intermedios)    │
       └──────────> [ Celular Vecino ] ─────────────────────┘
```

1. **De celular a celular (Sin gastar tus datos):** Si tú y tus amigos están cerca, sus teléfonos conversan directamente. No consumes tu plan de datos móviles ni necesitas tener Wi-Fi con internet.
2. **Como pasarse una cartica en el colegio:** Otros teléfonos con Aréte pueden retransmitir un mensaje si hay enlaces disponibles. La app marca «Entregado» cuando el destinatario lo guarda y envía su recibo.
3. **Privacidad por diseño (y sus límites transparentes):** Los mensajes directos, comunidades privadas y chats restringidos van sellados con **cifrado de extremo a punta**; nadie que retransmita un sobre puede leer su contenido. Las salas generales abiertas son espacios públicos firmados por su autor. Si activas opcionalmente relays por Internet (`wss://`) o descargas mapas en línea (OpenStreetMap), esos servicios ven metadatos de conexión (IP, horarios, etiquetas cifradas y zona visible del mapa), no tus mensajes privados.
4. **Tus datos son solo tuyos:** No te pedimos tu número telefónico, ni tu correo, ni fotos de tus documentos. No hay empresas guardando tus datos para venderte anuncios. Todo vive en la memoria privada de tu teléfono, protegido por el bloqueo de tu dispositivo.

---

## ✨ Características que te van a encantar

- 💬 **Salas Públicas y Mensajes Directos:** Participa en la sala general de tu zona (`#RADAR`) para enterarte de lo que pasa cerca, o conversa en privado con tus amistades.
- 🐱 **Michi, tu mascota virtual:** Un compañero en pixel art que vive en tu celular. Puedes alimentarlo, acariciarlo, enviar cariño a los michis cercanos y divertirte con el minijuego **Miau Snake**.
- 📜 **Cartas y Biblioteca Local:** Recupera el encanto de escribir cartas con calma, cuentos o pensamientos que se comparten suavemente con quienes caminan cerca de ti.
- 🗺️ **Radar Táctico y Mapas Libres:** Encuentra eventos comunitarios o personas cercanas. El mapa puede cargar teselas de OpenStreetMap; el modo Invisible pausa esa carga.
- 🔒 **Modo Fantasma / Invisible:** Tú decides cuándo aparecer en el radar y cuándo ser invisible con un solo toque.

---

## El Nombre y Nuestra Filosofía: Aréte

**Aréte** nace de un juego de palabras: une la **A** de *anti* y *rete* (palabra latina que significa «red»). Al mismo tiempo, reinterpreta y colombianiza creativamente la palabra griega *areté* (ἀρετή), que representa la virtud, la excelencia y el florecimiento de lo mejor de cada ser humano.

Aréte nace de una pregunta muy sencilla:  
*¿Y si las redes sociales hubieran tomado un camino equivocado?*  
*¿Y si, en su afán por mantenernos pegados a la pantalla, convirtieron nuestra atención, nuestras emociones y nuestro tiempo en un negocio?*

Frente al desplazamiento infinito (*infinite scroll*) y los algoritmos diseñados para engancharte, **Aréte propone dar un paso atrás**: volver al feed centrado en las personas que tienes cerca, en tus amigos de verdad y en tu comunidad local.

> Una buena red social no debería exigir todo tu tiempo para demostrar su valor. Debería ayudarte a disfrutar mejor de la vida real.

---

## ✊ Autoría, Colaboración con IA y Visión Emancipadora

> **«Aréte nace desde la convicción de que la tecnología debe liberar y conectar a los pueblos, no vigilar ni mercantilizar sus vidas.»**

- 🧑‍💻 **Autoría:** Este proyecto ha sido creado y desarrollado por un **único contribuyente**, **estudiante de Tecnología en Desarrollo de Software**, quien diseñó e implementó la plataforma en estrecha **colaboración con Inteligencia Artificial (IA)**.
- 🕊️ **Hacia un Proyecto Colectivo y Emancipador:** Aunque comenzó como una iniciativa individual asistida por IA, el objetivo primordial es que Aréte se convierta en un **esfuerzo colectivo, comunitario y emancipador de Software Libre (*Free Software*)**.
- 🛡️ **100% al Servicio de la Comunidad:** Una red social que existe únicamente para servir a las personas:
  - **Sin publicidad ni telemetría comercial:** Aréte guarda el historial y las preferencias en el teléfono. Los contactos pueden conservar lo que compartes y los servicios opcionales de red pueden registrar datos de conexión, como explica la [política de privacidad](docs/legal/POLITICA_PRIVACIDAD.md).
  - **Sin la necesidad de un algoritmo:** No existen algoritmos de recomendación opacos diseñados para retenerte artificialmente, provocar polarización o vender publicidad. La comunicación es directa, natural y humana.
  - **Emancipación tecnológica:** Demostrar que una comunidad puede organizarse, expresarse y comunicarse libremente entre pares (*peer-to-peer*), incluso ante cortes de internet, apagones o bloqueos de red.

¡Toda persona interesada en la libertad tecnológica, el software libre y la privacidad comunitaria está invitada a sumarse como contribuidora!

---

## 📜 Reglas de Convivencia, EULA y Privacidad

Para garantizar que Aréte sea un espacio seguro, sano y confiable:

- 🔞 **Exclusiva para mayores de 18 años:** Por seguridad y responsabilidad comunitaria, el acceso está reservado estrictamente para adultos.
- 🛑 **Tolerancia cero ante el acoso y el odio:** No se tolera ninguna forma de violencia, discriminación, extorsión ni abuso infantil (CSAM). Si alguien infringe estas normas, puedes bloquearlo y reportarlo a los moderadores de la comunidad o evento correspondiente, que pueden retirar contenido o miembros. Aréte no dispone de un equipo central de moderación ni notifica automáticamente a autoridades.
- 🚩 **Herramientas de reporte y bloqueo:** Si alguien te molesta, puedes bloquearlo con un toque (🚫); desaparecerá del radar y de tus espacios, y se borrarán de tu dispositivo sus datos locales. En comunidades y eventos, el botón de reporte (🚩) guarda el aviso localmente e intenta entregarlo por la red P2P a los administradores o moderadores del espacio correspondiente, que pueden retirar contenido o miembros; en perfiles, mensajes y murales el envío de reportes no está disponible. No existe un servicio central de reportes.

📄 **Documentos completos:**
- [**📜 Términos de Servicio, EULA y Normas Comunitarias**](docs/legal/EULA.md) · [Versión Web](https://nehreah.github.io/Arete/eula.html)
- [**🔒 Política de Privacidad Integral**](docs/legal/POLITICA_PRIVACIDAD.md) · [Versión Web](https://nehreah.github.io/Arete/politica_privacidad.html)

---

## 📚 Documentación del Proyecto

Para quienes deseen explorar en detalle el funcionamiento técnico y el diseño del sistema:

- 🗺️ [**Índice General de Documentación**](docs/README.md) — Directorio maestro de todos los documentos.
- 🏛️ [**Arquitectura Técnica del Sistema**](docs/arquitectura/ARQUITECTURA.md) — Funcionamiento de los protocolos Bluetooth, Wi-Fi LAN y cifrado E2EE v4.
- 📡 [**Guía Integral de Comunicaciones y Malla Híbrida**](docs/arquitectura/COMUNICACION_MESH.md) — Protocolos BLE GATT, Wi-Fi LAN, pasarelas de enlace y mulas de datos.
- 🧭 [**Guía Funcional del Sistema**](docs/guias/GUIA_FUNCIONAL.md) — Explicación detallada de salas, radar, cartas y Michi.
- 🎨 [**Sistema de Diseño Visual**](docs/diseno/SISTEMA_DISENO.md) — Paleta de colores, tokens tácticos e interfaz visual.
- 🐱 [**Michi y Pixel Art**](docs/diseno/SISTEMA_MICHI_PIXEL_ART.md) — Especificación de los sprites y animaciones de la mascota.
- 🖼️ [**Licencia de Recursos Gráficos**](docs/legal/LICENCIA_RECURSOS.md) — Atribución de imágenes, fondos e ilustraciones (CC-BY-4.0 / GPL-3.0).
- 🤝 [**Guía para Contribuidores**](docs/proyecto/CONTRIBUTING.md) — Cómo participar y enviar mejoras al proyecto colectivo.
- 🧪 [**Pruebas y auditoría**](docs/seguridad/PRUEBAS.md) — Cobertura automatizada y [resultados con dispositivos físicos](docs/seguridad/auditoria/README.md).
- 📝 [**Historial de Cambios (Changelog)**](docs/proyecto/CHANGELOG.md) — Registro de versiones.

---

<details>
<summary><strong>🛠️ Información para Desarrolladores y Compilación desde Código Fuente (Clic para desplegar)</strong></summary>

<br>

### Requisitos de Desarrollo
- **JDK 21** (OpenJDK o Eclipse Adoptium).
- **Android SDK** con `compileSdk = 37`, `minSdk = 26`.
- Dispositivo Android con Bluetooth BLE y Wi-Fi para pruebas en red de malla.

### Estructura de Carpetas
```
Aréte/
├── app/                  # Código fuente de la app Android (Jetpack Compose, Kotlin)
│   ├── src/main/java/com/renea/arete_social/
│   │   ├── ContenedorApp.kt # Composición de dependencias
│   │   ├── data/         # Protocolos GATT, Wi-Fi LAN, SQLite Room, Cifrado E2EE
│   │   ├── domain/       # Modelos de datos puros y lógica de negocio
│   │   ├── feature/      # ViewModels (Salas, Radar, Michi, Cartas, Perfil)
│   │   └── gui/          # Interfaz de usuario reactiva en Jetpack Compose
├── docs/                 # Documentación organizada por áreas y sitio web (docs/web/)
├── fastlane/             # Metadatos para tiendas libres (F-Droid)
└── gradle/               # Wrapper y catálogo de dependencias
```

### Comandos de Compilación

1. **Clonar el repositorio:**
   ```bash
   git clone https://github.com/Nehreah/Arete.git
   cd Arete
   ```

2. **Ejecutar Pruebas Unitarias:**
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
   El SDK de Android que usa Robolectric (API 34) se resuelve como dependencia de Gradle; no se descarga aparte al iniciar las pruebas.

3. **Compilar el APK de Depuración:**
   ```bash
   ./gradlew :app:assembleDebug
   ```
   El APK compilado se genera en `app/build/outputs/apk/debug/app-debug.apk`.

4. **Compilar para Producción / F-Droid:**
   ```bash
   ./gradlew :app:assembleRelease
   ```

</details>

---

## 🕊️ Licencia de Software Libre

Este proyecto es **100% Software Libre** distribuido bajo los términos de la **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)**.

Eres libre de usarlo, estudiarlo, compartirlo y mejorarlo.
