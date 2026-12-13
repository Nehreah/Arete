# Pendientes y puertas de aceptación — fase 16

Estado: 17/17 fases con al menos una entrega; ninguna certificación global Android. Prioridades P0 = bloqueo de publicación o funcionalidad; P1 = calidad y completitud; P2 = mejoras opcionales. Los criterios no ejecutados no se consideran aprobados.

| Prioridad | Fases | Verificación o trabajo pendiente | Criterio de aceptación |
|---|---|---|---|
| P0 | 00, 16 | Compilar proyecto real y ejecutar tests Gradle | compileDebugKotlin, testDebugUnitTest, assembleDebug exitosos; APK instalado |
| P0 | 01 | Mapa–Perfil, cambio rápido de pestañas, hábitat–Snake/Hangman, regreso, bloqueo/desbloqueo, llamadas, tabletas | Sin giro intermedio; orientación por destino; partidas y estado preservados |
| P0 | 02–03 | Gesto continuo, caricias, obstáculos, despertar por toque o arrastre | Sin saltos, consumos accidentales ni pérdida de destino; validar las cuatro etapas y 5 mapas |
| P0 | 04 | 40 objetos, 119 contactos y 10 portales; cancelación, concurrencia, cierre y reintentos | Consumo/XP/recompensa únicos; persistencia real; transacciones antiguas Casa e intercambios sin regresiones |
| P0 | 05 | Partidas de Snake y Hangman desde PC, túnel y selector; modos existentes locales, cooperativos y remotos | Estado visual sincronizado, resultados y recompensas correctos, retorno al hábitat |
| P1 | 05 | Refinamiento anatómico completo | Descanso con giro y apoyo natural, masticación e hidratación diferenciadas (incluidas poses norte compartidas), rascado frontal/posterior, metamorfosis por fotogramas y túnel por etapa; revisión visual sin deformaciones |
| P1 | 05,14 | Encuadre, profundidad, luces, colisión visual y sprites por habitación | Revisar los 5 mapas en 16:9, 20:9 y tabletas; 4 etapas × 4 direcciones × 3 recipientes |
| P0 | 06–08 | Autonomía, temperamentos, rutinas, persistencia de preferencias, prioridades y ausencia | Sin gasto autónomo; sin actividad de fondo inventada; reanudación correcta |
| P1 | 08–09 | Aprendizaje de partidas, visitas y habitaciones; recuerdos sociales confirmados | Aprendizaje de eventos verificados por mascota y borrado correcto |
| P0 | 09–11,15 | Persistencia de memoria, chat, contexto, aislamiento de cuentas, bloqueos y caducidad | Sin fuga de datos, sin recuerdos falsos, borrado efectivo, teclado correcto; validar revocación con dos dispositivos. Cachés P2P no garantizan revocación remota inmediata |
| P1 | 10–11 | Mayor comprensión lingüística, intereses detallados y recuperación contextual | Motor local robusto; modelo generativo opcional no implementado, no dependencia obligatoria |
| P0 | 12 | Comunicación real, actualmente deshabilitada | UI de consentimiento, permisos locales y claves verificadas durante toda sesión, canal privado vinculado, escritura bilateral, cierre al salir y pruebas Bluetooth/Wi-Fi con dos dispositivos; no activar antes de auditoría |
| P1 | 13 | Sugerencias de juegos y novedades sociales espontáneas | Acciones optativas y consultas autorizadas; sin notificaciones intrusivas, sin gastos ni envíos automáticos |
| P2 | 14 | Sonido ambiental y gestos nuevos de orejas/cola | Recursos opcionales y configurables, respetando ahorro de batería |
| P0 | 15–16 | Regresión de huevo, visitas, otras especies, Mapa, Perfil, comunidades, chat, inventarios y protocolos | Funcionalidad previa preservada; migraciones y eliminación de cuenta/mascota auditadas |
| P0 | 15–16 | Rendimiento y tamaño reales | Medir APK/AAB, frame times, CPU, RAM, batería, latencia táctil; objetivo adicional compilado ≤50 MB |

## Matriz mínima de pruebas físicas

- Dos teléfonos con cuentas de prueba diferentes y un dispositivo/tableta o emulador para restricciones de orientación y dimensiones.
- Cuatro etapas nacidas en cada dirección, huevo propio, otras mascotas, visitas sin permisos de cuidado; cinco hábitats, ocho objetos por hábitat, todos los portales.
- Repetir transiciones en modo normal y con ahorro de batería, accesibilidad/reducción de movimiento, bloqueo de pantalla, cierre de proceso y cambios de sesión.
- Ejecutar casos con inventario vacío, necesidades al límite, cancelación antes y después de guardar, partidas abandonadas y concurrencia. Validar compatibilidad con datos anteriores.
- Validar copias de seguridad y transferencias únicamente con datos de prueba; medir crecimiento agregado y borrado de identidades antiguas.
- Registrar versión del APK, dispositivo, API Android, pasos, resultado esperado/real, logcat y captura cuando aplique. No declarar aprobado un caso no ejecutado.
