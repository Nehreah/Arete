# Fase 22A — Gestos y expresiones en reposo

Base: proyecto original + parche acumulativo 00–16 + fases 17, 18, 19, 20, 21A, 21B y 21C. Extraer este ZIP directamente en la raíz (gradlew). No altera reglas de cuidado, edad, memoria, premios o transporte social.

## Implementación
- 80 poses nuevas de 64 × 64 RGBA: 16 orejas neutras, 12 cola neutra, 12 párpados neutros, 16 orejas felices, 12 cola feliz, 12 párpados cansados. Cada una procede del sprite existente de su etapa, dirección y paleta. Se modifica localmente la postura con desplazamientos de 1–2 píxeles y una combinación de párpados abiertos/cerrados; no son dibujos anatómicos completos. La cola y los ojos no se animan desde atrás; la oreja sí. Esto evita modificar el manto del anciano desde atrás.
- La escena traduce emoción temporal a intención visual. La política selecciona oreja para curiosidad, cola para alegría/juego, alternancia para calma y párpados para cansancio (cuando la paleta lo permite). Si la intención pide cuidado urgente, se inhibe el gesto. No modifica el cerebro.
- Intervalos de 2,2 a 6,5 s según intención; poses de 180, 320 y 650 ms. Se vuelve a la pose anterior. Cambiar identidad, etapa, dirección, emoción, elegibilidad o paleta reinicia el reloj. No se activa en vista antigua, huevo ni otras especies.
- Respeta el control de movimiento decorativo, segundo plano, ahorro energético, menús, cuidados, marcha, sueño, caricias y evolución. El parpadeo existente tiene prioridad.

## Pruebas
`bash tools/michi-inmersivo/verificar_fase22a.sh`: 5056 comprobaciones de política JVM, 480 combinaciones de selector compilado con stubs de R y enums (no es compilación Android), 80 recursos con pies intactos y conectividad comprobada. `python3 tools/michi-inmersivo/verificar_recursos16.py`: 623 Michi, 69 Bug Eater, seis retratos, 692 referencias. `python3 tools/michi-inmersivo/verificar_mapas.py`: cinco mapas. Registros adjuntos. Gradle no pudo descargar la distribución por DNS (UnknownHostException), sin APK ni prueba visual en dispositivo. El script generar_gestos22a.py reproduce los recursos desde los originales existentes; no es necesario ejecutarlo para instalar. GESTOS.png compara poses neutras.

## Pendientes
Verificar visualmente la intensidad de gestos y las transiciones de color y posición en dispositivos, incluyendo los cinco hábitats y cuatro etapas. Falta redibujo anatómico de masticación, descanso/despertar, metamorfosis, expresiones de alegría/curiosidad con más poses corporales y movimientos de cola posteriores. Esta fase 22A es parcial. No se han modificado las funciones de comunicación real ni su estado experimental. Los verificadores de integridad históricos conservan los hashes de su propia fase; no son un manifiesto de la versión 22A.
