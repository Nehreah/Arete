# Fase 13 — Iniciativa autónoma (entrega inicial)

## Instalación
Aplicar después de las fases 00–12E (incluidas todas las subfases). Descomprimir en la raíz que contiene `gradlew`, sin carpeta exterior. Hacer copia de los cuatro Kotlin reemplazados antes de sobrescribir. Para revertir, restaurar esos cuatro archivos de la base acumulada 12E y eliminar los archivos nuevos del inventario. No borrar las preferencias ni la base de datos de la mascota: el campo opcional `initiative` es ignorado por la versión anterior.

## Cambios
- `MichiInitiative`: política visual de exploración en dos pasos. Tras terminar una exploración puede observar un objeto alcanzable a 1–3 casillas, con preferencia por el temperamento y exclusión de destinos recientes. No cambia una decisión de cuidado, descanso o pausa. El siguiente paso se evalúa con necesidades nuevas; se cancela al intervenir el usuario o suspender el hábitat.
- `PixelHabitatBackground`: reutiliza el ejecutor de rutas y los globos de pensamiento. No activa objetos ni obtiene tickets. Comentarios de memoria duran al menos 3,5 s cuando no se interrumpen; no se crean recuerdos por mostrarlos.
- `MichiImmersiveScene` y `MichiPersonalityStore`: control independiente, desactivado inicialmente, en Personalidad y autonomía → Comentarios de recuerdos. Se respeta la frecuencia general de pensamientos y la autonomía. Dos comentarios como máximo por montaje del hábitat e identidad; mínimo 90 s desde el montaje y 120 s entre comentarios. No repite ni episodio ni categoría durante ese montaje; máximo una consulta a memoria cada 60 s. Este presupuesto no es un límite diario persistente.
- `PetViewModel`: consulta local con verificación de propietario, cuenta y primer plano antes y después. Solo experiencias confirmadas de hasta siete días, cuando el aprendizaje de memoria está habilitado. Cinco categorías iniciales: Bug Eater, Hangman, hidratación, rascador y computador. No se consulta contexto externo ni se guardan mensajes generados. No se crea servicio en segundo plano, notificación, invitación, premio, gasto ni apertura automática de minijuego.

## Pruebas realmente ejecutadas
- `bash tools/michi-inmersivo/verificar_fase13.sh`: 1.748 comprobaciones JVM, con anotación Serializable simulada para compilar el dominio independiente. No prueba Compose, serialización real ni persistencia Android.
- `bash tools/michi-inmersivo/verificar_fase06.sh`: 149.223 comprobaciones de regresión del cerebro sin el nuevo adaptador UI.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: cinco mapas y 1.009 casillas transitables; comprobación estructural.
- `bash gradlew :app:compileDebugKotlin --no-daemon`: bloqueado por UnknownHostException de services.gradle.org. No se produjo APK.

## Criterios pendientes en dispositivo
1. Con autonomía activa, verificar paseos y segundo paso de observación; tocar el suelo, acariciar, abrir menú, cambiar habitación y dormir durante el proceso. Comprobar que no sigue el plan cancelado, ni inicia cuidados.
2. Con comentarios apagados, comprobar que no consulta memoria para comentarios. Activarlos y generar dos experiencias válidas diferentes; comprobar primer plazo, intervalo y presupuesto, incluso al cambiar de habitación. Reabrir hábitat: el presupuesto se reinicia. Validar que el texto se lea completo y no tape el HUD.
3. Desactivar recuerdos, borrar episodios, cambiar cuenta/personaje y cerrar/minimizar: comprobar que no se muestra un comentario con información no autorizada. Verificar persistencia del interruptor tras reiniciar.
4. Validar hambre/sed/energía bajas, sueño, superposición de diálogos, minijuegos y cancelaciones. Comprobar que el inventario, XP y red no son alterados.

## Alcance no cerrado
Faltan resumen de novedades de Areté con permiso y vigencia, sugerencias con botones internos, secuencias más largas, animaciones nuevas y validación Android. La comunicación real de fase 12 sigue inactiva. Los pendientes artísticos de fase 05 permanecen. No se declara finalización certificada.
