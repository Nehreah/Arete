# Fase 12E — Protocolo de sesión y puente de recepción (parcial)

Base: Arete-main(1)(1).zip + fases 00–12D en orden. Descomprimir en la raíz que contiene gradlew. Todos los archivos de este parche son nuevos; no se reemplaza código previo ni se modifica el esquema de persistencia.

## Implementación
- `MichiSocialWire`: codificación canónica acotada a 4096 caracteres, Base64 URL sin relleno, versión 1 y cuatro tipos de trama (HELLO, REPLY, PROPOSAL, RECEIPT). Rechaza campos adicionales, valores fuera de rango, formatos no canónicos y tipos desconocidos. Sin texto libre ni indicadores de autorización provenientes de la red.
- `MichiWireSession`: desafío aleatorio de 128 bits de cada participante, firma de cada trama que vincula ambos personajes y sus propietarios, desafíos y contenido. Una propuesta por sesión, sin reintentos ni respuestas autónomas. Sesión máxima 120 segundos; propuesta válida hasta 60 segundos. Revocación o retroceso del reloj cierra la sesión. Una propuesta de una sesión anterior no es válida con el nuevo desafío.
- `MichiWireReceiver`: puente hacia `MichiSessionReceiver` y `PetRepositoryLocal`. Presenta propuestas verificadas, permite rechazo y aceptación explícita, y solo obtiene la trama de recibo desde el resultado exitoso del coordinador de guardado. Un recibo recibido por el iniciador es una confirmación remota verificada, no una escritura local.

## Contrato para la futura integración
El llamador debe proporcionar claves de identidad verificadas, identidad actual de ambas mascotas y una política local `permitted` que compruebe amistad, bloqueos, consentimiento para abrir el canal, sesión de usuario, primer plano e identidad vigente. Nunca derivar esos permisos de la trama. La propuesta firmada acredita intención remota específica; el coordinador requiere aceptación local explícita. Enlazar el cierre del adaptador y del canal 12D al ciclo de vida; no reenviar tramas por el router genérico. La UI debe distinguir recepción de propuesta, aceptación local guardada, recibo remoto verificado y fallo de entrega. No reintentar automáticamente si se desconoce el estado remoto.

## Verificación ejecutada
- `bash tools/michi-inmersivo/verificar_fase12e.sh`: 3063 comprobaciones (firmas ECDSA reales, transporte y escritura simulados; incluye 3000 entradas malformadas).
- `bash tools/michi-inmersivo/verificar_fase12c.sh`: 79 comprobaciones.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: cinco mapas y 40 cuidados.
- `bash gradlew :app:compileDebugKotlin`: fallo DNS al descargar Gradle 9.5.0. El adaptador Android no ha sido compilado contra la aplicación completa.

## Pendientes y decisión de alcance
No se registra ningún listener de producción ni se habilita la función en el router. Faltan UI de consentimiento, vinculación al canal 12D con un handle específico, comprobación de permisos y claves durante todo el ciclo de vida, registro duradero del lado iniciador, pruebas de radio y concurrencia, auditoría de seguridad y compilación Android. No se debe interpretar el ensayo JVM como comunicación real ni certificar criptografía de transporte. Se mantiene la función desactivada. La siguiente entrega puede completar esos puntos o dejar el transporte explícitamente pendiente y continuar la fase 13 local.

Reversión: retirar los archivos nuevos de esta fase.
