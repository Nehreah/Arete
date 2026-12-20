# Política de Privacidad de Aréte

**Última actualización:** 20 de diciembre de 2026 · **Versión:** 3.1 (Local-First / P2P)

---

## 1. Quiénes somos y alcance de esta política

**Aréte** es una aplicación móvil de red social, mensajería táctica y coordinación comunitaria libre y descentralizada para Android, licenciada bajo la **GNU General Public License v3.0 (GPL-3.0)**.

- **Proyecto:** Aréte Open Source Project (Comunidad de Software Libre)
- **Licencia:** GNU General Public License v3.0 (GPL-3.0) — Software 100% Libre
- **Canal oficial de distribución:** F-Droid / Repositorio libre de código abierto

Aréte procesa tus datos en el dispositivo y no opera un servidor central para cuentas, historial o telemetría. Los relays opcionales y el proveedor de teselas pueden observar los datos de conexión descritos aquí.

---

## 2. Principio Soberano: Cero Servidores Centrales, Cero Telemetría

1. **Almacenamiento en el dispositivo:**
   La app conserva identidad, historial y preferencias en el almacenamiento privado de Android, con base de datos Room cifrada mediante **SQLCipher** y copias de seguridad del sistema deshabilitadas en el manifiesto. Las claves de época, la frase de recuperación y los medios locales sensibles cuentan con protección respaldada por **Android Keystore**. Un destinatario puede conservar copias del contenido que compartes con él.
2. **Comunicaciones Directas Peer-to-Peer (P2P):**
   Bluetooth Low Energy y Wi‑Fi LAN permiten intercambiar datos directamente entre teléfonos. Si habilitas los relays comunitarios en «Radar y red», Aréte puede depositar sobres cifrados en relays Nostr externos. Los relays pueden registrar IP, horarios, etiquetas y tamaño aproximado de los sobres.
3. **Cero Rastreo, Cero Analítica y Cero Publicidad:**
   Aréte no incluye bibliotecas ni SDKs de analítica, telemetría, publicidad ni servicios de seguimiento (cumplimiento estricto de las directrices de inclusión de F-Droid).
4. **Cifrado Extremo a Extremo (E2EE):**
   Los mensajes directos se cifran mediante ECDH P-256 y AES-256-GCM. Tu clave privada permanece en el dispositivo. El PTT en vivo del canal público es audible para sus participantes y no está cifrado como un mensaje directo.

---

## 3. Permisos del Dispositivo y Finalidad Estricta

Aréte solicita únicamente los permisos indispensables para la operación de la red de malla local:

- **Bluetooth (BLE - Escaneo, Anuncio y Conexión):** Requerido para descubrir otros dispositivos cercanos con Aréte y transmitir paquetes directamente a través de la red mesh sin necesidad de internet.
- **Ubicación (GPS nativo):** Se usa para situarte en el radar. El mapa puede solicitar teselas de OpenStreetMap: el proveedor recibe la zona de las teselas y la IP. Las rutas de encuentros se estiman localmente por defecto, sin enviar sus puntos a OSRM; los participantes pueden compartir posición cifrada por BLE o Wi‑Fi local durante el encuentro activo.
- **Wi-Fi / Red Local:** Necesario para el transporte LAN local de alta velocidad entre dispositivos conectados a la misma red local o punto de acceso móvil.
- **Cámara y Micrófono:** Requeridos exclusivamente cuando tú decides tomar fotos de perfil o participar en llamadas de audio/video y notas de voz P2P.
- **Servicio en Primer Plano:** Permite mantener viva la recepción de paquetes de malla BLE mientras la aplicación está en segundo plano.

---

## 4. Gestión de Identidad y Frase de Recuperación

1. **Generación Local Soberana:**
   Tu identidad no depende de correos electrónicos, números de teléfono ni identificadores de cuentas remotas. Se genera localmente mediante una frase mnemotécnica de 12 palabras (estándar BIP-39) y claves elípticas.
2. **Cifrado de la Frase Maestra y Acceso Local:**
   Tu frase de recuperación se guarda en almacenamiento cifrado protegido por Android Keystore. La aplicación reabre la identidad local directamente sin pantalla de contraseña propia, por lo que la protección de acceso físico depende del bloqueo de pantalla del sistema (PIN, patrón o biometría). La frase permite restaurar la identidad; no restaura el historial ni las preferencias locales.

---

## 5. Control de Visibilidad y Privacidad

- **Visible:** Permite anunciar tu presencia en el radar local.
- **Aproximada:** Reduce la precisión de las coordenadas cuando se comparte una posición de perfil.
- **Invisible:** Retira los anuncios de presencia BLE y LAN y pausa la descarga de teselas en línea. Una interacción que tú inicies puede identificarte ante el destinatario.

---

## 6. Eliminación y Portabilidad de Datos

Desde **Perfil → Ajustes → Cuenta → Eliminar cuenta y datos**, Android detiene la app y borra su almacenamiento privado. Desinstalar también elimina los datos locales de la app. Estas operaciones no eliminan copias que otras personas hayan guardado ni los registros de conexión que mantengan servicios externos.

---

## 7. Estándares de Seguridad Infantil y Convivencia Comunitaria

1. **Tolerancia Cero ante CSAM/CSAE:** Aréte prohíbe de forma absoluta e incondicional cualquier contenido de abuso o explotación infantil.
2. **Mecanismos de Bloqueo y Denuncia:** Dentro de la aplicación, cada usuario dispone de herramientas para bloquear de forma inmediata a cualquier par. El envío de reportes solo está disponible para reportar miembros en comunidades y eventos: allí el reporte se guarda localmente y se intenta entregar por la red P2P a los administradores o moderadores del espacio, que pueden retirar contenido o miembros. En perfiles, mensajes, chats y murales el envío de reportes no está disponible. No existe un servicio central de reportes ni se garantizan plazos de respuesta. Ante casos de abuso o explotación infantil, acude a las autoridades y organismos oficiales de protección infantil.

---

## 8. Licencia, Contacto y Código Abierto

Aréte es Software Libre disponible para auditoría, modificación y redistribución bajo los términos de la **GNU General Public License v3.0**.

- **Código fuente:** [Repositorio de código abierto de Aréte](https://github.com/Nehreah/Arete) para Android (F-Droid).
- **Contacto del proyecto:** no existe un canal central de moderación ni un correo de reportes; para asuntos del código abierto usa el gestor de issues del repositorio. El borrado de datos locales se realiza desde la propia aplicación.
