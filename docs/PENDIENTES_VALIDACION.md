# Validaciones pendientes de Aréte
Pendientes para depsues

La revisión de implementación de la auditoría está cerrada. Esta lista recoge las comprobaciones físicas que quedaron abiertas; el detalle y los resultados están en la [matriz de auditoría](seguridad/auditoria/PLAN_IMPLEMENTACION_AUDITORIA.md#verificación-final-con-dos-teléfonos-del-release-con-r8).

**Candidato de referencia:** R8 firmado, `Nika`, `versionCode 1`, SHA‑256 `ffc1b74799b48fcd2e3c2f41125af89ee0d5f1443d9142ad8886b3ceba8d4b9a`. Se instaló ese archivo en un Motorola Edge 50 Neo (Android 16) y un Moto G86 Power 5G (Android 15), conservando las sesiones. No se reemplazó el APK de la web.

## Con dos teléfonos

- [ ] **Snake competitivo:** invertir anfitrión e invitado, repetir el recorrido de curvas y medir gesto → giro visible por separado de la duración de fotograma. La comparación inicial por Wi‑Fi con el Edge como anfitrión ya mostró menos pausas.
- [ ] **Snake, cambio de radio aplazado:** comprobar que el invitado recibe tableros y puede girar por BLE mientras el Wi‑Fi sigue apagado. En el primer corte se quedó esperando; ambos retomaron el duelo al volver el Wi‑Fi, con pasos de 300 ms. Probar también un duelo iniciado en BLE.
- [ ] **Cartas:** confirmar que una carta enviada desde el perfil aparece en la bandeja del otro teléfono y persiste tras reabrir la app.
- [ ] **Comunicaciones:** completar BLE aislado, LAN, datos/relay y cambio de radios en ambos sentidos con el candidato actual. Verificar «Cercanos», mensajes y recibos, amistades, encuentros y latencias según la matriz.
- [ ] **Michi:** completar invitaciones en ambos sentidos (rechazo y caducidad incluidos) y partidas BLE/LAN de Snake y Ahorcado. Ya se verificó una invitación a Snake en segundo plano por Wi‑Fi: tocarla abrió «Aceptar» y «Rechazar» sin aceptar automáticamente.
- [ ] **Datos y funciones restantes:** completar los casos de cambio de cuenta, borrado, transferencia entre dispositivos, reanudación de archivos LAN, acceso a adjuntos y aviso de denuncia no disponible, según la matriz.

## Dependencias externas

- [ ] **Tercer teléfono:** comprobar réplica de una publicación, sus cambios y su foto con el autor desconectado, reenvío de archivos y casos con un tercero sin acceso.
- [ ] **Servidor activo:** comprobar el anuncio de baja remota de Bitácora; la composición actual no tiene repositorio remoto para ese recorrido.

## Mejora de producto

- [ ] **Hacer más claros los fallos en los recorridos existentes.** Empezar por Cartas, «Cercanos», mensajes e invitaciones. Distinguir entre permiso faltante, pérdida de enlace y fallo de guardado cuando la app pueda identificar la causa. Mostrar qué puede hacer la persona a continuación (habilitar un permiso, reintentar o esperar), sin atribuir a la conexión un error de almacenamiento. Priorizar la fiabilidad y la claridad antes de añadir funciones.

Integrar código en `main` y publicar un APK son pasos distintos. La publicación queda pendiente hasta que el APK firmado exacto supere la matriz y sus resultados queden registrados.
