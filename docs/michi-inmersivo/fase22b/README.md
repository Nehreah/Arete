# Fase 22B — Continuidad corporal (entrega parcial)

Base: proyecto original + acumulativo 00–16 + 17–20 + 21A–C + 22A, en ese orden.
Instalar descomprimiendo el ZIP directamente en la raíz donde está `gradlew`.

## Cambios
- Nueva política visual `MichiBodyMotion`: subida mirando al norte con fotogramas de marcha, giro al este entre 82 % y 94 % del progreso, postura frontal al final. Retirada ante cancelación/rechazo mirando al sur; se conserva el desplazamiento original de la cama. El giro sigue siendo discreto, no una rotación anatómica dibujada.
- `PixelHabitatBackground`: utiliza esa política y conserva orientación de salida; mantiene el descenso por despertar existente. La acción visual `bed_turn` no es un cuidado ni genera transacciones.
- `PetCanvas`: la acción visual selecciona los sprites de marcha o reposo por etapa; la masticación frontal recupera `eat_04` en la retirada; las demás direcciones conservan sus fotogramas. Durante una evolución observada se utiliza la pose neutra y no se intercalan parpadeos o gestos. Se conserva el fundido anterior.
- No se modifica ningún PNG, colisión, duración, inventario, regla de evolución, recompensa ni permiso social.

## Verificación reproducible
`bash tools/michi-inmersivo/verificar_fase22b.sh`

Resultados de la ejecución: 70.432 comprobaciones de política visual y duraciones; 5 mapas; 623 sprites Michi; 69 sprites Bug Eater; 6 retratos Hangman; 692 referencias resueltas. Regresiones: 309.763 de despertar, 28.546 de evolución, 5.056 de gestos y 480 del selector de gestos con recursos simulados. Registros adjuntos.

`bash gradlew :app:compileDebugKotlin --no-daemon` no pudo descargar Gradle 9.5.0 por UnknownHostException (services.gradle.org). No se certifica compilación Android.

## Pendientes y aceptación visual
- En cada etapa, comprobar subida frontal a la cama, giro, apoyo de patas, animación de descanso, despertar y salida; interrumpir antes de confirmar, durante el giro y durante la retirada. Verificar que la transacción no se repite.
- Comprobar las cuatro direcciones de comida normal y solar; revisar mandíbula y contacto con recipientes, pausa y retorno. Los tiempos originales de 6,4 y 7,68 s se conservan.
- Probar evolución tranquila, durante marcha, al despertar y al cambiar de mascota. No debe aparecer la etapa anterior de otra mascota ni un gesto intercalado.
- Sigue pendiente el redibujo anatómico completo del paso frontal a la postura reclinada, la masticación lateral/posterior y la metamorfosis real entre etapas. Esta entrega no produce nuevos sprites ni certifica el refinamiento artístico. Validar visualmente en Android.
