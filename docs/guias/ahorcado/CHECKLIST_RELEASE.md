# Checklist de Release — El Ahorcado de Michi

- [x] Fases 0–4: núcleo puro JVM, contenido validado con fuentes en dominio público/tradicional, modo individual, guardado por jugadas, integración con sesiones de Michi y campaña de 25 niveles.
- [x] Fase 5: códec propio (`AHM1`), canal `CANAL_AHORCADO_MATCH` registrado en `CANALES_CONTROL_P2P`, máquina `DueloMachine`, coordinador `DueloCoordinator` con verificación de firma y versión de contenido, y pruebas sobre red simulada con pérdida, duplicación y reordenamiento.
- [x] Fase 6: modo cooperativo local (`CoopConfig`, `CoopJugadaWire`, `CoopAckWire`, `CoopFinWire`, `CoopMachine`, `CoopCoordinator`, `CoopHub`) con errores por jugador, salto de turno tras eliminación, cierre por jugada inválida o desconexión y pruebas de red simulada.
- [x] Fase 7: accesibilidad (`>= 48 dp`, `>= 12 sp`, semántica `heading`/`liveRegion`/`contentDescription`, sin depender solo del color) y pruebas de higiene de release (`AhorcadoReleaseHigieneTest`).
- [ ] Prueba de campo final entre dos teléfonos físicos para duelo y cooperativo por BLE / Wi‑Fi LAN.
