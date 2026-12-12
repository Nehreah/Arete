# Guía Integral de Comunicaciones y Red Mallada Híbrida — Aréte

**Estado:** Canónico / Arquitectura v2  
**Licencia:** GNU General Public License v3.0  
**Stack de Red:** Kotlin puro (Dominio) + Android BLE GATT + Android NSD/mDNS + Sockets TCP/HTTP + Enlace Pasarela Internet (Wi-Fi / Datos Móviles)

---

## 1. Visión General: La Red Mallada Híbrida (Hybrid Mesh Network)

Aréte fue concebida bajo la filosofía **Local-First**, es decir, priorizando la soberanía de los datos, la ausencia de servidores centrales y la resiliencia absoluta ante apagones, censura o caída de infraestructura de telecomunicaciones.

Sin embargo, para garantizar una experiencia de comunicación fluida y ubicua, Aréte no se limita a un único medio físico, sino que opera como una **Red Mallada Híbrida Multi-Portadora**. Cada teléfono celular con la aplicación instalada actúa como un **nodo autónomo** capaz de enrutar, retransmitir y sincronizar información utilizando cualquier medio disponible en tiempo real:

```
                  ┌──────────────────────────────────────────────┐
                  │          SOBRE DE OPERACIÓN UNIFICADO        │
                  │   (Firmado y cifrado E2EE: agnóstico a red)   │
                  └──────────────────────┬───────────────────────┘
                                         │
        ┌────────────────────────────────┼────────────────────────────────┐
        ▼                                ▼                                ▼
┌───────────────┐              ┌──────────────────┐             ┌──────────────────┐
│ Bluetooth LE  │              │    Wi-Fi LAN     │             │     Internet     │
│  (GATT Mesh)  │              │ (NSD / Sockets)  │             │ (Wi-Fi / Datos)  │
│  10 a 80 m    │              │  Hasta cientos m │             │  Sin límite km   │
└───────┬───────┘              └────────┬─────────┘             └────────┬─────────┘
        │                               │                                │
        └───────────────────────┬───────┴────────────────────────────────┘
                                ▼
                 ┌─────────────────────────────┐
                 │    MessageRouter Central    │
                 │ (Deduplicación SHA-256/TTL) │
                 └─────────────────────────────┘
```

---

## 2. Tecnologías de Transporte Físico

### 2.1. Bluetooth Low Energy (BLE) y GATT Mesh

El transporte por Bluetooth Low Energy es la columna vertebral offline de Aréte. Permite la comunicación directa de dispositivo a dispositivo sin necesidad de emparejamiento (*pairing*), sin router y sin consumir saldo ni batería excesiva.

#### A. Publicidad y Descubrimiento Pasivo (`ProximityManagerBle`)
- **Balizas Efímeras (*Beacons*):** El dispositivo emite paquetes de anuncio BLE (`ScanRecord`) en los canales de publicidad estándar (37, 38 y 39).
- **Publicidad compacta:** Se usa el servicio BLE `0xFED0` y una carga compacta. El radar puede incorporar presencia visible firmada recibida por un enlace GATT entrante, incluso si no vio el anuncio del otro teléfono.
- **Escaneo Compartido:** Se utiliza un flujo frío compartido (`shareIn` / `WhileSubscribed`) para evitar el error `ADVERTISE_FAILED_TOO_MANY_ADVERTISERS` y los estrangulamientos de Android (máximo 5 reinicios de escaneo cada 30 segundos).

#### B. Servidor y Cliente GATT (`GattMensajeriaManager`)
- **Conexiones Punto a Punto:** Al detectar la presencia de otro dispositivo Aréte, se establece una conexión cliente-servidor GATT directa mediante su dirección MAC Bluetooth.
- **Fragmentación y Reensamblado (`GattFramer`):**
  - Dado que el MTU (Maximum Transmission Unit) en BLE varía típicamente entre 23 y 517 bytes, los mensajes más largos se fragmentan.
  - Cada fragmento lleva una cabecera binaria canónica de 7 bytes:
    $$\text{Cabecera} = [\text{msgId} : 3\text{B} \mid \text{totalFragmentos} : 2\text{B} \mid \text{indiceFragmento} : 2\text{B}] + \text{Payload}$$
  - El receptor valida la cuota de memoria ($\le 64\text{ KB}$ por mensaje), descarta fragmentos corruptos o duplicados, y limpia automáticamente sesiones incompletas tras 12 segundos sin actividad.

---

### 2.2. Wi-Fi de Red Local (Wi-Fi LAN)

Cuando dos o más dispositivos se encuentran conectados a la misma red Wi-Fi (en un campus universitario, una oficina, un hogar o un router comunitario sin acceso a internet):

#### A. Descubrimiento Zero-Config (`WifiLanTransport`)
- **mDNS / DNS-SD:** Android NSD anuncia y resuelve `_antired._tcp.`. La detección indica una red compartida, sin estimar distancia física.
- **TCP:** El receptor verifica la firma y la clave conocida del handshake entrante y el router valida por separado cada paquete mesh. La autenticación mutua de enlace con desafío está pendiente.

#### B. Transferencia Rápida de Archivos (`GestorArchivosLan`)
- Los archivos de comunidad se transfieren en tramas cifradas por Wi‑Fi LAN. El receptor verifica el SHA‑256 antes de sustituir el archivo local.

---

### 2.3. Wi-Fi Direct (P2P de Alta Velocidad)

Para intercambios masivos de datos en el campo o en áreas sin router:
- `WifiDirectController` permite negociar un grupo P2P Wi-Fi Direct.
- Uno de los teléfonos asume el rol de *Group Owner* (punto de acceso virtual) y los demás se conectan como clientes, habilitando un ancho de banda de decenas de megabits por segundo sin infraestructura externa.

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
- **Filtro estricto de 2 km:**
  - Las posiciones conocidas en el dispositivo se pueden evaluar mediante la fórmula de la distancia ortodrómica (**Haversine**):
    $$d = 2R \arcsin\left(\sqrt{\sin^2\left(\frac{\Delta \varphi}{2}\right) + \cos(\varphi_1)\cos(\varphi_2)\sin^2\left(\frac{\Delta \lambda}{2}\right)}\right)$$
  - Si $d > 2.000\text{ metros}$, el dispositivo, evento o lugar es **tajantemente ignorado** y no aparece en la pantalla de radar.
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
  - Si ambos amigos tienen internet, sus teléfonos se conectan a ese canal privado.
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

1. **Deduplicación por Hash Único (`opId`):**
   - Todo paquete recibido tiene un identificador inmutable:
     $$\text{opId} = \text{SHA-256}(\text{bytesDelSobre} \mathbin{\Vert} \text{bytesDeLaFirma})$$
   - El enrutador (`MessageRouterMesh`) mantiene una caché de deduplicación en memoria (5 minutos) y un registro persistente en SQLite (24 horas). Paquetes ya vistos se descartan en $\mathcal{O}(1)$.
2. **Límite de Saltos (TTL):**
   - Todo paquete comienza con un $\text{TTL} = 7$.
   - Cada nodo intermediario decrementa el TTL en 1 antes de retransmitir. Si llega a 0, el paquete muere y no se reenvía.
3. **Flooding Probabilístico y Jitter:**
   - La retransmisión no es inmediata: se introduce un retardo aleatorio (*jitter*) de entre 50 y 300 ms para desincronizar los chips de radio y prevenir colisiones electromagnéticas en el aire.
4. **Rate-Limiting por Token Bucket:**
   - Cada emisor tiene asignado un cubo de fichas (*Token Bucket*) con tasa de reposición de 10 tokens/segundo y ráfaga máxima de 30 tokens. Nodos maliciosos que intenten saturar la malla son silenciados automáticamente.
5. **Mitigación TOFU (Trust On First Use):**
   - La primera vez que se contacta a un nodo, se registra su clave pública asociada a su identificador. Si un atacante intenta suplantar al nodo presentando otra clave en la malla, el router emite una alerta `alertaClaveTofu` bloqueando el mensaje hasta que el usuario confirme si el contacto reinstaló su aplicación legítimamente.

---

## 6. Resumen de Flujo de Datos

```
[ Mensaje emitido ]
         │
         ▼
[ ¿Destinatario es Amigo? ] ─── SÍ ───> [ ¿Hay Internet? ] ─── SÍ ───> Enviar vía Internet (E2EE)
         │                                       │
         NO                                      NO ───> Enviar vía BLE GATT / Wi-Fi LAN
         │
         ▼
[ ¿Es Comunidad / Gaceta? ] ─── SÍ ───> Sincronizar por Internet + Propagar por BLE local
         │
         NO
         │
         ▼
[ Tráfico Cercanos / Radar ] ───> Filtrar: ¿Distancia ≤ 2 km?
                                            ├── SÍ ──> Mostrar en Radar / Reenviar en radio local
                                            └── NO ──> Descartar silenciosamente
```
