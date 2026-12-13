# Fase 21C — consentimiento y prueba de intercambio social

Base exacta: ZIP original + parche acumulativo 00–16 + fases 17, 18, 19, 20, 21A y 21B. Aplicar este ZIP sobre esa base, directamente donde está `gradlew`. No sustituye las fases anteriores. No hay nuevas dependencias, assets ni cambios de protocolo.

## Implementación

- Conexión social: selección explícita de una amistad de la consulta temporal. En builds `DEBUG`, elegir autorizar recepción o envío. No se registra listener de recepción hasta que se abre esa sesión local. En release, la vista sigue siendo de solo lectura; el proveedor también rechaza abrir el canal.
- La autorización es efímera, no se persiste. `MichiForegroundConsent` dura como máximo 120 s, usa tiempo monotónico y no puede reactivarse después de revocarse. El router conserva sus límites propios. Cada extremo debe autorizar el mismo par; el receptor abre primero. El emisor inicia la identificación y pulsa Preparar propuesta después de verificarla. Solo saludos e invitaciones estructurados; no se ejecuta el juego ni se transmite texto libre.
- La selección inicial requiere perfil público local vigente, amistad aceptada, ausencia de bloqueos y enlace autenticado. Cada acción de la sesión vuelve a consultar amistad de la cuenta cargada, bloqueos locales, perfil público en caché, identidad y conexión verificada, modo invisible, cuenta/mascota y consentimiento. La sesión se cierra al revocar, abandonar el diálogo, pausar la actividad, pasar a segundo plano o detectar pérdida de acceso. No se garantiza conocimiento de cambios remotos aún no sincronizados.
- La aceptación del receptor es una acción separada. Se reevalúa el permiso inmediatamente antes de la escritura de ambos recibos. Una escritura ya iniciada puede terminar y no se borra por revocar; la entrega del recibo y el guardado remoto no se presuponen. El emisor solo informa guardado local después de verificar el recibo. El rechazo cierra localmente, sin reenviar ni notificar fuera del canal; el emisor puede esperar hasta que caduque su sesión. No se cambian las recompensas ni se crean recuerdos por simulación. El historial social existente consulta los recibos guardados.
- La sesión de prueba requiere una Activity identificable y reanudada. No se cambia el estado de otras pantallas. La lista de disponibilidad expira como antes; cada autorización requiere una selección nueva.

## Prueba física pendiente (dos dispositivos con APK debug)

1. Compilar primero `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`. Instalar el mismo build en dos dispositivos de prueba con cuentas propias autorizadas, Michis nacidos, amistad aceptada, identidades verificadas y perfiles visibles. Mantener relojes sincronizados y activar el transporte local permitido. No usar cuentas de terceros sin permiso.
2. Abrir el chat > Conexión social en ambos. Actualizar disponibilidad. En B elegir A y autorizar recepción; luego en A elegir B y autorizar envío. Comprobar que no hay registro al identificar.
3. En A, preparar propuesta y enviar un saludo. En B, aceptar explícitamente. Comprobar historial firmado local de ambos; repetir con invitación de juego respetando el intervalo del protocolo. No debe abrirse un juego automáticamente.
4. Repetir rechazando, dejando caducar, tocando Revocar, cerrando el diálogo, minimizando la aplicación, activando invisible, quitando amistad o bloqueando localmente antes de aceptar. Verificar que no se crea ningún encuentro nuevo si no ha comenzado el guardado. Si la revocación llega después de una escritura iniciada, comprobar que no se finge un recibo bilateral.
5. Desconectar transporte entre guardado y recibo; comprobar que no se muestra confirmación bilateral ni se reintenta automáticamente. Repetir con BLE y Wi-Fi por separado. Comprobar permisos Android, rotación, navegación, concurrencia de callbacks y cambio de cuenta/mascota, liberación de sesiones y mensajes duplicados. Reabrir el historial para comprobar persistencia real, borrado y aislamiento.
6. Compilar release y comprobar que Conexión social sigue de solo lectura, sin abrir sesión. No habilitar en producción hasta pasar toda la matriz de pruebas y revisar las carreras de revocación/almacenamiento y la sincronización de cambios de privacidad.

## Pruebas realizadas en el entorno

- `bash tools/michi-inmersivo/verificar_fase21c.sh`: 1.244 comprobaciones de consentimiento y coordinador, con ECDSA real y transporte/almacenamiento simulados.
- Regresiones 21B: 2.042; 21A: 84; 12A: 3.983. Todas pasaron. Auditoría de 5 mapas, 40 cuidados, 1.009 casillas transitables, 119 contactos y 10 portales.
- Análisis PSI del compilador Kotlin: 10 fuentes Kotlin sin errores sintácticos. Esto NO comprueba tipos ni la integración Android.
- Gradle: `UnknownHostException: services.gradle.org`, sin descarga de Gradle 9.5.0. No se ejecutaron tests Android ni se produjo APK. No se validó Bluetooth/Wi-Fi físico ni la UI Compose en un dispositivo.
- Advertencia del compilador en el arnés JVM: nombre de parámetro de `Continuation.resumeWith`; no impide ejecución. Los registros completos se adjuntan.

La fase 21 se considera experimental/parcial, no lista para producción. Pendientes: prueba física, confirmación de concurrencia y ciclo de vida, entrega bilateral bajo pérdidas, UX en pantalla horizontal y auditoría de privacidad remota. No se añaden mensajes automáticos ni uso de perfiles privados.
