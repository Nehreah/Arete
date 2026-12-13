# Fase 20 — Propuestas interactivas de minijuegos

Base exacta: proyecto original + acumulativo 00–16 + fases 17, 18 y 19. Parche diferencial: extraer en la raíz donde está `gradlew`. No hay recursos eliminados ni dependencias nuevas. Para revertir, restaurar los cuatro archivos reemplazados desde la base previa y eliminar los archivos añadidos enumerados en SHA256SUMS.txt (y el propio inventario).

## Implementación
- `MichiSuggestionPolicy` elige únicamente Bug Eater o Hangman disponibles. Preferencia explícita antes que hábito comprobado; sin evidencia, usa la afinidad del temperamento. Si el aprendizaje está desactivado no consulta recuerdos para proponer.
- Ajuste `Propuestas de minijuegos`, desactivado por defecto, por propietario/personaje/nacimiento, en Personalidad y autonomía. No usa datos sociales, no crea recuerdos ni aplica transacciones.
- Una propuesta por montaje de identidad del hábitat. Tras 120 segundos de elegibilidad, busca un instante libre durante hasta 30 segundos (muestreo de 2 s). No se ejecuta en segundo plano. Desaparece a los 15 segundos, al rechazar o al perder elegibilidad/estado libre. La selección se consume antes de navegar. El movimiento manual y cuidados tienen prioridad; la autonomía se pausa mientras se muestra la propuesta. No hay notificaciones ni penalizaciones.
- `PetViewModel` verifica de nuevo identidad actual, sesión, estado, necesidad y disponibilidad del juego antes de mostrar y aceptar. Se reutilizan los callbacks de minijuegos existentes y su política de orientación; no se añade ningún mecanismo de recompensa.
- No se añaden burbujas ancladas al sprite; se utiliza un panel inferior centrado, pendiente de comprobación visual en tamaños pequeños.

## Verificación realizada
- `bash tools/michi-inmersivo/verificar_fase20.sh`: 40.100 comprobaciones JVM (política pura, no UI ni Android).
- `bash tools/michi-inmersivo/verificar_fase19.sh`: 12.329 comprobaciones.
- `bash tools/michi-inmersivo/verificar_fase13.sh`: 1.748 comprobaciones.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: cinco mapas, 40 cuidados, 1.009 casillas, 119 contactos, 10 portales y 45 PNG.
- Intento de Gradle: bloqueo en descarga por `UnknownHostException: services.gradle.org`; no se compiló Android. La prueba Robolectric nueva de preferencias está preparada, no ejecutada.

## Pruebas de aceptación pendientes en dispositivo
1. Instalar sobre fase 19. Confirmar que no hay propuestas al iniciar con configuración por defecto.
2. Habilitar propuestas, con necesidades tranquilas y un juego disponible. Mantener el hábitat visible dos minutos; esperar un intervalo libre. Confirmar que se muestra como máximo una propuesta por montaje, no interrumpe actividad y desaparece en 15 s.
3. Probar Ahora no, ignorar, tocar suelo, deslizar, acariciar, abrir menús, abrir una llamada, minimizar y cambiar de cuenta. No se inicia un juego ni se crea experiencia; el panel no debe reaparecer en el mismo montaje.
4. Abrir una propuesta válida de cada juego. Verificar orientación vertical, retorno al hábitat horizontal y reglas de partida/recompensa anteriores. Una doble pulsación no debe iniciar dos sesiones. Comprobar aceptación en el límite de expiración y cuando cambia el cooldown.
5. Con sed, hambre, cansancio, enfermedad o ambos juegos bloqueados no se muestra ninguna propuesta. Al desactivar autonomía o propuestas, el panel se retira. Comprobar que cambios de cuenta/mascota no heredan preferencias.
6. Validar diseño del panel con gestos, barras del sistema, 16:9, 20:9 y tabletas; confirmar que no solapa controles relevantes. Probar la nueva clase MichiSuggestionSettingsTest con Gradle.

## Alcance restante
Las propuestas de lugares, novedades sociales, otras actividades y globos anclados a la mascota no están implementadas en esta fase. No se modifica la comunicación entre dispositivos, la anatomía de sprites ni el sonido. No se declara lista para producción.
