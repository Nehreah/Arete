# Fase 08 — Rutinas y hábitos (implementación inicial)

Aplicar después de las fases 00–07, descomprimiendo en la raíz que contiene `gradlew`. El parche es diferencial; no elimina archivos. El modo antiguo, los protocolos y las estadísticas de la mascota no se modifican. Para revertir, restaurar los reemplazos desde la fase 07 acumulada y retirar los archivos nuevos del inventario.

## Implementación

- `MichiRoutine.kt`: cinco franjas del reloj local, objetivos flexibles, preferencia manual por franja, hábitos derivados de cuidados inmersivos confirmados (alimento, agua, descanso, rascado, PC). Tres días distintos durante los últimos treinta y un ganador sin empate son necesarios para aprender una franja. Una misma acción/día/zona no aumenta el peso. Tope de 180 muestras y 256 identificadores de confirmación. Los identificadores se conservan tras borrar hábitos para evitar reaprendizaje por repetición de recibos.
- `MichiBrain.kt`: bonificación de destinos y probabilidad de observación según el objetivo; descanso visual con energía <=75 si hay cama alcanzable y no hay necesidad urgente. No emite tickets, gasta inventario, activa portales, inicia partidas, ni concede XP. Los comportamientos urgentes tienen precedencia y los perfiles de la fase 07 siguen aplicándose. La mascota noctámbula prefiere explorar de madrugada por defecto.
- `MichiRoutineStore.kt`: preferencias privadas por propietario/personaje/nacimiento, separadas de los perfiles públicos; no red. Guarda una marca temporal de sesión aproximadamente cada minuto con el hábitat visible y al salir; no hay servicio de fondo. Si el proceso muere abruptamente, la marca representa el último punto de control, no la hora exacta de cierre. Se reutiliza `PetSimulation` para necesidades; no se aplica un segundo deterioro ni se inventa un registro de acciones ausentes. Cambios de zona no transfieren hábitos entre zonas; retroceso del reloj inhibe aprendizaje hasta recuperar la marca previa. No se infieren hábitos personales, ubicaciones ni encuentros.
- `MichiRoutineDialog.kt`: menú «Rutinas y hábitos», consulta de las cinco franjas, edición explícita o automática, activación de rutina y aprendizaje independientes, borrado de hábitos y restauración de horarios. Desactivar la rutina elimina la marca de sesión; conserva las preferencias hasta borrado explícito. El menú suspende movimiento y caricias. El aprendizaje horario es independiente del aprendizaje de gustos de fase 07.

## Pruebas ejecutadas

- `bash tools/michi-inmersivo/verificar_fase08.sh`: 157360 comprobaciones (reloj y zonas, cambios de horario, días distintos, caducidad lógica, límites, deduplicación, edición, retorno y prioridad de necesidades). Simulación curiosa con mismos 1000 seeds y objetivos alcanzables: PC 103/1000 sin rutina y 827/1000 con rutina PC. No es una medición en dispositivo.
- Fase 07: 303644; fase 06: 149223; regresión original: 2005; mapas: 5, 40 objetos, 1009 casillas transitables. Se actualizaron los scripts 06 y 07 para compilar el nuevo archivo de dominio.
- Analizador sintáctico Kotlin: 8 archivos sin errores sintácticos; no equivale a resolución de símbolos ni compilación Android.
- `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`: bloqueado por UnknownHostException al descargar Gradle. Se añadió `MichiRoutineStoreTest` (Robolectric) pero no se ejecutó.

## Validación pendiente en Android

1. Abrir menú en cada relación de aspecto, verificar desplazamiento y edición de franjas, cierre y suspensión de autonomía.
2. Registrar cuidados confirmados en tres días distintos, comprobar aprendizaje, borrado, cambios de zona y reloj, desactivar aprendizaje, reiniciar proceso, verificar separación entre mascotas.
3. Volver del segundo plano, del minijuego o de otra pestaña, incluido cierre forzado: comprobar que no se duplican ticks, recompensas ni cuidados. Validar que se recupera el estado real del repositorio y la franja actual.
4. Verificar rutas, gestos, cama y prioridades con necesidades urgentes. No debe haber sonidos, notificaciones ni tareas en segundo plano por rutina.
5. Las rutinas no aprenden aún visitas, partidas, habitaciones favoritas ni interacciones sociales; estos registros corresponden a fases 09–12. Los hábitos expiran lógicamente a los 30 días y las muestras antiguas se eliminan en el siguiente cuidado aprendido. El redibujo artístico pendiente de fase 05 no se da por cerrado.
