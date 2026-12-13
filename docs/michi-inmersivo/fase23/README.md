# Fase 23 — Sonido ambiental y efectos

Base exacta: original `Arete-main(1)(1).zip` + acumulativo 00–16 + parches 17, 18, 19, 20, 21A–C y 22A–B. Extraer el ZIP en la raíz que contiene `gradlew`. No hay carpetas contenedoras adicionales ni archivos a eliminar.

## Implementación

- 10 bucles originales de seis segundos (día/noche para santuario, sala, arcade, laboratorio y estudio). Ocho efectos breves: pisadas, masticación, hidratación, teclas, rascado, escaneo médico, despertar y sonido sintético durante caricias. Son síntesis procedurales, no grabaciones de animales ni música ajena.
- Ogg Vorbis, mono, 22.050 Hz. `generar_audio23.py` usa semilla fija; requiere numpy y ffmpeg con libvorbis. La instalación no requiere estas herramientas. Los archivos comprimidos suman 252.581 bytes; la diferencia de APK no se ha medido.
- Menú del hábitat → Ambiente, movimiento y sonido. Activación voluntaria (desactivada por defecto), ambiente 25 % y efectos 35 %, ajustables de 0 a 100 %. Preferencias locales por dispositivo; no se envían ni se asocian a información social.
- `MichiAudioPolicy` selecciona sonidos al cambiar fotograma de marcha/cuidado, no por cada recomposición. No modifica tiempos, recursos, recompensas, edad, estados, recuerdos ni navegación. El sonido puede omitirse si el fotograma no se muestra o el recurso aún no se ha cargado.
- `MichiHabitatAudio`: SoundPool de cuatro canales, carga un bucle de la habitación activa y solo los efectos habilitados. Sin servicios, micrófono, permisos nuevos, dependencias Android nuevas ni reproducción en segundo plano. Solicita foco de audio transitorio con permiso de atenuar otra reproducción; detiene sus sonidos ante pérdida del foco. Libera el pool al salir de la escena, abrir menús, cambiar de habitación/ambiente o entrar a un minijuego. Observa el ciclo de vida y consulta modo de audio, timbre y ahorro de batería cada 500 ms solo con audio activado y escena visible. Silencio/vibración, modo de comunicación o ahorro de batería inhiben el sonido. Cambio día/noche según iluminación objetivo; el sueño selecciona la variante nocturna. No hay fundido cruzado entre bucles.
- Compatible con las llamadas existentes mediante foco y comprobación de AudioManager; la coexistencia física con llamadas y otras aplicaciones requiere validación.

## Verificación reproducible

`bash tools/michi-inmersivo/verificar_fase23.sh` compila y ejecuta el dominio de audio con las secuencias de cuidados, valida referencias, formato y decodificación Ogg usando ffprobe/ffmpeg, y verifica los mapas. 146.808 comprobaciones JVM, 18 recursos correctos, 5 mapas. `bash tools/michi-inmersivo/verificar_fase14.sh` pasó 1.336.169 comprobaciones de política ambiental. Análisis sintáctico PSI de cinco Kotlin: correcto. No equivale a compilación Android ni prueba auditiva. Registros incluidos. Gradle 9.5.0 no se descargó por UnknownHostException de services.gradle.org.

## Pendientes de dispositivo

1. Compilar e instalar APK. Confirmar que la configuración está desactivada al instalar y sobre una configuración anterior; activar ambiente y efectos por separado y probar los extremos del deslizador.
2. Escuchar los cinco hábitats en ambos modos; comprobar unión del bucle, nivel, cambio de habitación y sueño. Ajustar mezcla si es necesario.
3. Verificar sincronización perceptiva de pisadas, masticación, agua, teclas, rascado, escaneo, despertar y caricias; no hay recompensas ni consumo adicional.
4. Abrir menús, Snake y Hangman, minimizar, bloquear pantalla, volver rápidamente, cambiar cuenta y salir. Verificar que no permanece sonido ni se duplican pools. Probar llamadas, auriculares, pérdida de foco, modo silencioso y ahorro de batería; el audio no debe interferir.
5. Medir memoria, CPU, consumo y tamaño real del APK/AAB. No se certifica la calidad perceptiva, latencia ni el cierre de SoundPool en Android hasta realizar esas pruebas.

Se conserva el estado experimental de la comunicación real entre Michis y los pendientes de redibujo anatómico de la fase 22. El parche no modifica ningún recurso gráfico ni ningún archivo de transacciones.
