# Fase 21B — Identificación privada y disponibilidad social

Base exacta: Arete-main original + acumulativo 00–16 + 17, 18, 19, 20 y 21A. Extraer en la raíz que contiene gradlew. No volver a aplicar parches anteriores sobre esta entrega.

## Implementación
- `MichiIdentitySession`: identificación de ambos gatos sin consultar identificadores privados en perfiles públicos. Cuatro tramas firmadas, con separación de dominio de firmas, codificación canónica, límite de 2048 caracteres, destinatario exacto, dos desafíos aleatorios de 128 bits, caducidad de 60 segundos y revocación terminal. HELLO y CHALLENGE no contienen personaje ni nacimiento; PROOF e IDENTITY solo los transmiten tras validar un desafío fresco de la contraparte. No hay persistencia ni recompensas en la identificación.
- `MichiIdentifiedExchange`: punto de integración experimental, sin llamada desde la interfaz. Mantiene un único handle del canal cifrado, entrega la identidad autenticada al coordinador 21A y reutiliza sus comprobaciones y transacciones. El canal de 120 segundos y 16 tramas sigue siendo el límite total; la identificación no lo renueva. El llamador debe validar amistad, bloqueos, primer plano, consentimiento explícito y ciclo de vida de la pantalla de forma continua. No activar con una autorización permanente o una instantánea de perfil. No se han ejecutado pruebas del adaptador Android; verificar también concurrencia, cierre y semántica de envío del transporte físico antes de activarlo.
- `michiPeerReady` y `exchangeCandidates`: consulta sin envío ni descubrimiento adicional, con claves de firma/cifrado verificadas, enlace local autenticado, amistad aceptada, perfil público vigente y bloqueos. La lista es una pista de disponibilidad local, no consentimiento ni prueba de identidad remota. No garantiza revocación remota instantánea. Máximo cinco candidatos por consulta, con vencimiento de hasta 20 s.
- Chat > Conexión social: pantalla temporal de solo lectura, actualizable, sin abrir sesiones, sin selección activa de destinatario ni envío. No guardar nombres/identificadores en historial. Cierre del chat al pasar a segundo plano se conserva.

## Validación ejecutada
`bash tools/michi-inmersivo/verificar_fase21b.sh` — 2042 comprobaciones con ECDSA real, incluidas 1000 entradas aleatorias malformadas (dos comprobaciones cada una), repetición de desafíos, claves incorrectas, revocación, vencimiento, destinatario manipulado y paso al coordinador 21A con recibos idénticos en almacenes simulados. Regresión 21A: 84 comprobaciones. Auditoría: 5 mapas, 40 objetos, 1009 casillas, 119 contactos, 10 portales, 45 PNG. Gradle intentado: UnknownHostException services.gradle.org antes de compilar. No se certifica compilación Android ni transporte, persistencia física o interfaz.

## Pendientes de 21
Interfaz de selección y autorización bilateral real, actualización continua de permisos, cierre inmediato del handle al salir, verificación de rol, aceptación/rechazo de propuestas, pruebas instrumentadas y pruebas físicas BLE/Wi-Fi con dos dispositivos. El adaptador permanece sin activación automática ni desde la UI. La pantalla de disponibilidad no permite enviar mensajes. No afirmar que la comunicación real esté habilitada.

## Reversión
Restaurar los cuatro archivos modificados desde la base fase 21A; eliminar exclusivamente los archivos nuevos de este parche. No borrar datos locales. Revisar cambios locales antes de sobrescribir.
