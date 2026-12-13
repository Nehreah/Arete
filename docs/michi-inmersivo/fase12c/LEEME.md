# Fase 12C — Coordinador de recepción e historial social

Aplicar después de 12B. Extraer en la raíz (junto a gradlew). Parche diferencial; no sustituye los anteriores. No habilita tráfico de red ni solicita nuevos permisos.

## Cambios
- `MichiSocialSession`: cola en memoria de hasta ocho propuestas firmadas, una por propietario; aceptación explícita, rechazo, caducidad, cierre y revalidación de confianza. No hay reenvío automático. Hasta 64 marcadores terminales por sesión, eliminados al vencer. El registro persistente sigue limitando duplicados y frecuencia de encuentros confirmados.
- `MichiSessionReceiver`: adaptador interno para usar el mutex y la escritura confirmada de `PetRepositoryLocal`. Requiere confianza externa verificable, firmas y consentimiento; no está suscrito a paquetes ni expuesto a una UI de aprobación.
- El chat consulta únicamente el número de encuentros firmados del Michi actual durante los últimos 30 días. No revela identificadores, claves, textos privados ni historiales de terceros. Si el almacén es ilegible o el reloj retrocede, no afirma conocer el historial. Resultado temporal, excluido del historial conversacional. El control «Borrar encuentros» elimina recibos locales manteniendo marcadores anti-repetición; no borra registros de otro dispositivo.
- Prueba de persistencia de 12B ampliada con consulta y borrado por chat (pendiente de ejecución Android/Robolectric).

## Garantías y límites
- No se genera recibo de respuesta antes de que el adaptador confirme el guardado. Si se cierra la sesión antes del inicio de escritura, se rechaza; si la escritura ya terminó, no se revierte, pero se suprime la respuesta cuando se detecta revocación. No hay transporte real ni garantía distribuida de atomicidad. Las comprobaciones JVM emplean criptografía real y almacén en memoria, sin Android.
- El futuro transporte debe verificar claves vinculadas a cuentas y mascotas, amistad, bloqueos, consentimiento remoto y sesión activa independientemente del contenido recibido; no aceptar indicadores de confianza del propio paquete. Debe cerrar la sesión al perder el primer plano o cambiar de usuario/personaje. El router general no satisface por sí solo esos requisitos; no se modifica en este parche.
- Pendientes: canal privado autenticado, emisor, entrega y confirmación entre dos dispositivos, UI de aceptación/rechazo y validación Android, incluyendo tamaños del diálogo. No se declara terminada la fase 12.

## Validación
Desde la raíz: `bash tools/michi-inmersivo/verificar_fase12c.sh`; consultar archivos de resultados. La ejecución de Gradle no logró descargar su distribución por DNS. Sin APK ni prueba de UI. El nuevo script usa una anotación de serialización de prueba, no la implementación Android.
