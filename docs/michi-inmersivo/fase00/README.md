# Fase 00 — Base reproducible

Fecha: 12 de diciembre de 2026. Estado: **validación parcial; compilación Android bloqueada**.

Base exacta: `Arete-main(1)(1).zip`, SHA-256 `88ad5c865f6c5f66563f2f2bc2a4fa5f0acd07ba4fd8479d7e6af88692f288da`.

## Instalación

Extraer el ZIP diferencial en la carpeta que contiene `gradlew`, `app/`, `tools/` y `docs/`. No crear una carpeta Arete-main adicional. Esta fase solo añade archivos; no modifica Kotlin, recursos, dependencias, configuraciones ni datos. No aplicar antiguos parches encima. Si se utiliza Git, crear la rama `fix/michi-estabilizacion` en el repositorio local antes de aplicar el parche (no se ha modificado el repositorio remoto).

## Evidencia ejecutada

| Control | Resultado |
|---|---|
| CRC del ZIP original | Correcto |
| Inventario de archivos originales | 1640 archivos, 0 diferencias en la copia de trabajo |
| Integridad de entrega | 10/10 |
| JVM independiente | 2005 comprobaciones correctas |
| Mapas | 5 mapas, 40 cuidados, 1009 casillas conectadas, 119 contactos, 10 portales, 45 PNG |
| Gradle compileDebugKotlin, testDebugUnitTest, assembleDebug | Bloqueado antes de ejecutar tareas: UnknownHostException services.gradle.org |

Entorno: Linux, Python 3.13.5, JDK 21.0.12, kotlinc independiente 1.9.0. El proyecto conserva Gradle 9.5.0, Kotlin 2.4.21, AGP 9.3.1, compileSdk 37 y targetSdk 36. No se ha validado la resolución de dependencias ni hay Android SDK configurado en este entorno. El compilador Kotlin independiente no sustituye al del proyecto.

## Repetir desde la raíz

Con Python 3, Bash (Git Bash en Windows), Java 21, kotlinc y Android SDK configurado:

```sh
python3 tools/michi-inmersivo/validar_fase00.py --verificar-base
```

En Windows se puede utilizar `python` en vez de `python3`; Bash y kotlinc deben estar en PATH. Gradle utiliza su wrapper original. La opción `--verificar-base` compara únicamente los archivos originales y debe omitirse al aplicar fases que cambien dichos archivos. La opción `--sin-gradle` permite ejecutar solo las pruebas independientes y no certifica una compilación. El resultado JSON y los registros se escriben en `build/michi-fase00/` (ignorado por Git). Un comando fallido produce código de salida distinto de cero. No se recopilan datos de la mascota.

## Pendientes para cerrar

- Resolver acceso a Gradle y SDK en un entorno de desarrollo Android; repetir las tres tareas y verificar un APK nuevo, no el APK histórico de docs.
- Instalar en dispositivo/emulador de prueba; respaldar datos de prueba y verificar migración JSON, hidratación, sueño, habitación, inventario y recompensas.
- Registrar FPS, latencia táctil, memoria, CPU y tamaño del APK de referencia.
- Reproducir el glitch Mapa → Perfil y Perfil → Mapa; registrar el cambio de orientación antes de corregirlo en fase 01.

No se alteró el código funcional ni se simuló una compilación exitosa. El siguiente parche será fase 01 (orientación, navegación y minijuegos). Los logs de esta entrega documentan resultados reales del ejecutor, no pruebas instrumentadas.
