# Fase 19 — Aprendizaje avanzado

Aplicar este ZIP en la raíz que contiene `gradlew`, después de la fase 18. No contiene una carpeta raíz adicional.

## Cambios
- Inferencia de hábitos de habitación, juego y cuidado a partir de episodios confirmados de los últimos 30 días. Tres días distintos como mínimo; los empates no producen inferencia. El resultado no equivale a una preferencia declarada.
- La memoria existente es la única fuente de los hábitos; no se crea otro almacén. Borrar recuerdos o desactivar su aprendizaje elimina la evidencia de inferencia. No se aprende de exploraciones libres ni de tratamientos médicos.
- El chat y la pantalla de recuerdos muestran hábitos observados. El cerebro utiliza un bono moderado de selección del objeto habitual en la habitación actual, sin cambiar decisiones por necesidades urgentes ni iniciar consumos.
- Se renombró el enum conversacional a `MichiQueryPeriod` para evitar la colisión con `MichiPeriod` de rutinas. La prueba conjunta compila ambos motores.

## Validación
- `bash tools/michi-inmersivo/verificar_fase19.sh`: 12.329 comprobaciones JVM, con anotación Serializable simulada. En una simulación de 2.000 decisiones por condición, PC: 326 sin historial, 981 con historial.
- Regresiones 07, 08, 09, 10 y 18 superadas; cinco mapas verificados. Registros adjuntos.
- Gradle 9.5.0 no se descargó por UnknownHostException. No se certifica compilación, persistencia, interfaz ni rendimiento Android. Ejecutar `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug` en el equipo con SDK.
- Queda pendiente el registro de exploraciones libres, el aprendizaje de visitas, horarios a partir de partidas y el movimiento autónomo entre habitaciones. La fase no modifica el transporte social.

## Reversión
Restaurar los ocho archivos reemplazados desde la base exacta hasta fase 18 y eliminar los archivos nuevos enumerados en el inventario. No eliminar datos de mascotas. Los hashes de fases anteriores son históricos; el inventario de esta fase cubre exclusivamente este diferencial.
