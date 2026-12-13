# Fase 18 — Inteligencia conversacional local ampliada

Aplicar sobre la fase 17, directamente en la raíz del proyecto (donde está `gradlew`). El parche es diferencial. No cambia dependencias, reglas de juego ni permisos de red.

## Cambios
- Contexto estructurado temporal de la consulta anterior: actividad, período, habitación y tipo de respuesta. No se serializa ni se restaura al reabrir el chat. Se borra al cerrar, limpiar o cambiar de contexto.
- Consultas por hoy, ayer, anteayer, últimos siete días naturales, semana actual y semana anterior (lunes a domingo, hora local).
- Filtros por actividades confirmadas y habitación; recuento, última actividad y suma de XP extra registrada. No representa la XP total ni el historial exhaustivo.
- Reconoce sinónimos españoles, preguntas sucesivas cortas, agradecimientos, despedidas y varias necesidades actuales en una consulta.
- Las estadísticas históricas no registradas se distinguen de las actuales. El acceso social conserva prioridad y no persiste sus respuestas.

## Validación
`bash tools/michi-inmersivo/verificar_fase18.sh` ejecuta el dominio con Kotlin/JVM. Se ejecutó además una compilación JVM conjunta de Check10, Check11, Check12A y Check18: 4.138, 7.703, 3.983 y 3.745 comprobaciones, respectivamente. Los stubs de anotación Serializable solo sirven para las pruebas independientes; no acreditan serialización real. La auditoría de mapas pasó (5 mapas). La prueba nueva Robolectric de contexto temporal está incorporada pero no ejecutada.

Para Android: `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`. El intento de iniciar Gradle 9.5.0 falló por DNS (UnknownHostException). No hay APK ni validación visual.

## Límites
Motor de reglas y plantillas, no LLM. No comprende lenguaje arbitrario, no reconstruye experiencias ausentes, no consulta nuevas fuentes ni habilita comunicación social real. La búsqueda se limita a la memoria retenida. El inventario histórico de fase 17 reportará las rutas sustituidas de esta fase: verificar los hashes de esta entrega por separado, sin cambiar inventarios históricos. Para revertir, restaurar los cuatro archivos reemplazados desde la base 17 y eliminar los archivos nuevos del manifiesto y el propio SHA256SUMS.txt.
