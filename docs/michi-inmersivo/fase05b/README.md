# Fase 05B — Cuidados: primer refinamiento anatómico y contacto

Parche diferencial sobre fases 00–05A aplicadas en orden. Descomprimir en la raíz donde está `gradlew`. No incluye carpeta raíz adicional ni borra archivos. No sustituye el plan maestro.

## Cambios
- 16 sprites de terminal norte: neutral, pata izquierda, retorno, pata derecha, por cada etapa. Se usa el idle de su propia etapa, se dibuja la pata por detrás de la cabeza y se conserva cada píxel visible original (incluido el manto del anciano). 00 y 02 son intencionadamente la misma pose neutral. No son 16 dibujos independientes.
- 2 sprites `rest_transition_2` (bebé y niño): repintado localizado de hocico y pecho donde existían líneas repetidas por estiramiento. Se conserva la silueta alfa. El salto de perspectiva entre 1 y 2 sigue pendiente de redibujo anatómico completo.
- `CareVisualMotion`: ancla fuente (32,59) en escenario, secuencia del teclado -1/0/1/2/3/2/0/-1, aproximación/retirada de bebida y rascador usando el mismo fotograma, retorno a reposo. Marcadores de contacto aproximados por etapa y orientación; el desplazamiento visual hacia comida, agua y solar se limita a 0,42 casillas longitudinales y 0,20 transversales. No modifica la casilla, las rutas o el repositorio. Norte emplea el borde visible de la cabeza. Las calibraciones son iniciales, no prueba de contacto exacto.
- Animación del monitor sincronizada con el contacto. Duraciones de los cuidados, inventario, recompensas y protocolos intactos.

## Verificación realizada
Ejecutar `bash tools/michi-inmersivo/verificar_fase05b.sh`, `bash tools/michi-inmersivo/verificar_jvm.sh`, `python3 tools/michi-inmersivo/verificar_mapas.py` y `python3 tools/michi-inmersivo/verificar_pixel05.py` desde la raíz. Los logs adjuntos son las ejecuciones de esta entrega; la última herramienta actualiza el inventario de la fase 05A, que no se incluye como cambio en este parche.
- 1.732 comprobaciones del modelo visual en 48 configuraciones, 2.005 comprobaciones originales, 5 mapas, auditoría de PNG y referencias, análisis sintáctico de 5 Kotlin.
- Gradle: descarga de distribución fallida. No compilación Android, no captura en dispositivo. Verificar ancla, recortes, oclusión, teclado, gestos, cama, posición, sprites de alimentación, cambios de etapa y retorno al modo anterior.

## Pendientes (05B no cerrada)
Redibujo completo de transición a sueño y despertar de las cuatro etapas; masticación y bebida anatómicas independientes, rascador lateral, tecleo de otras direcciones si se requiere, contacto exacto de hocico/patas con mobiliario, revisión de incubación/eclosión y metamorfosis. No avanzar dando por aprobado el arte sin validación visual. Los ajustes de contacto son visuales, reversibles y acotados; verificar en Android antes de cerrar.
