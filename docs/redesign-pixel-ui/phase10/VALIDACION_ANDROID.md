# Validación pendiente en Android

La auditoría offline no sustituye la compilación, lint, instrumentación ni pruebas físicas. Usar el JDK y SDK exigidos por la configuración original (compileSdk 37, targetSdk 36). No cambiar versiones, flags de seguridad ni permisos para forzar una compilación. Aplicar el ZIP sobre una copia limpia del original, manteniendo rutas. Conservar una copia de seguridad de los cambios locales.

## Puertas de compilación

Desde la raíz del proyecto, con SDK instalado y dependencias disponibles:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --stacktrace
./gradlew :app:connectedDebugAndroidTest --stacktrace
```

La segunda orden requiere un emulador o dispositivo conectado. Ejecutar `bash scripts/validar-proyecto.sh` para la validación original completa, incluida release con su configuración válida. No distribuir si hay fallos. La validación física previa de MiauSnake por cercanía sigue pendiente; el modo CI no sustituye esa puerta estricta.

## Matriz manual de aceptación (pendiente)

- Navegación: cuatro pestañas, acceso independiente a Michi, retorno, rotación, historial, teclado, restauración tras cerrar/reabrir.
- Perfil: portadas personalizadas, bitácora, amigos, solicitudes, mensajes, cartas, cuentos/PDF, perfil público, bloqueos y reportes. Verificar que los estados vacíos no aparezcan con contenido.
- Parche: crear/unirse/salir de comunidades, conservar titularidad y liderazgo, eventos, salas general/regional, murales y moderación. Probar con usuarios y permisos diferentes.
- Chat: entrega real en ambos sentidos, E2EE y advertencias TOFU, adjuntos, PTT, videollamadas y reconexión. Probar en dispositivos propios/de prueba, con Wi-Fi disponible y sin él, BLE, pantalla bloqueada y segundo plano. Confirmar que las etiquetas representen estados reales, no solo que se vean bien.
- Mapa: atribución OSM, legibilidad, zoom, densidades, permisos, offline, selección de gatos y correspondencia del color de ficha. No confundir gatos simulados con posiciones reales; no añadir cartografía inventada.
- Michi: sostener dedo inmóvil tras desplazarlo, invertir dirección, regresar al centro, soltar, multitáctil, interrupciones, pausa y rotación. Comprobar colisiones, puertas, caricias, cuidados, cámara, autonomía, panel inferior y persistencia. Calibrar velocidad y zona muerta solo después de observar el dispositivo.
- Juegos: reglas, puntuación, cierre, reinicio, proximidad según las pruebas originales.
- Diseño: claro/oscuro, día/noche, fuente ampliada, TalkBack, navegación por teclado, contraste real, imágenes sin suavizado, pantallas pequeñas y horizontales. Comparar capturas reales con el diseño aprobado.
- Rendimiento: medir memoria, FPS, tiempo de inicio y consumo con Android Studio Profiler; comparar con el original en el mismo dispositivo. No afirmar mejoras sin mediciones.

Registrar equipo, versión Android, escenario, resultado y evidencia. No se han ejecutado estos casos en esta entrega.
