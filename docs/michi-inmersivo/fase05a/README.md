# Fase 05A — Pixel art, túnel y minijuegos (primera entrega)

Aplicar tras las fases 00, 01, 02, 03 y 04, descomprimiendo el ZIP en el directorio que contiene `gradlew`. Los archivos tienen rutas relativas a esa raíz. No se incluyen cambios de las fases anteriores que no se modificaron de nuevo.

## Implementado

- 12 PNG originales de parpadeo, editados localmente sobre las poses de reposo de bebé, niño, adulto y anciano (sur/este/oeste). La silueta alpha se mantiene idéntica; norte no requiere ojos visibles. Los sprites nuevos se eligen solo en reposo normal, sin cuidado activo, sueño, marcha, corrupción o cambio de ánimo. No se modifica otra especie. El reloj de parpadeo existente se reutiliza. La lámina PNG muestra original y variante; no se incluye en el APK.
- Snake: se han retirado los puentes diagonales y las rotaciones de sprites de extremos en curvas. Los conectores de las piezas existentes coinciden exactamente (26 perfiles). Los extremos rectos interpolan independientemente, con tratamiento de bordes envolventes y crecimiento; las curvas se muestran mediante cambio de pose discreto. No se altera simulación, reglas, transporte ni recompensas. Es una decisión visual deliberada, pendiente de comprobar fluidez en teléfono.
- Túnel: se retira el escalado no uniforme del gato completo. Se usan cabeza, cuerpo y cola de Bug Eater en cuatro direcciones, con tamaño uniforme, disolución reversible y sin doble cabeza visible. Se conserva PetView compuesto y se mantienen los tiempos y recorrido de la fase anterior. Esta transición usa el diseño común de Bug Eater, no cuatro modelos evolutivos distintos: queda pendiente el arte específico por etapa.
- Glitches: el ciclo existente de los seis insectos se extrajo a una función comprobable, manteniendo periodos y fotogramas y evitando desbordamiento del reloj. Sigue independiente del consumo; las imágenes de insectos existentes no se sustituyen.
- Hangman: se reutilizan seis retratos; una política compartida vincula las expresiones a los cambios reales de estado en partida individual y cooperativa, incluyendo victoria, derrota y reinicio. Se preserva el teclado adaptable existente. No se cambian reglas, protocolo, campaña ni recompensas.

## Pruebas ejecutadas

- `bash tools/michi-inmersivo/verificar_fase05.sh`: 81.451 comprobaciones de política visual Kotlin pura; no son pruebas de render Android. Una primera ejecución detectó un residuo de opacidad al progreso 1; corregido con salida explícita y repetido exitosamente.
- `python3 tools/michi-inmersivo/verificar_pixel05.py` (requiere Pillow): dimensiones, RGBA, presencia, silueta de 12 variantes, conectores, hashes Hangman y referencias de recursos. `SPRITES.tsv` contiene inventario, bbox alpha y SHA-256; no certifica las anclas lógicas o duraciones. Los tamaños y hashes no equivalen a aprobación artística.
- `python3 tools/michi-inmersivo/verificar_mapas.py`: 5 mapas, 40 objetos, 1.009 casillas, 119 contactos, 10 portales y 45 PNG.
- 14 fuentes Kotlin analizadas con PSI, incluyendo la prueba independiente. Sin errores sintácticos; sin resolución completa de símbolos de Android/Compose.
- `bash gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug`: bloqueado por `UnknownHostException: services.gradle.org`. No se generó APK. No se ha validado visualmente en Android ni probado multijugador real en esta entrega.

## Pendientes de la fase 05B

- Redibujar poses anatómicas intermedias de descanso y despertar por etapa, masticación y bebida, rascado y tecleo, revisar expresiones restantes, huevo, eclosión y metamorfosis.
- Revisar contacto de 32 combinaciones etapa/dirección/recipiente, anclajes y oclusión de muebles, iluminación y transiciones de los cinco escenarios. Auditar visualmente las acciones a tamaño nativo y ampliado.
- Refinar transformación del túnel por etapa (especialmente accesorios del anciano); valorar fluidez del giro en Snake, rival, túneles y crecimiento. Validar teclado/expresiones Hangman en vertical y modos completos. No declarar cierre hasta compilar y comprobar dispositivo.
- Repetir pruebas de fases previas y validar compilación, rendimiento y tamaño compilado.

La fase 05 permanece abierta. No se inicia la fase 06 hasta entregar el siguiente bloque de correcciones gráficas. `ARCHIVOS_SHA256.tsv` contiene hashes de archivos nuevos y reemplazados en esta entrega; el hash de la base es la versión acumulada al final de fase 04.
