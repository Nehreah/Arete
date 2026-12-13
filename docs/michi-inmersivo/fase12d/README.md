# Fase 12D — canal privado de transporte (infraestructura parcial)

Base: Arete-main(1)(1).zip más los parches 00–12C, aplicados en orden. Aplicar el ZIP 12D en la raíz que contiene gradlew. No incluye directorio raíz adicional.

## Cambios
- Se reserva `michi-social-private-v1` como canal de control, no chat. Se intercepta antes del router general. La entrada no se emite en el flujo general ni se retransmite o guarda en el outbox; las tres rutas genéricas de salida lo rechazan.
- `MessageRouterMesh.abrirMichiPrivado` exige una sesión explícita con un propietario y contacto exactos, una política local de autorización vigente, pin ECDSA verificado sin conflicto y clave E2EE de origen verificado/oficial. No se crea confianza inicial en este canal. La sesión es revocable mediante su handle y se cierra en `reiniciar()`.
- `enviarMichiPrivado` reutiliza el E2EE v4 existente, firma el paquete cifrado y busca solo un peer local conectado cuya asociación de identidad esté autenticada. No hay fallback a Internet, difusión, cola ni reintento automático. El retorno true indica entrega al enlace, no aceptación de encuentro.
- La recepción comprueba destino exacto, identidad fijada, origen local autenticado, firma, frescura, cifrado y duplicados. No utiliza texto claro como alternativa.
- Sesión máxima 120 s, 16 tramas en total por sesión, 60 s de vigencia por trama, 4096 caracteres de contenido claro, 8192 de criptograma. Sin tolerancia a desfases de reloj por ahora.

## Estado y bloqueos
El canal está conectado al router, pero no existe aún llamador de producción que abra sesiones. Por ello **el envío de Michis sigue deshabilitado para el usuario**. No se han conectado la UI de aceptación, el codec de propuestas/recibos ni el coordinador 12C; la función de política debe comprobar amistad, bloqueo, primer plano, identidad de mascota y autorización actual. El transporte no otorga consentimiento bilateral. Hace falta vincular la sesión a un desafío fresco de ambas partes para impedir replay entre sesiones; la deduplicación de tramas en esta entrega es por sesión. El registro 12B/12C sigue siendo la autoridad para encuentros confirmados. La asociación de origen depende del mecanismo de autenticación ya existente en Areté; las pruebas en BLE y Wi-Fi físicos son necesarias. El canal nuevo no modifica los protocolos de otras funciones.

## Pruebas
- `bash tools/michi-inmersivo/verificar_fase12d.sh`: 60.263 comprobaciones de estructura y ciclo de vida en JVM (no criptografía ni radio).
- `bash tools/michi-inmersivo/verificar_fase12c.sh`: 79 comprobaciones de coordinador, con firmas reales y almacenamiento simulado.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: cinco mapas, 40 objetos, 119 contactos, 10 portales, 1009 casillas y 45 PNG.
- `bash gradlew :app:testDebugUnitTest --tests '*MichiPrivateChannelTest'`: bloqueado por UnknownHostException al descargar Gradle 9.5.0. La prueba nueva usa criptografía de la app y un peer simulado; no se ejecutó. No se certifica compilación Android.

## Próximo paso
12E: codec limitado a propuestas y recibos firmados, reto de sesión bilateral y adaptación al coordinador; después interfaz de aceptación/rechazo, vinculación a ciclo de vida, pruebas físicas en los dos transportes y revisión de revocación/replay. Mantener desactivada la función mientras falten esos controles.

Reversión: restaurar MessageRouterMesh.kt y FeatureFlags.kt de la base anterior y retirar los archivos nuevos de esta fase; no hay cambios de esquema ni datos migrados.
