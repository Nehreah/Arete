# Matriz de aceptación y pendientes

Todas las fases tienen entregas; no significa que todos los requisitos estén implementados o probados.

| Prioridad | Prueba o pendiente | Evidencia exigida |
|---|---|---|
| P0 | Compilar Android debug y release, ejecutar unitarias y lint | Gradle exitoso, reportes y APK debug instalable. Ejecutar CI sin secretos nuevos. |
| P0 | Mapa → Perfil (incluidos saltos rápidos y regreso) | Grabación en dispositivo sin giro intermedio; orientación vertical conservada. |
| P0 | Snake/Hangman desde selector, túnel y PC | Vertical en juegos, horizontal al volver al hábitat, sesión y recompensas conservadas. |
| P0 | Pulsaciones, deslizamientos, caricias y obstáculos | Prueba táctil real en cinco hábitats, multitáctil, cancelación y navegación sin saltos. |
| P0 | Sueño, despertar y recuperación | Pulsar suelo y objetos, despertar automático, cierre y reapertura; sin consumo accidental. |
| P0 | 40 objetos, 119 contactos y 10 portales | Interacciones reales, cancelación, inventario, recompensa única y compatibilidad con mascotas antiguas. |
| P0 | Memoria, privacidad, migraciones y cuentas | Pruebas de persistencia, copia de seguridad, cierre de chat, cambio de cuenta y borrado. Auditar cuota global y eliminación integral de cuenta. |
| P0 | Comunicación social experimental | Dos dispositivos autorizados, Bluetooth y Wi-Fi por separado, bloqueo, revocación, pérdida de conexión, repetición, cambio de cuenta y recibos unilaterales. Confirmar que release no abre el canal. No habilitar producción sin evidencia. |
| P1 | Arte de descanso y masticación | Redibujo anatómico completo por etapa y dirección, continuidad de patas, giro y perspectiva; validar contacto real. |
| P1 | Evolución y transformación | Metamorfosis dibujada y túnel diferenciado por etapa. El fundido y las piezas comunes son provisionales. |
| P1 | Conversación y memoria contextual | Motor actual de reglas y plantillas; no es un modelo generativo. Ampliar comprensión y fuentes autorizadas si se decide. |
| P1 | Hábitos e iniciativa | Exploración libre, visitas, horarios de partidas, desplazamiento autónomo entre habitaciones y sugerencias sociales no completados. |
| P1 | Privacidad social P2P | La caché no garantiza revocación remota instantánea; no almacenar consultas sociales. Comprobar las condiciones reales de acceso y el aislamiento. |
| P1 | Rendimiento | Medir FPS/frame times, CPU, RAM, batería, latencia y APK/AAB frente a base. Objetivo ≤50 MB de incremento compilado. |
| P2 | Audio | Calidad perceptiva, foco de audio, llamadas, silencio, segundo plano, sincronización y consumo. Fundidos cruzados pendientes. |
| P2 | Apariencia | Pruebas de teléfonos 16:9 y 20:9, tabletas, visibilidad y escala de mobiliario, gestos y capas de profundidad. |

Registrar versión del dispositivo, Android, build, pasos, resultado esperado/real y evidencia. Separar problemas funcionales de limitaciones del entorno. No declarar resuelto un requisito por pasar pruebas puramente JVM. Mantener pendiente la publicación hasta cerrar los criterios P0 y decidir los P1/P2 explícitamente.
