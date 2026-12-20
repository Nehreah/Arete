# Auditoría de comunicaciones y reconexión — Aréte

Revisión de código del árbol de trabajo. Los hallazgos describen el comportamiento implementado; la frecuencia de los fallos, el consumo y las latencias requieren teléfonos. La [matriz del candidato firmado](PLAN_IMPLEMENTACION_AUDITORIA.md#verificación-final-con-dos-teléfonos-del-release-con-r8) sigue siendo la puerta de publicación.

## Comportamiento actual

- **LAN:** DNS-SD descubre pares; el transporte valida un reto mutuo firmado y comprueba la clave conocida antes de registrar la ruta. Los juegos reutilizan un flujo TCP persistente separado del canal normal, sin esperar un ACK por cada trama. Un envío rápido exitoso confirma una escritura local, no que el juego remoto haya aplicado el estado.
- **BLE:** GATT distingue detección y sesión autenticada. Mantiene colas acotadas y permite solicitar prioridad temporal para interacción en tiempo real. La detección en «Cercanos» no implica que ya exista un enlace utilizable.
- **En automático:** el router ordena LAN antes de BLE para un destinatario. Si un teléfono tiene ambas radios y el otro solo BLE, BLE es la única ruta local posible. Si no comparten ninguna radio, amistad, encuentros y juegos locales deben indicar que no hay ruta. Solo los DMs y sus recibos usan el relay como alternativa.
- **Relay:** el cambio de red validada despierta la consulta activa. La cadencia normal sigue en 8 s por Wi‑Fi y 12 s por datos. La confirmación al relay ocurre al consumir o persistir, y se distingue del recibo «Entregado» del destinatario.

## Hallazgos y correcciones propuestas

| Prioridad | Hallazgo verificable | Cambio y criterio |
| --- | --- | --- |
| Alta | [WifiLanMeshBridge](../../../core/data/src/main/kotlin/com/renea/arete_social/data/network/wifi/WifiLanMeshBridge.kt) programa un reinicio global con `onAvailable` y `onLost`. El reinicio incrementa la generación, cierra sockets y retira todos los pares LAN; la generación ya descarta trabajo obsoleto. [WifiLanTransport](../../../core/data/src/main/kotlin/com/renea/arete_social/data/network/wifi/WifiLanTransport.kt) crea sockets salientes sin fijar explícitamente un `Network`. Con hotspot, VPN o varias redes, un callback por sí solo no prueba qué interfaz cambió ni cuál alcanzará al par. | Hacer explícita la red/interfaz que posee las rutas y reiniciar únicamente las afectadas; mantener el descarte por generación. Comprobar asociación de NSD y sockets antes de cambiar selección en Android. Si la ruta local de un par sigue sana, conservarla ante cambios ajenos; si cambia realmente, reautenticar y redescubrir. Mantener la VPN del sistema para relay. |
| Alta | [RepositorioMensajesHibrido](../../../app/src/main/java/com/renea/arete_social/data/mesh/RepositorioMensajesHibrido.kt) vuelve a intentar la outbox al cambiar el **conteo** de pares y con un respaldo cada 5 s. Cambiar la ruta de un contacto puede dejar el mismo conteo y no despertar el envío de inmediato. | Señal de ruta utilizable por destinatario y generación, con un solo trabajo de reintento por destinatario. Conservar el respaldo periódico, los IDs persistidos y la confirmación del receptor. Medir desde que la ruta está lista hasta que se reintenta, incluso con conteo constante. |
| Alta | [CanalLocalJuegoMichi](../../../feature/juegos/src/main/kotlin/com/renea/arete_social/feature/juegos/mesh/CanalLocalJuegoMichi.kt) podía recurrir a difusión local y considerar exitoso el envío aunque solo lo aceptara un tercero. `firmarPaquete` autentica el contenido; [ProteccionMesh](../../../app/src/main/java/com/renea/arete_social/data/mesh/ProteccionMesh.kt) no exige un sobre por el solo hecho de ser un canal de juego. El canal privado experimental de intercambio Michi usa otro contrato. | El envío de juego se restringió a rutas autenticadas del destinatario: LAN primero y BLE si LAN falla; el router rechaza los caminos de difusión y relay para ese tráfico. El éxito sigue significando «enviado al enlace». Falta verificar con tres teléfonos y medir la sobrecarga antes de añadir un cifrado negociado de contenido. |
| Media | [MessageRouterMesh](../../../app/src/main/java/com/renea/arete_social/data/mesh/MessageRouterMesh.kt) toma candidatos ordenados y espera el resultado de cada envío. Una ruta LAN aún registrada pero degradada puede demorar la alternativa BLE. Preparar siempre ambos enlaces también tiene un coste. | Medir por ruta: intentos de apertura, tiempo hasta autenticación, fallos recientes y tiempo hasta envío. Si los datos lo justifican, usar un presupuesto acotado por clase de tráfico y preparar BLE al degradarse LAN, con enfriamiento y una sola negociación por par. Reusar el ID al cambiar de ruta; reservar la difusión para protocolos que la necesiten. |
| Media | LAN separa el flujo rápido, pero ambos tipos de tráfico acaban en un ingreso LAN común; una saturación puede demorar control o cerrar el flujo rápido. BLE comparte una radio y los fragmentos de medios pueden aumentar la espera. | Medir ocupación y descartes por clase. Reservar capacidad para control y recibos, conservar el último estado reemplazable de un juego y mantener las transferencias grandes acotadas y reanudables. Probar con y sin carga antes de ajustar tamaños o frecuencias. |

En encuentros ya existe recuperación por BLE prioritario, espera de hasta 6 s y un reintento con el mismo ID. Sirve como referencia para el contrato de ruta local; un giro vencido de Snake y un DM pendiente tienen plazos y garantías diferentes.

## Matriz de medición

Hacer las corridas en ambos sentidos y distinguir arranque en frío de enlace ya autenticado:

| Escenario | Qué verificar |
| --- | --- |
| Solo BLE; solo LAN sin Internet | «Cercanos», DMs y recibos, amistad, encuentros e invitaciones. Repetir con primer plano, segundo plano y pantalla apagada cuando corresponda. |
| **Wi‑Fi + BLE ↔ solo BLE** | BLE común, una entrada por persona, sin espera de LAN para un par que no tiene LAN. Repetir cambiando quién inicia. Contrastar con solo Wi‑Fi ↔ solo BLE, sin ruta local. |
| Misma LAN → otra LAN → vuelta; hotspot en ambos roles; red de invitados | Invalidar la ruta antigua, redescubrir y autenticar al volver. La red con aislamiento entre clientes debe mostrar falta de ruta. Si BLE sigue listo, medir la conmutación mientras hay cola. |
| Wi‑Fi validada ↔ datos; portal cautivo; VPN activa | Separar conectividad LAN de disponibilidad del relay. Verificar recuperación de DM/recibo, conservación del ID, sin duplicados y con la VPN respetada. |
| Pérdida durante autenticación, socket, reintento y transferencia | Repetir con radios, permisos, proceso y sesión de cuenta. La generación anterior se invalida, y reconectar no reactiva estados de la cuenta saliente. |
| Tercer teléfono y carga de medios | Comprobar destino y permisos bajo cambio de rutas, ausencia de publicaciones privadas en el tercero y progreso de mensajes, recibos y estado del juego mientras se transfieren medios. |

Registrar modelo/Android, radios, red y variante, número de muestras y p50/p95 de detección, autenticación, recuperación, llegada visible y recibo. Añadir pérdidas, duplicados, reintentos, bytes por transporte y ocupación de colas. Comparar consumo en corridas equivalentes en reposo, con reconexiones y bajo carga. Para compartir diagnósticos usar métricas agregadas, sin claves, direcciones ni contenido; para latencia en un solo dispositivo usar reloj monotónico. Las demoras de extremo a extremo entre dispositivos requieren una referencia común (por ejemplo vídeo de ambas pantallas).

Validar con el mismo APK firmado usado para las pruebas de [fluidez de Miau Snake](FLUIDEZ_MIAUSNAKE.md). No hay resultados físicos en esta revisión.

**Regresión dirigida del árbol auditado:** 102 pruebas JVM en 13 suites, sin fallos ni omisiones, entre LAN, GATT, router, relay, encuentros y Snake. No mide radios, consumo ni tiempos de conmutación.

**Envío de juegos por destinatario:** pasaron 61 pruebas JVM en siete suites. La regresión del router comprueba que un tercero, un relay y un enlace BLE aún sin autenticar no reciben la partida, y que se pasa de LAN a BLE autenticado cuando falla el envío por LAN.

**Resultados tardíos de LAN:** cada conexión registrada pertenece a una sola instancia de ruta. Al reemplazarla se reinicia su contador de fallos; un envío, sondeo o cierre de la conexión anterior no retira ni penaliza la nueva. Pasaron 96 pruebas JVM en 17 suites. Queda medir la recuperación con corte real y reducir los reinicios globales por cambios de red ajenos a la ruta.

**Avisos de red y outbox:** los avisos Wi‑Fi repetidos se agrupan. El puente compara las redes, interfaces y prefijos actuales con los del transporte antes de reiniciar; los cambios reales aún reinician el puente compartido. Registrar una ruta local autenticada despierta los mensajes directos elegibles de esa cuenta y destinatario aunque el conteo de pares no cambie. Se mantienen la espera entre intentos, los IDs persistidos y el respaldo periódico. Los grupos y el relay conservan su recorrido. Pasaron 84 pruebas JVM en 15 suites y compiló la instrumentación Android.
