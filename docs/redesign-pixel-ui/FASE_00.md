# Fase 0 — Línea base y protección de integridad

## Resultado
Se conserva el ZIP original como fuente de verdad. Se añaden exclusivamente archivos de documentación y un verificador offline bajo `docs/redesign-pixel-ui/`. No se modifican fuentes, recursos, Gradle, CI, APK de distribución ni configuración. No se ejecuta ni publica el APK incluido: es el original, no una versión del rediseño.

- SHA-256 del ZIP original: `4e4aee0d879f2b2c3217d5c777422af29c7c8bc09aaa13d03be15e7bb78cd0d2`.
- 2080 archivos originales; 796 Kotlin (557 main, 201 test, 5 androidTest, 33 herramientas); 744 archivos res, 97 assets main.
- 129 Kotlin en gui; 108 en data; 64 en domain; 252 en feature.
- Originales por alcance: {'Protegido: sin cambios por defecto': 1001, 'Pruebas: conservar y ampliar': 206, 'UI: revisión por archivo': 129, 'Recursos: revisión por archivo': 744}.
- Gradle wrapper 9.5.0, JDK 21, compileSdk 37, targetSdk 36, minSdk 26 (configuración existente, sin cambios).
- El ZIP carece de `.git`: no se conoce el commit de origen y no se crea una rama remota. Al integrar en el repositorio real, utilizar una rama de trabajo separada, por ejemplo `feature/redesign-pixel-ui` (compatible con el filtro de CI existente).

## Comprobaciones ejecutadas sobre el proyecto original
| Comprobación | Resultado |
|---|---|
| CRC ZIP | Sin errores |
| validar-integridad-entrega.py | 10/10 |
| validar-descentralizacion-soberana.py | 4/4 |
| miausnake/phase7_check.py . --ci | 13 OK, 1 aviso, 0 bloqueos |
| miausnake/test_pixel_asset_gate.py | 9 pruebas OK |

Aviso preexistente: `MIAUSNAKE_CERCANIA = false`, pendiente de validación física. No activar ni corregir fuera del alcance.

Bloqueos: JDK 21 disponible; no se dispone de SDK Android ni caché Gradle local. No se ejecutaron compilación, lint Android, JUnit de Android, emulador, BLE/Wi-Fi/E2EE/PTT físicos ni métricas de FPS. No hay capturas nuevas de ejecución; las aportadas por el usuario y el plan son referencias. Las pruebas estáticas no demuestran funcionamiento de comunicaciones.

## Contrato para fases acumulativas
1. Conservar `baseline.json` y su hash externo. No regenerarlo para ocultar cambios.
2. Antes de cada fase, registrar lista exacta de archivos permitidos, justificación y prueba. Comparar con el ZIP original y el paquete inmediatamente anterior; documentar añadidos, modificaciones y eliminaciones. No eliminar originales sin aprobación expresa.
3. Por defecto congelar `data/`, `domain/`, `feature/`, manifiesto, Room, protocolos, servidor relay, configuración, dependencias, CI, APK y scripts existentes. Si una pantalla necesita cambios fuera de `gui/`, justificar archivo y limitarlo a presentación; cualquier cambio a reglas de negocio o comunicación queda fuera de alcance y requiere aprobación separada. No tocar contratos de seguridad ni privacidad.
4. Los recursos nuevos solo se incorporan si se usan y se validan; conservar assets originales, manifiestos y licencias. No cambiar permisos, visibilidad geográfica ni intercambio de datos por razones estéticas.
5. El verificador de fase 0 exige 0 modificaciones/eliminaciones de originales y únicamente los archivos nuevos enumerados. Es una herramienta de comprobación, no una barrera de seguridad. Para fases posteriores crear una política/verificador adicional con excepciones exactas, sin alterar la referencia original. Mantener un registro verificable de resultados.
6. Entregar ZIP completo acumulado con raíz `Arete-main/`, documentación y registro de cada fase. No publicar ni firmar una versión sin validación.

## Reproducción
Desde la raíz extraída: `python3 docs/redesign-pixel-ui/verificar_integridad.py` (sobre árbol limpio, sin archivos generados); o pasar la ruta de un ZIP acumulado fase 0. Para pruebas propias: `PYTHONDONTWRITEBYTECODE=1 python3 docs/redesign-pixel-ui/test_verificador.py`.
En un entorno Android configurado: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`; con dispositivo, `./gradlew :app:connectedDebugAndroidTest`. Registrar resultados reales y hacer pruebas físicas de comunicación y privacidad antes de distribuir.

## Siguiente fase
Identidad gráfica, catálogo de assets reutilizados/nuevos y piloto estático de Perfil. No incorporar todavía navegación, joystick ni cambio de comportamiento de mapa. Criterios: fidelidad visual, recursos separados, paleta accesible, sin regresiones y sin modificación de capas protegidas. Fase 0 estática completada; línea base ejecutable pendiente de entorno Android.
