# Arquitectura Técnica — Aréte

Documentación técnica consolidada de la arquitectura de **Aréte**, una plataforma libre y soberana de mensajería y red social táctica, diseñada para operar **100% de forma local, peer-to-peer y sin servidores centrales** bajo licencia GPL-3.0.

---

## 1. Principios Fundamentales

1. **Arquitectura 100% Local-First y Descentralizada:**
   - El descubrimiento y la malla local funcionan sin un servidor central obligatorio. Los relays Nostr por Internet son opcionales y el mapa puede solicitar teselas externas.
2. **Clean Architecture e Inversión de Dependencias (SOLID):**
   - El **Dominio** (`domain/`) es estrictamente puro: contiene las entidades de negocio, contratos de repositorio y utilidades comunes, con **cero dependencias** directas hacia las capas de infraestructura o frameworks de datos (`data/`).
   - La **Capa de Datos** (`data/`) implementa los contratos del dominio mediante SQLite/Room, Android Keystore, Bluetooth Low Energy y Wi-Fi LAN.
   - La **Presentación** (`feature/` y `gui/`) interactúa con el dominio a través de ViewModels y componentes declarativos modulares en Jetpack Compose.
3. **Seguridad y Privacidad Extremo a Extremo (E2EE):**
   - Cifrado E2EE v4 en conversaciones privadas mediante ECDH P-256 + HKDF-SHA256 + AES-256-GCM con AAD contextual vinculado al canal. Ningún intermediario ni nodo de relevo en la malla puede acceder al contenido.
4. **Cero Dependencias Privativas (F-Droid Ready):**
   - Sin Google Play Services, sin microG requerido, sin Firebase ni telemetría.
   - Posicionamiento geográfico mediante `LocationManager` nativo de Android y mapas locales con OpenStreetMap / `osmdroid`.
5. **Ortogonalidad entre Ciclo Día/Noche y Tema Visual:**
   - `ModoTema` (CLARO / OSCURO) controla la paleta visual de Material 3.
   - `CicloDia` (DIA / NOCHE) responde al reloj ambiental local (07:00 a 19:00 día, 19:00 a 07:00 noche), modulando los estilos del mapa y el comportamiento de la mascota.

---

## 2. Mapa Estructural de Módulos y Capas

```
com.renea.arete_social/
├── ContenedorApp.kt               # Composición manual de dependencias (DI sin frameworks invasivos)
├── data/                          # Implementaciones concretas de infraestructura y persistencia
│   ├── community/                 # Gestión de libros mayores (CommunityLedger) y claves de época
│   ├── crypto/                    # CifradorE2eeAndroid, GestorIdentidadEcdsa, PinesIdentidad
│   ├── identity/                  # GestorResolverIdentidad, IdentityManager, DeviceKeyManager
│   ├── local/                     # Persistencia local soberana (Room y SharedPreferences)
│   │   ├── room/AppLocalDatabase  # Entidades y DAOs locales de Room
│   │   ├── perfil/                # ResolverPerfilesLocal, CacheUsuariosLocal, Mappers
│   │   ├── salas/                 # RepositorioSalasLocal
│   │   ├── lugares/               # RepositorioLugaresLocal
│   │   ├── regiones/              # RepositorioRegionesLocal
│   │   ├── amistades/             # RepositorioAmistadesLocal
│   │   ├── encuentros/            # RepositorioEncuentrosLocal
│   │   └── moderacion/            # RepositorioModeracionLocal
│   ├── mesh/                      # Enrutamiento de paquetes y protocolos BLE/GATT
│   │   ├── GattFramer.kt          # Framing y reensamblado seguro de fragmentos
│   │   ├── GattMensajeriaManager  # Gestor de conexiones y servidor GATT
│   │   ├── MessageRouterMesh.kt   # Deduplicación y salto de paquetes (TTL=7, TOFU)
│   │   └── RepositorioMensajesHibrido.kt
│   ├── network/                   # Wi-Fi LAN / sockets locales y OSRM
│   │   ├── wifi/WifiLanTransport  # Descubrimiento NSD/mDNS y sockets LAN acotados
│   │   └── ruta/CalculadorRutaOsrm# Cálculo de rutas peatonales con OpenStreetMap
│   └── proximity/                 # Detección BLE y GPS nativo
│       ├── ble/ProximityManagerBle# Escaneo y publicidad BLE
│       └── gps/ProximityManagerGps# LocationManager nativo (sin Google Play)
├── domain/                        # NÚCLEO PURO DE DOMINIO (Cero dependencias de data/ o Android)
│   ├── crypto/CifradorE2ee.kt     # Interfaz de cifrado
│   ├── mesh/                      # Contratos de MessageRouter y transporte
│   ├── model/                     # Modelos puros (Usuario, Chat, Evento, Mensaje, PublicacionPerfil)
│   ├── repository/                # Interfaces puras (ResolverIdentidad, ResolverPerfiles, RepositorioUsuarios)
│   └── util/                      # Utilidades transversales (HexExtensions: toHex / hexToByteArray)
├── feature/                       # Lógica de aplicación y ViewModels (Arquitectura MVI/MVVM)
│   ├── auth/                      # Identidad local, GestorAmistades, PerfilViewModel
│   ├── cartas/                    # Intercambio de correspondencia efímera
│   ├── comunidades/               # Gaceta y administración comunitaria
│   ├── identidad/                 # Gestión de credenciales criptográficas y backup offline
│   ├── libreria/                  # Biblioteca de obras y lecturas
│   ├── llamadas/                  # GestorLlamadasYAudio y TacticalNotificationManager
│   ├── mensajeria/                # ChatViewModel y SalasViewModel
│   ├── miausnake/                 # Minijuego determinista con verificación P2P
│   └── tamagotchi/                # Simulación de Michi y mundos compartidos
└── gui/                           # INTERFAZ DE USUARIO MODULAR (Jetpack Compose)
    ├── auth/perfil/               # Componentes modulares de Perfil:
    │   ├── PerfilScreen.kt        # Orquestación de pantalla de perfil
    │   ├── PublicacionesPerfilComponents.kt # Tarjetas retro y shaders Matrix CRT
    │   ├── DialogoAjustesPerfil.kt# Diálogo de ajustes y selectores de visibilidad
    │   ├── TarjetasSocialPerfil.kt# Tarjetas de amigos y solicitudes
    │   ├── CabeceraSocialPerfil.kt# Portada, avatar e intereses
    │   └── TacticalPerfilComponents.kt # Corchetes tácticos, barras de pestañas y ECG
    ├── comunidad/                 # Pantallas de comunidades y gaceta
    ├── mapa/                      # Radar en vivo, mapa OSMDroid y overlays tácticos
    ├── mensajeria/                # Componentes modulares de Chat:
    │   ├── ChatScreen.kt          # Pantalla principal de conversación
    │   ├── BurbujaMensaje.kt      # Burbujas de mensaje, estados E2EE y PTT voz
    │   ├── BarraEntradaMensaje.kt # Barra de entrada de texto y anexos
    │   └── ItemsListaChat.kt      # Ítems de chats activos, salas y personas cercanas
    ├── tamagotchi/                # Escenas pixel art de la mascota virtual
    └── theme/                     # Tokens M3, RadarPalette, CicloDia
```

---

## 3. Protocolos de Red y Malla Mesh

### 3.1 Bluetooth Low Energy (BLE) y Framing GATT
- **Anuncios y Descubrimiento:**
  - `ProximityManagerBle` gestiona el ciclo de vida del escáner y anunciador BLE, adaptando la longitud del nombre en el paquete de anuncio (`ScanRecord`) para prevenir errores `ADVERTISE_FAILED_DATA_TOO_LARGE`.
- **GattFramer:**
  - El cliente espera servicios y CCCD y autentica la sesión con retos mutuos antes de habilitar el flujo normal. El tamaño de trama depende del MTU negociado.
  - Cabecera de 7 bytes: `[flags: 1B | messageId: U16 | fragmentIndex: U16 | totalFragments: U16]`, seguida de la carga.
  - El reensamblado acota mensajes a 64.000 bytes, 2.048 fragmentos y un número limitado de sesiones, que caducan tras 12 s sin actividad.

### 3.2 Wi-Fi LAN y Transporte TCP
- **WifiLanTransport:**
  - Android NSD/mDNS detecta candidatos de la red local. Un reto mutuo firmado y el cotejo de claves autentican el enlace antes de registrar el candidato.
  - Los sockets y ejecutores tienen límites. Un punto de acceso móvil puede servir de LAN si permite tráfico entre pares; un SSID compartido no garantiza conectividad.
  - Wi‑Fi Direct y el UDP remoto no son rutas activas de mensajería.

### 3.3 Internet (Wi-Fi y Datos Móviles) y Nodos Pasarela (Gateway / Data Mule)
- **InternetMeshBridge:**
  - Supervisión reactiva mediante `ConnectivityManager.NetworkCallback` diferenciando entre transporte Wi-Fi y Celular (Datos Móviles).
  - Integra un `PeerConnection` virtual en `MessageRouterMesh` que permite retransmitir paquetes de la red mallada hacia buzones relay remotos.
  - Solo funcionan en una red validada con relays `wss://` habilitados. Son elegibles los canales y destinatarios autorizados; la presencia del radar y las ubicaciones de encuentros quedan fuera del puente.

### 3.4 Diferenciación de Ámbitos de Red
- **Radar:** El mapa aplica reglas de cercanía cuando dispone de coordenadas. La detección BLE depende del alcance de radio; LAN indica una red compartida, sin inferir distancia física.
- **Mensajes directos:** El router intenta Wi‑Fi LAN y BLE antes del relay elegible. La aceptación del transporte no es una confirmación de entrega; la outbox espera el recibo del destinatario.
- **Comunidades:** Se sincronizan por malla; las privadas requieren membresía válida y clave de época. Los archivos grandes se transfieren por LAN.
- Para más detalles técnicos, consultar la [Guía Integral de Comunicaciones (COMUNICACION_MESH.md)](COMUNICACION_MESH.md).

---

## 4. Criptografía de Extremo a Extremo (E2EE)

### 4.1 Mensajes Directos (DM)
- **Par de Claves Asimétricas:** Generación de claves en Curva Elíptica `secp256r1` (P-256) mediante JCA nativo con almacenamiento en Android Keystore (`EncryptedSharedPreferences`).
- **Intercambio de Claves y Derivación:** Acuerdo asimétrico mediante `ECDH` (Elliptic Curve Diffie-Hellman) y derivación de clave simétrica de 256 bits mediante `HKDF-SHA256`.
- **Cifrado Simétrico:** `AES-256-GCM` (Galois/Counter Mode) con etiqueta de autenticación de 128 bits e IV aleatorio de 12 bytes por mensaje.
- **AAD Contextual:** `remitente|destinatario|chatId` — vincula el texto cifrado al canal específico; moverlo a otro chat invalida inmediatamente el tag GCM.
- **Indicador Visual:** Etiquetas `🔒 E2EE` / `⚠️ Sin clave` en la interfaz de usuario.
- **Uso de Base64 Estándar:** Empleo exclusivo de `java.util.Base64` (API 26+), garantizando portabilidad y testabilidad completa en JVM pura.

### 4.2 Autenticidad en la Malla Local
- **Paquetes firmados:** `PaqueteMesh.datosFirmados()` define la representación que verifica `MessageRouterMesh`. El cifrado de aplicación y la autenticación del enlace son controles separados.
- **Identificadores de pares:** Se coteja la identidad canónica y, cuando corresponde, sus alias reconocidos. Una clave observada por primera vez puede quedar provisional; los pines verificados se conservan.

---

## 5. Persistencia y Almacenamiento Local

- **Room (`AppLocalDatabase`, v12):** Registros de comunidades, entregas de claves, eventos, RSVP y cachés de pares. Las entradas recibidas de bitácora se identifican por cuenta local, autor e ID de publicación.
- **SQLite (`GestorOutboxLocal`, v7):** Historial y cola de mensajería por cuenta. El receptor confirma la persistencia antes de emitir el recibo de un directo; el emisor conserva el pendiente hasta recibirlo.
- **`ModuloLocal`:** Contenedor unificado de repositorios locales que provee acceso reactivo (`StateFlow` / `Flow`) y concurrente a todas las entidades.
- **Gestor de Medios (`AlmacenMediaPerfil`):** Almacenamiento local aislado para avatares y fotos con sanitización y compresión previa para no saturar el almacenamiento del dispositivo.
- **Señalización P2P para Llamadas:** La señalización de llamadas (oferta, respuesta y candidatos ICE) se transmite mediante paquetes serializables `SenalLlamada` sobre la malla BLE / LAN, prescindiendo totalmente de servidores intermedios de señalización.

---

## 6. Pruebas Unitarias y Calidad

La [guía de pruebas](../seguridad/PRUEBAS.md) distingue la cobertura JVM, las verificaciones instrumentadas y la matriz física. Entre las suites automatizadas:
- `ResolutorCicloDiaTest`: Verificación matemática de los límites horarios y ciclo día/noche.
- `GattFramerTest`: Reensamblado en orden, desorden, duplicados y descarte de corrupción.
- `GestorSesionLocalTemaTest`: Persistencia local de preferencias de tema.
- `CifradorE2eeTest`: Round-trip de cifrado/descifrado, validación de integridad y rechazo de claves no autorizadas.
- `MessageRouterMeshTest`: Tolerancia a fallos, TTL y protección contra ataques TOFU.
- `CommunityMeshSyncManagerTest`: Consistencia y validación criptográfica de operaciones distribuidas en el ledger.
- `BfsBotTest`, `EngineTest`, `ReplayTest`, `ResimulateTest`: Determinismo del motor del minijuego Miau Snake.
