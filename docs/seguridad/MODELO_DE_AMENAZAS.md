# Modelo de Amenazas y Seguridad — Aréte

Este documento describe las defensas y los límites de Aréte. La red local no depende de un servidor central; si se habilita el relay por Internet, el proveedor puede observar metadatos de conexión aunque el contenido privado vaya cifrado.

---

## 1. Capas del Sistema y Mecanismos de Seguridad

### Capa 1 — Cifrado Extremo a Extremo (E2EE) en Mensajería Privada

**Formato de mensaje:** `ENC:v4:<chatId>:<iv_b64>:<ciphertext_b64>`

**Mecanismo:**
- Negociación de secretos compartidos mediante **ECDH P-256**.
- Derivación de clave simétrica de 256 bits mediante **HKDF-SHA256** con contexto versionado.
- Cifrado autenticado mediante **AES-256-GCM** con vector de inicialización (IV) aleatorio de 12 bytes generado con `SecureRandom`.
- **Datos Asociados Autenticados (AAD):** `remitente|destinatario|chatId` — vincula criptográficamente el texto cifrado al canal específico, impidiendo la inyección o reutilización de paquetes entre distintas conversaciones.
- Almacenamiento seguro de claves privadas locales en el **Android Keystore** y almacenamiento protegido de la app.

**Amenazas Mitigadas:**
| Amenaza | Vector de Ataque | Mitigación Implementada |
|---|---|---|
| **Intercepción pasiva** | Nodos de relevo en la malla o atacantes en el espectro de radio leyendo el tráfico. | AES-256-GCM indescifrable sin la clave privada del destinatario. |
| **Ataque de repetición / Replay entre chats** | Un atacante copia un paquete cifrado de un chat y lo inyecta en otro. | Fallo del tag GCM debido a que el AAD incluye el `chatId` unívoco. |
| **Manipulación de contenido** | Modificación de bits en tránsito a través de saltos intermedios. | Rechazo inmediato del paquete por fallo de autenticación GCM. |

---

## 2. Capa 2 — Integridad y Autenticidad en la Malla Mesh (BLE / Wi-Fi LAN)

**Mecanismo:**
- **Paquetes mesh:** Los paquetes ordinarios usan ECDSA P-256 sobre los campos de `PaqueteMesh.datosFirmados()`. Las tramas rápidas de juego pueden usar HMAC de sesión. GATT y LAN autentican por separado el enlace con retos mutuos.
- **Repetición y deduplicación:** El router verifica antigüedad e identifica paquetes por remitente e ID. En un DM, el receptor puede volver a confirmar una copia idéntica guardada, sin duplicar el historial.
- **Límite de Saltos (TTL):** Campo TTL decrementado en cada retransmisión para evitar tormentas de difusión en la malla.
- **Framing Seguro (`GattFramer`):** Control de flujo en fragmentación BLE con longitud máxima estricta para evitar desbordamiento de búfer o ataques de denegación de servicio (DoS).

**Amenazas Mitigadas:**
| Amenaza | Vector de Ataque | Mitigación Implementada |
|---|---|---|
| **Suplantación de nodo** | Emisión de paquetes falsificando el ID de otro usuario. | Validación de firma ECDSA previa al procesamiento o enrutamiento. |
| **Tormenta de broadcast (DoS)** | Bucles infinitos de paquetes en la malla. | Deduplicación por remitente e ID del paquete y decremento del TTL (7 por defecto). |
| **Desbordamiento de memoria** | Envío de fragmentos BLE corruptos o infinitos. | Búfer con límite de tamaño estricto en `GattFramer` y caducidad de reensamblado. |

---

## 3. Capa 3 — Identidad Soberana y Modelo de Confianza (TOFU)

**Mecanismo:**
- **Cero Dependencia de Terceros:** No existen registros centrales, números de teléfono ni correos electrónicos. La identidad de cada nodo es su propio par de claves criptográficas asimétricas.
- **Trust On First Use (TOFU):** El primer intercambio de claves públicas entre dos nodos se asocia a su huella digital (`peerId`). Si un nodo intenta reemplazar silenciosamente la clave de una identidad ya conocida sin prueba criptográfica de rotación válida, la actualización es rechazada para prevenir ataques de intermediario (*Man-in-the-Middle*).
- **Huella Visual y QR:** Verificación presencial o fuera de banda mediante código QR de huella criptográfica.

**Amenazas Mitigadas:**
| Amenaza | Vector de Ataque | Mitigación Implementada |
|---|---|---|
| **Intermediario en el primer contacto** | Un nodo intermedio sustituye una clave durante el descubrimiento inicial. | TOFU fija la primera clave como provisional. Verificar la huella por otro medio permite detectar la sustitución. |
| **Acceso al dispositivo** | Otra persona usa la sesión local o accede a la frase de recuperación. | Bloqueo de pantalla de Android y protección de claves locales; el cliente no presenta una contraseña separada al reabrir la sesión. |

---

## 4. Capa 4 — Privacidad Geográfica y Discreción en Radar

**Mecanismo:**
- **Tres Modos de Visibilidad:**
  - `VISIBLE`: Permite anunciar la presencia en la red local.
  - `APROXIMADA`: Reduce la precisión de una posición de perfil compartida.
  - `INVISIBLE`: Retira anuncios de presencia BLE y LAN. Una interacción iniciada explícitamente puede identificar al emisor.
- **Mapa y encuentros:** OpenStreetMap puede observar IP y área de las teselas solicitadas. Invisible pausa las descargas en línea. Los encuentros confirman a ambos participantes antes de compartir posición por enlace local cifrado y estiman la ruta sin OSRM por defecto.

---

## 5. Capa 5 — Almacenamiento Local y Sanitización

**Mecanismo:**
- Historial y claves en el almacenamiento privado del dispositivo, con protección adicional de Keystore para claves y secretos. Esto no equivale al cifrado independiente de toda base, preferencia o archivo multimedia.
- `allowBackup="false"` declarado en el `AndroidManifest.xml` para impedir extracción involuntaria en copias de seguridad en la nube de Google Drive / Android Backup.
- Caducidad automática de estados y bitácoras efímeras a los 7 días para minimizar la huella de datos persistida.
- Sanitización de contenido multimedia (límites de tamaño en Base64 e imágenes escaladas para prevenir agotamiento de memoria).

Para conocer el estado de validación y los riesgos todavía abiertos, ver el [índice de auditoría](../auditoria/README.md).
