# Miau Snake 1.0 — Checklist de publicación

## Código
- [x] Los mapas están en `app/src/main/assets/miausnake/levels/` y el validador reconoce los recursos Pixel Art.
- [ ] `./gradlew :app:testDebugUnitTest` en verde para el candidato.
- [ ] `python3 scripts/miausnake/phase7_check.py .` → 0 bloqueos.
- [ ] `./gradlew :app:assembleRelease`: probar menús, retos y partida con el APK candidato.
- [ ] Spike 16 vs 24 px **cerrado** y documentado (los mapas están a 20×28).
- [x] `MiauSnakePlaytestScreen` se limita a `src/debug`, según el validador del proyecto.
- [ ] Validar la cercanía en teléfonos y registrar métricas antes de habilitar la función. Mientras `MIAUSNAKE_CERCANIA` esté en `false`, la revisión de distribución mantiene el bloqueo.

## Calidad
- [ ] [Matriz QA](QA_MATRIZ.md) completa en ≥ 4 teléfonos.
- [ ] Pasada con TalkBack real (pruebas 27–29).
- [ ] Sin cierres ni ANR en la consola de la build de prueba durante 7 días.

## Documentos y versión
- [ ] [Privacidad del juego](PRIVACIDAD.md) revisada; línea en la ficha de la tienda.
- [ ] [Registro de cambios](../CHANGELOG.md) actualizado.
- [ ] `versionCode` superior al distribuido y firma de distribución validada.

## Distribución de prueba
- [ ] Build firmada a 5–10 personas (mezcla de modelos).
- [ ] Recoger resultados por dispositivo con la [matriz QA](QA_MATRIZ.md) y corregir lo bloqueante.
