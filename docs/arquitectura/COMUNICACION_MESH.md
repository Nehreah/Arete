# Guía Integral de Comunicaciones y Red Mallada Híbrida — Aréte

**Estado:** Canónico / Arquitectura v2  
**Licencia:** GNU General Public License v3.0  
**Stack de red:** Android BLE GATT, Android NSD/mDNS con sockets TCP y relays Nostr opcionales por WebSocket seguro.

---

## 1. Visión General: La Red Mallada Híbrida (Hybrid Mesh Network)

Aréte conserva el historial y la cola de salida en el teléfono y puede comunicarse por Bluetooth o Wi‑Fi local sin un servidor central.

Cada teléfono enruta, retransmite y sincroniza los paquetes según los enlaces disponibles y la política del canal:

```
                  ┌──────────────────────────────────────────────┐
                  │          SOBRE DE OPERACIÓN UNIFICADO        │
                  │       (Firma y cifrado según el canal)     │
                  └──────────────────────┬───────────────────────┘
                                         │
        ┌────────────────────────────────┼────────────────────────────────┐
        ▼                                ▼                                ▼
┌───────────────┐              ┌──────────────────┐             ┌──────────────────┐
│ Bluetooth LE  │              │    Wi-Fi LAN     │             │     Internet     │
│  (GATT Mesh)  │              │ (NSD / Sockets)  │             │ (Wi-Fi / Datos)  │
│ Alcance radio │              │   Red compartida │             │  Relay opcional  │
└───────┬───────┘              └────────┬─────────┘             └────────┬─────────┘
        │                               │                                │
        └───────────────────────┬───────┴────────────────────────────────┘
                                ▼
                 ┌─────────────────────────────┐
                 │    MessageRouter Central    │
                  │ (Deduplicación y saltos)    │
                 └─────────────────────────────┘
```

---

## 2. Tecnologías de Transporte Físico

### 2.1. Bluetooth Low Energy (BLE) y GATT Mesh

Bluetooth LE permite la comunicación local sin emparejamiento desde los ajustes del sistema y sin usar datos móviles. La autonomía y el alcance dependen del teléfono, la actividad y el entorno.

#### A. Publicidad y Descubrimiento Pasivo (`ProximityManagerBle`)
- **Balizas Efímeras (*Beacons*):** El dispositivo emite paquetes de anuncio BLE (`ScanRecord`) en los canales de publicidad estándar (37, 38 y 39).
- **Publicidad compacta:** Se usa el servicio BLE `0xFED0` y una carga compacta. El radar puede incorporar presencia visible firmada recibida por un enlace GATT entrante, incluso si no vio el anuncio del otro teléfono.
- **Escaneo Compartido:** Se utiliza un flujo frío compartido (`shareIn` / `WhileSubscribed`) para evitar el error `ADVERTISE_FAILED_TOO_MANY_ADVERTISERS` y los estrangulamientos de Android (máximo 5 reinicios de escaneo cada 30 segundos).

#### B. Servidor y Cliente GATT (`GattMensajeriaManager`)
- **Conexión autenticada:** El cliente GATT negocia el MTU y habilita notificaciones mediante CCCD. Después, un reto mutuo firmado vincula la identidad a la sesión.
- **Fragmentación y Reensamblado (`GattFramer`):**
  - Dado que el MTU (Maximum Transmission Unit) en BLE varía típicamente entre 23 y 517 bytes, los mensajes más largos se fragmentan.
  - Cada fragmento lleva una cabecera binaria canónica de 7 bytes:
    `[flags: 1B | messageId: U16 | fragmentIndex: U16 | totalFragments: U16] + carga`.
  - Emisor y receptor comparten límites de 64.000 bytes y 2.048 fragmentos por mensaje. El receptor descarta fragmentos inconsistentes e ignora duplicados; la sesión parcial caduca tras 12 segundos sin actividad.

---

### 2.2. Wi-Fi de Red Local (Wi-Fi LAN)

Cuando dos o más dispositivos se encuentran conectados a la misma red Wi-Fi (en un campus universitario, una oficina, un hogar o un router comunitario sin acceso a internet):

#### A. Descubrimiento Zero-Config (`WifiLanTransport`)
- **mDNS / DNS-SD:** Android NSD anuncia y resuelve `_antired._tcp.`. La detección indica una red compartida, sin estimar distancia física.
- **TCP:** El sondeo firmado con reto mutuo autentica al candidato antes de registrarlo. El router valida por separado los paquetes de la malla. Ambos teléfonos tienen que soportar el saludo de enlace.

#### B. Transferencia Rápida de Archivos (`GestorArchivosLan`)
- Los archivos de comunidad se transfieren por tramos cifrados de Wi‑Fi LAN. Se puede pedir el tramo que falta tras una interrupción; el receptor verifica el SHA‑256 antes de sustituir el archivo local.

---

### 2.3. Punto de acceso local

Un punto de acceso creado en Android puede proporcionar una LAN si permite el descubrimiento y el tráfico entre pares. El controlador experimental de Wi‑Fi Direct no está integrado como ruta del cliente.

---

### 2.4. Internet (Wi-Fi y Datos Móviles)

Con Internet validado y los relays habilitados en «Radar y red», `InternetMeshBridge` permite intercambiar mensajes cifrados con contactos cuyas claves ya se conocen. Enviar a un buzón de Internet no descubre desconocidos ni crea una red Wi‑Fi local.

#### A. Superación de CGNAT (Carrier-Grade NAT)
- En redes móviles o redes residenciales, los teléfonos no tienen direcciones IP públicas estáticas y las operadoras bloquean las conexiones entrantes directas.
- Aréte usa buzones de relevo Nostr por WebSocket seguro (`wss://`). Un relay puede observar la IP de conexión, el horario, las etiquetas de buzón, la frecuencia y el tamaño aproximado de las tramas. El contenido de los mensajes directos viaja cifrado.
- Un depósito aceptado deja el mensaje «Esperando recibo». El estado «Entregado» de un mensaje directo requiere un recibo firmado después de que el destinatario lo guarda.

#### B. Protección de Saldo y Batería
- «Solo texto en datos móviles» limita los envíos por relay a paquetes ligeros en redes medidas. Los archivos de comunidad siguen usando el enlace LAN.

---

## 3. El Rol de los Nodos Pasarela (*Gateways*) y Mulas de Datos (*Data Mules*)

Un par que recibe un paquete cifrado por BLE puede intentar reenviarlo a un buzón de Internet si habilitó los relays y conoce la clave del destinatario:

```
[ Celular A: Sin Internet ]  
         │  (BLE)
         ▼
[ Celular B: NODO PASARELA / MULA DE DATOS ]  (Tiene BLE + Datos Móviles / Wi-Fi)
         │  (Internet)
         ▼
[ Red Global / Buzón Relay ]  
         │  (Internet)
         ▼
[ Celular C: En otra ciudad ]
```

El teléfono del remitente conserva el mensaje pendiente. La retransmisión de un tercero es oportunista y no implica una copia persistente en ese teléfono ni confirma la entrega.

---

## 4. Diferenciación de los Tres Ámbitos de Comunicación

Para evitar la saturación de la malla y garantizar privacidad y orden, Aréte separa el flujo de información en **tres ámbitos de alcance claramente diferenciados**:

| Ámbito | Criterio de Enrutamiento | Límite Físico / Distancia | Transporte Típico | Privacidad / Cifrado |
|---|---|---|---|---|
| **1. Radar de Cercanos** | Anuncios locales y ubicación conocida | Hasta 2 km cuando hay coordenadas; alcance de radio en BLE | BLE y Wi‑Fi LAN | Invisible retira los anuncios de presencia |
| **2. Amistades (1-a-1)** | Identidad y clave conocida | Puede cruzar redes con relay | BLE o LAN; relay opcional | Cifrado E2EE (ECDH P-256 + AES-256-GCM + AAD) |
| **3. Comunidades y Gacetas** | Identificador y membresía de comunidad | Según enlaces y claves disponibles | Sincronización mesh; archivos por LAN | Firmas de autoridad y cifrado de época para comunidades privadas |

---

### 4.1. El Radar de Cercanos ($\le 2\text{ km}$)

- **Propósito:** Conocer personas del entorno físico inmediato, interactuar con mascotas Michi vecinas y descubrir eventos hiperlocales.
- **Distancia cuando se dispone de ubicación:**
  - Las posiciones conocidas en el dispositivo se pueden evaluar mediante la fórmula de la distancia ortodrómica (**Haversine**):
    $$d = 2R \arcsin\left(\sqrt{\sin^2\left(\frac{\Delta \varphi}{2}\right) + \cos(\varphi_1)\cos(\varphi_2)\sin^2\left(\frac{\Delta \lambda}{2}\right)}\right)$$
  - La cercanía geográfica usa un radio de 2 km. El alcance BLE y la pertenencia a una LAN se determinan por el enlace; LAN no mide cercanía física.
- **Protección contra rastreo:**
  - El usuario puede elegir su modo de visibilidad:
    * `VISIBLE`: Permite anunciar presencia local.
    * `APROXIMADA`: Reduce la precisión al mostrar ubicación de perfil.
    * `INVISIBLE`: Retira los anuncios de presencia; la comunicación que inicias puede identificarte al otro participante.

---

### 4.2. Amistades a Distancia (1 a 1)

- **Propósito:** Mantener conversaciones directas privadas con amigos de confianza sin importar en qué parte del mundo se encuentren.
- **Privacidad de ubicación:** El puente de Internet excluye radar y encuentros por canal. La posición del encuentro viaja cifrada por enlace local. El mapa puede hacer solicitudes de teselas de la zona que estás viendo.
- **Enrutamiento por Identidad:**
  - La conversación no está vinculada a una coordenada geográfica sino al par de identidades:
    $$\text{Canal} = \text{SHA-256}(\min(IK_A, IK_B) \mathbin{\Vert} \max(IK_A, IK_B))$$
  - Con Internet validado, relays habilitados y claves conocidas, el mensaje puede pasar por un buzón cifrado.
  - Si hay un enlace local disponible, el router lo intenta primero. Un cambio de red puede dejar un mensaje esperando recibo mientras la outbox vuelve a enviarlo.

---

### 4.3. Comunidades, Murales y Gacetas a Distancia

- **Comunidades Hiperlocales vs. Remotas:**
  - Existen comunidades circunscritas a un barrio o campus (cuyos anuncios solo viajan en el radio de 2 km).
  - Los dispositivos sincronizan inventarios y publicaciones mediante mesh. Las comunidades privadas requieren un registro de membresía y una clave de época; la entrega entre relays todavía está en validación.
- **Gacetas:**
  - Boletines o publicaciones compuestas distribuidas de forma periódica.
  - La capacidad de distribuir una gaceta depende del canal, la autorización y de que haya pares alcanzables.

---

## 5. Control de Inundación y Mitigación de Ataques en la Malla

Para evitar bucles infinitos (*broadcast storms*) y proteger a los dispositivos de ataques de denegación de servicio (DoS):

1. **Deduplicación por remitente e ID de paquete:**
   - `MessageRouterMesh` mantiene deduplicación temporal y valida la firma y antigüedad del paquete. El receptor de un DM compara con la copia almacenada y puede reenviar el recibo de un duplicado idéntico sin agregar otra fila de historial.
   - El `opId` criptográfico pertenece al [registro de operaciones de comunidad](PROTOCOLO_COMUNIDADES_V1.md), que es distinto del ID de un mensaje de la malla.
2. **Límite de Saltos (TTL):**
   - El TTL por defecto es 7; los protocolos de enlace directo, como los encuentros, pueden limitarlo a 1.
   - Cada nodo intermediario decrementa el TTL en 1 antes de retransmitir. Si llega a 0, el paquete muere y no se reenvía.
3. **Flooding Probabilístico y Jitter:**
   - La retransmisión de, por ejemplo, un paquete recibido de un vecino usa una probabilidad según la densidad de pares y un retardo de 20 a 120 ms.
4. **Rate-Limiting por Token Bucket:**
   - El tráfico normal de un enlace de entrada está limitado por un *token bucket* de 15 fichas/s y ráfaga de 40. Algunos protocolos de juego usan un presupuesto separado.
5. **Mitigación TOFU (Trust On First Use):**
   - La primera vez que se contacta a un nodo, se registra su clave pública asociada a su identificador. Si un atacante intenta suplantar al nodo presentando otra clave en la malla, el router emite una alerta `alertaClaveTofu` bloqueando el mensaje hasta que el usuario confirme si el contacto reinstaló su aplicación legítimamente.

---

## 6. Resumen de Flujo de Datos

```
[ DM guardado ] → Wi-Fi LAN → BLE → relay elegible si las rutas locales no aceptan
   ├─ Sin enlace: Pendiente, con reintentos
   ├─ Enlace acepta: Esperando recibo
   └─ Recibo firmado tras guardar en destino: Entregado

[ Radar ] → anuncios locales; Internet no descubre personas cercanas
[ Encuentro confirmado ] → ubicación cifrada por BLE o Wi-Fi LAN
[ Comunidad ] → sincronización por malla; audiencia según membresía y claves
```

Ver resultados y límites observados en el [plan de pruebas de campo](../seguridad/auditoria/PLAN_IMPLEMENTACION_AUDITORIA.md#matriz-de-validación-y-medición).
