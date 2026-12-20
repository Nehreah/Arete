# Aréte

<p align="center">
  <img src="docs/web/assets/icono-192.png" width="136" alt="Logo de Aréte" style="border-radius: 28px;"/>
</p>

<p align="center">
  <strong>La red social libre que funciona sin internet, sin saldo y sin servidores centrales.</strong><br>
  Comunícate directamente de celular a celular con las personas a tu alrededor.
</p>

<p align="center">
  <a href="https://nehreah.github.io/Arete/"><img alt="Sitio Web" src="https://img.shields.io/badge/Sitio%20Web-GitHub%20Pages-c8132a?style=for-the-badge&logo=githubpages&logoColor=white"/></a>
  <a href="https://nehreah.github.io/Arete/fundador.html"><img alt="Fundador" src="https://img.shields.io/badge/Fundador-Agua%20Nerea-0b8a7d?style=for-the-badge"/></a>
  <a href="docs/legal/EULA.md"><img alt="Normas y EULA" src="https://img.shields.io/badge/Normas-Adultos%20(%2B18)-orange?style=for-the-badge"/></a>
  <a href="LICENSE"><img alt="Licencia GPL-3.0" src="https://img.shields.io/badge/Licencia-GPL--3.0-blue?style=for-the-badge"/></a>
</p>

---

## 📥 Descargar la Aplicación (Android)

La descarga directa está disponible en la [**página oficial del proyecto**](https://nehreah.github.io/Arete/#descarga) o directamente desde [`docs/web/arete.apk`](docs/web/arete.apk) (compilación **release** firmada con R8 y el certificado de distribución, `versionCode 1`, `versionName Nika`, ~16 MB con cifrado local SQLCipher integrado).

> ⚠️ **Estado Alpha:** Esta versión es experimental y **no ha sido lanzada oficialmente**. Se encuentra en desarrollo activo y pruebas comunitarias.
>
> 🔋 **Aviso honesto sobre batería:** En esta etapa Alpha, la aplicación todavía tiene un consumo de energía menos óptimo de lo esperado y puede descargar la batería más rápido de lo normal cuando la malla Bluetooth/Wi‑Fi y el radar permanecen activos. Ya se implementaron optimizaciones importantes y se sigue trabajando activamente en ello, pero prefiero advertirlo con transparencia antes de instalarla.
>
> 🔄 **Si vienes de una compilación previa:** Desinstala la versión anterior antes de instalar `Nika`. Desinstalar borra los datos locales; la frase de recuperación de 12 palabras restaura tu identidad criptográfica, no el historial de chats.

| Característica | Detalle |
|---|---|
| **Versión actual** | `Nika` (`versionCode 1` · Alpha) |
| **Requisito mínimo** | Android 8.0+ (`minSdk = 26`, `targetSdk = 36`, `compileSdk = 37`) |
| **Costo** | 100 % Gratis, sin publicidad, sin suscripciones y sin telemetría |
| **Conectividad** | Malla local por Bluetooth LE y Wi‑Fi LAN. Internet es opcional para relays Nostr (`wss://`) y mapas en línea (OpenStreetMap). |
| **Seguridad local** | Base de datos Room cifrada con **SQLCipher**, claves en **Android Keystore** y mensajería directa con **E2EE v4**. |
| **Edad requerida** | Exclusiva para personas mayores de 18 años (+18) |

---

## ¿Qué es Aréte?

Imagina que estás en un concierto, en una manifestación, en el metro, en la universidad, en el campo o en medio de un apagón y **se cae la señal de tu celular** o te quedas sin datos.

Las redes tradicionales (WhatsApp, Instagram o X) dejan de funcionar porque dependen de servidores centrales. **Aréte aprovecha las antenas Bluetooth LE y Wi‑Fi que tu teléfono ya tiene** para comunicarse directamente entre dispositivos cercanos:

```
[ Tu Celular ]  ────── Bluetooth LE / Wi-Fi LAN ──────>  [ Celular de tu Amigo ]
       │                                                             ▲
       │  (Si está lejos, puede viajar por nodos intermedios)        │
       └──────────────> [ Celular Vecino ] ──────────────────────────┘
```

1. **De celular a celular (sin gastar datos):** Si tú y tus amistades están cerca, sus teléfonos conversan directamente sin consumir tu plan de datos móviles.
2. **Malla híbrida y entrega transparente:** Los mensajes pueden viajar por Bluetooth LE, Wi‑Fi LAN o, si lo habilitas explícitamente, mediante relays Nostr opcionales (`wss://`). Los mensajes directos muestran «Entregado» solo cuando el destinatario los guarda y devuelve un recibo firmado.
3. **Privacidad por diseño:** Los mensajes directos, comunidades privadas y chats restringidos usan **cifrado de extremo a extremo (E2EE v4)**; nadie que retransmita un sobre puede leer su contenido. Las salas generales abiertas son espacios públicos firmados por su autor.
4. **Sin cuentas centrales ni rastreo:** No pedimos número telefónico, correo ni documentos. Todo vive cifrado en la memoria privada de tu teléfono. Si activas relays por Internet o descargas mapas en línea (OpenStreetMap), esos servicios externos ven metadatos técnicos de conexión (IP, horarios, etiquetas cifradas y zona del mapa), nunca tus mensajes privados.

---

## ✨ Características principales

- 💬 **Salas Públicas, Comunidades y Mensajes Directos:** Participa en `#RADAR`, crea comunidades abiertas o privadas con clave de época, organiza eventos locales y conversa en privado con E2EE v4.
- 🐱 **Michi, tu compañero virtual:** Mascota en pixel art que vive en tu dispositivo. Puedes cuidarlo, activar el modo Súper, compartir pases y jugar **Miau Snake** (con retos P2P) o **Ahorcado**.
- 📜 **Cartas y Biblioteca Local:** Escribe cartas con calma o comparte lecturas en formato comunitario con quienes caminan cerca de ti.
- 🗺️ **Radar de Cercanía y Mapas Libres:** Descubre personas visibles, eventos y lugares cercanos usando `LocationManager` nativo y OpenStreetMap (`osmdroid`), sin Google Play Services.
- 🔒 **Modo Invisible:** Desactiva con un toque los anuncios BLE/NSD y pausa la carga de teselas de mapa en línea.

---

## ✊ Autoría, Filosofía y Visión Emancipadora

> **«Aréte nace desde la convicción de que la tecnología debe liberar y conectar a los pueblos, no vigilar ni mercantilizar sus vidas.»**

**Aréte** une la **A** de *anti* con *rete* («red» en latín) y reinterpreta la *areté* griega (ἀρετή): virtud, excelencia y florecimiento humano. Frente al desplazamiento infinito y los algoritmos diseñados para capturar nuestra atención, propone volver a las personas que tenemos cerca.

- 🧑‍💻 **Quién está detrás ([Agua Nerea](https://nehreah.github.io/Arete/fundador.html)):** Soy estudiante de **tercer semestre de Tecnología en Desarrollo de Software**. Comencé este proyecto con apoyo de **Inteligencia Artificial** para transformar ideas en código funcional mientras me sigo formando técnicamente; mi compromiso es que el código tenga cada vez más intervención humana y que este esfuerzo individual crezca por amor a la transformación social.
- 🕊️ **Hacia un proyecto colectivo:** La meta es que Aréte pertenezca a la comunidad como **Software Libre** auditable, sin publicidad, sin telemetría comercial y sin algoritmos manipuladores.

---

## 💡 Recomendaciones para quienes prueban o contribuyen

- **Para probar en campo:** Usa al menos dos teléfonos físicos Android (8.0+) con Bluetooth y Ubicación activados; la radio BLE y el cambio entre Wi‑Fi y datos móviles no se replican igual en emulador.
- **Para cuidar la batería en pruebas largas:** Activa el **Modo Invisible** o pausa la malla cuando no estés probando descubrimiento cercano.
- **Para desarrolladores nuevos:** Antes de tocar cifrado, protocolos de comunidades o Room, revisa [ARQUITECTURA.md](docs/arquitectura/ARQUITECTURA.md), [PROTOCOLO_COMUNIDADES_V1.md](docs/arquitectura/PROTOCOLO_COMUNIDADES_V1.md) y la guía de [PRUEBAS.md](docs/seguridad/PRUEBAS.md).

---

## 📜 Convivencia, EULA y Privacidad

- 🔞 **Exclusiva para mayores de 18 años (+18).**
- 🛑 **Tolerancia cero ante el acoso, la violencia, el odio y el abuso infantil (CSAM).**
- 🚩 **Bloqueo y reporte descentralizados:** Puedes bloquear a cualquier persona con un toque (se borran sus datos locales de tu dispositivo). En comunidades y eventos, los reportes se envían por la malla P2P a los administradores del espacio; no existe un servidor central de moderación.

📄 **Documentos legales:**
- [**📜 Términos de Servicio, EULA y Normas Comunitarias**](docs/legal/EULA.md) · [Versión Web](https://nehreah.github.io/Arete/eula.html)
- [**🔒 Política de Privacidad Integral**](docs/legal/POLITICA_PRIVACIDAD.md) · [Versión Web](https://nehreah.github.io/Arete/politica_privacidad.html)

---

## 📚 Documentación del Proyecto

Toda la documentación está organizada por áreas en [`docs/`](docs/README.md):

- 🗺️ [**Índice Maestro (`docs/README.md`)**](docs/README.md) — Mapa completo de la documentación.
- 🌐 [**Sitio Web (`docs/web/`)**](docs/web/README.md) — Páginas HTML, estilos, scripts y despliegue en GitHub Pages.
- 🏛️ [**Arquitectura Técnica**](docs/arquitectura/ARQUITECTURA.md) · [**Malla Híbrida**](docs/arquitectura/COMUNICACION_MESH.md) · [**Protocolo Comunidades v1**](docs/arquitectura/PROTOCOLO_COMUNIDADES_V1.md)
- 🛡️ [**Modelo de Amenazas**](docs/seguridad/MODELO_DE_AMENAZAS.md) · [**Guía de Pruebas**](docs/seguridad/PRUEBAS.md) · [**Auditorías**](docs/seguridad/auditoria/README.md)
- 🧭 [**Guía Funcional**](docs/guias/GUIA_FUNCIONAL.md) · [**Miau Snake**](docs/guias/miau-snake/README.md) · [**Ahorcado**](docs/guias/ahorcado/README.md)
- 🎨 [**Sistema de Diseño**](docs/diseno/SISTEMA_DISENO.md) · [**Michi y Pixel Art**](docs/diseno/SISTEMA_MICHI_PIXEL_ART.md) · [**Licencia de Recursos**](docs/legal/LICENCIA_RECURSOS.md)
- 🤝 [**Cómo Contribuir**](docs/proyecto/CONTRIBUTING.md) · [**Changelog**](docs/proyecto/CHANGELOG.md)

---

<details>
<summary><strong>🛠️ Compilación desde Código Fuente y Estructura de Módulos (Clic para desplegar)</strong></summary>

### Requisitos de Desarrollo
- **JDK 21** (OpenJDK o Eclipse Adoptium).
- **Android SDK** (`compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`).
- Dispositivos Android físicos con Bluetooth LE y Wi‑Fi para pruebas de malla.

### Estructura del Repositorio
```text
Arete/
├── app/                   # Aplicación Android (Jetpack Compose, ViewModels, DI, Room/SQLCipher)
├── core/
│   ├── domain/            # Modelos de dominio puros e interfaces de repositorio
│   └── data/              # Transportes BLE/LAN/Nostr, almacenes locales y utilidades de datos
├── feature/
│   ├── chat/              # Módulo de mensajería y salas
│   ├── juegos/            # Infraestructura compartida de minijuegos
│   ├── ahorcado/          # Motor del minijuego Ahorcado
│   └── miausnake/         # Motor determinista y retos P2P de Miau Snake
├── server/relay/          # Relay HTTP experimental en Go (referencia, fuera de producción)
├── protocol/              # Vectores de prueba neutrales del protocolo v1
├── docs/                  # Documentación técnica y sitio web (docs/web/)
├── fastlane/              # Metadatos para F-Droid
├── scripts/               # Validadores de integridad, arquitectura y distribución
└── gradle/                # Wrapper y catálogo de dependencias (libs.versions.toml)
```

### Comandos Útiles
1. **Clonar el repositorio:**
   ```bash
   git clone https://github.com/Nehreah/Arete.git
   cd Arete
   ```
2. **Ejecutar pruebas unitarias JVM:**
   ```bash
   ./gradlew :core:domain:test :feature:juegos:test :feature:ahorcado:test :feature:miausnake:test :app:testDebugUnitTest
   ```
3. **Compilar APK de depuración:**
   ```bash
   ./gradlew :app:assembleDebug
   ```
4. **Compilar APK release firmado (requiere `keystore.properties`):**
   ```bash
   ./gradlew :app:assembleRelease
   ```
5. **Validadores del proyecto:**
   ```bash
   python3 scripts/validar-integridad-entrega.py
   python3 scripts/validar-descentralizacion-soberana.py
   ```

</details>

---

## 🕊️ Licencia

Este proyecto es **100 % Software Libre** bajo la **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)**.  
Eres libre de usarlo, estudiarlo, compartirlo y mejorarlo.
