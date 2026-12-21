# Pruebas de Aréte

Ejecuta los comandos desde la raíz con JDK 21 y el Android SDK que declara [`app/build.gradle.kts`](../../app/build.gradle.kts). La suite JVM no necesita teléfonos ni un relay público. Las pruebas que simulan Android usan Robolectric.

## Pruebas automatizadas

| Área | Cobertura | Qué falta comprobar en campo |
|---|---|---|
| BLE y LAN | `GattFramerTest`, `AutenticacionSesionGattTest`, `GattBackpressureYServicioTest`, `AutenticacionWifiLanTest`: fragmentos, sesión autenticada y contrapresión. | Descubrimiento en frío, negociación MTU, carga simultánea, ahorro de batería, hotspot y aislamiento LAN. |
| Rutas y mensajes | `MessageRouterMeshTest`, `AislamientoAlmacenesYCuotasTest`, `ChatRestringidoSeguridadTest`: prioridad de rutas locales, réplica, almacenamiento, reintento y recibos de mensajes directos. | Serie larga de cambios Wi‑Fi↔datos con relay controlado, pérdida de recibos y replicación restringida entre tres teléfonos. |
| Relay Nostr | `NostrRelayTransportTest`, `InternetMeshRelayCursorsTest`, `InternetMeshPrivacidadUbicacionTest`: consultas parciales, cursor por buzón y exclusión de ubicación. | Relay WSS controlado alcanzable desde Wi‑Fi y datos móviles; volumen, VPN y portal cautivo. |
| Encuentros | `GestorEncuentrosTest`: identidad de sesión, confirmación antes de compartir, cálculo de ruta y cancelación durante la confirmación. | Caducidad, pérdida de enlace y GPS antiguo en varios modelos. |
| Datos y migraciones | `AppLocalDatabaseMigrationTest` y pruebas instrumentadas de Keystore, alta de comunidad, RSVP, outbox y borrado desde Ajustes. | Actualizaciones desde instalaciones previas con datos representativos y cambios de cuenta. |

```sh
./gradlew :core:domain:test :feature:juegos:test :feature:ahorcado:test :feature:miausnake:test testDebugUnitTest
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
python3 scripts/validar-integridad-entrega.py
python3 scripts/validar-descentralizacion-soberana.py
python3 scripts/miausnake/phase7_check.py . --ci
```

Para ejecutar solo las regresiones de conectividad y encuentros:

```sh
./gradlew :app:testDebugUnitTest \
  --tests '*MessageRouterMeshTest' \
  --tests '*AislamientoAlmacenesYCuotasTest' \
  --tests '*GestorEncuentrosTest'
```

Para las pruebas instrumentadas, conecta un emulador o un dispositivo de prueba y ejecuta `./gradlew :app:connectedDebugAndroidTest`. Deja conectado solo el equipo de prueba: la variante debug tiene el mismo identificador de paquete que el release y una firma distinta.

El recorrido que borra los datos de la app se ejecuta aparte en una instalación descartable. Una vez instalados el APK debug y el APK de pruebas, sustituye `SERIAL_DE_PRUEBA` por el identificador del emulador o teléfono de prueba:

```sh
adb -s SERIAL_DE_PRUEBA shell "run-as com.renea.arete_social sh -c 'mkdir -p files && touch files/marca-borrado-e2e.txt'"
adb -s SERIAL_DE_PRUEBA shell am instrument -w \
  -e class 'com.renea.arete_social.gui.auth.perfil.DialogoEliminarCuentaTest#confirmarBorraElSandboxConLaRutaDeProduccion' \
  -e borrado_e2e true \
  com.renea.arete_social.test/androidx.test.runner.AndroidJUnitRunner
adb -s SERIAL_DE_PRUEBA shell run-as com.renea.arete_social ls -la
```

Android termina el proceso de instrumentación al borrar los datos. La comprobación se hace desde el host: la marca desaparece, el almacenamiento privado queda vacío y la app vuelve a la bienvenida al reabrirla.

## Validación física y publicación

- La [matriz de campo](auditoria/PLAN_IMPLEMENTACION_AUDITORIA.md#matriz-de-validación-y-medición) registra el APK exacto, el medio activo, el estado de pantalla y los resultados con los dos Motorola. La primera muestra valida funcionalidad en esa pareja; para cerrar el p95 se necesitan las repeticiones definidas en la matriz.
- Un resultado en emulador o con un transporte simulado no valida la radio, la conmutación celular ni las políticas de un relay real.
- El control de distribución de Miau Snake está en la [lista de salida del juego](../guias/miau-snake/CHECKLIST_RELEASE.md). La verificación del APK en CI ejecuta `phase7_check.py . --ci`: la validación física pendiente se registra como aviso y debe completarse según la checklist antes de distribuir.

## Última verificación — 13 de diciembre de 2026

- **JVM:** 1.335 pruebas en 194 suites, sin fallos ni omitidas. Incluye cinco regresiones nuevas de enrutamiento, entrega de DMs y cancelación de encuentros.
- **Android:** `:app:assembleDebug` y `:app:assembleDebugAndroidTest` generaron APK con firmas verificadas. Las pruebas instrumentadas no se volvieron a ejecutar en esta revisión.
- **Herramientas:** integridad de entrega 10/10, arquitectura descentralizada 4/4, 9 pruebas del validador de recursos de Miau Snake y 11 del verificador de inventario de fase 25. La revisión estática de Miau Snake conservó el aviso de cercanía pendiente.
