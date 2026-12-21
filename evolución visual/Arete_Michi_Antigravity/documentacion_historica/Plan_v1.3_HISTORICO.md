# Plan por fases — Remasterización gráfica de los assets originales de Michi

**Proyecto:** Aréte  
**Versión del plan:** 1.3 — Acabado suavizado, heterocromía fija y personalización de color en la terminal  
**Base de auditoría:** `Arete-main (1).zip` (ZIP actualizado recibido el 20 de diciembre de 2026).  
**SHA-256 del ZIP:** `834352b4fb9b32ba112ba1570fa328c8860d45bfed6aeb94ba96b6f4c78d847a`  
**Estado:** inventario por archivo y comprobaciones estáticas de partida realizados; acabado suavizado aprobado; ocho paletas de referencia y heterocromía azul/oro definidas. Andre confirmó asignación inicial aleatoria y cambio voluntario mediante el Computador de Michi del hábitat. Piloto técnico e implementación pendientes.

## 1. Objetivo y alcance no negociable

Aumentar la calidad artística de Michi y de su entorno cyberpunk **trabajando sobre los recursos originales que ya existen**: mejorar definición, volumen, sombras, iluminación, materiales, texturas, coherencia de fotogramas y legibilidad en pantalla. El resultado debe parecer el mismo Michi y el mismo hábitat, mejor acabados, no una nueva interpretación del personaje.

**No crear personajes, mobiliario, mapas, accesorios, poses, animaciones o mecánicas nuevas.** No reemplazar recursos por imágenes generadas desde cero ni adquirir paquetes gráficos externos. Cada edición deberá partir de la imagen original específica. Andre autorizó el desarrollo artístico de variantes de color del mismo Michi; no son personajes, poses ni mecánicas nuevas. Los candidatos de nuevas paletas permanecerán fuera del repositorio hasta superar el piloto técnico. No modificar HUD, tema global ni navegación. La única adición funcional autorizada posteriormente por Andre es la personalización local del color en la terminal existente del hábitat, descrita separadamente en la sección 5B.

La intervención de producción de la remasterización gráfica se limita a archivos gráficos de una lista aprobada. Conservar nombres, formatos, dimensiones nativas, rejillas, posiciones, siluetas, transparencias, pies/anclajes, orden y cantidad de fotogramas, poses, geometría y proporciones. **No modificar código Kotlin, lógica, permisos, dependencias, mapas, colisiones, comunicaciones, Bluetooth, LAN, Mesh, llamadas, chat, IA de Michi, memoria, necesidades, evolución, autonomía ni persistencia.** No cambiar velocidad, tiempos, interpolaciones, hitboxes ni efectos procedurales existentes. Si una modificación gráfica requiere alterar alguno de estos contratos, se excluye de esa fase. **Excepción explícita de alcance:** para la personalización local de color (5B) se permite exclusivamente código de presentación/selección cromática y almacenamiento local independiente de esa preferencia. No se modificará la persistencia de progreso, datos de negocio, lógica de cuidado, reglas, comunicación, identidad ni protocolos. Mantener entregas y commits separados.

El trabajo artístico se realizará aquí, por etapas y sobre copias. La preparación técnica de cada recurso, su integración y validación en el proyecto se realizará con una IA local (Antigravity, OpenCode u otra herramienta con acceso al repositorio). El ZIP recibido permanece intacto.

**Ajuste de estrategia:** la numeración de fases marca responsabilidades y dependencias, no una obligación de terminar los 673 PNG antes de probar su viabilidad técnica. Tras la fase 2, ejecutar la fase 4 sobre el piloto en un directorio externo al proyecto y validar el resultado nativo (opcionalmente probarlo en una rama local aislada). Solo entonces ampliar a lotes de fase 3, alternando edición artística y procesamiento/validación técnica por familia. Así evitamos generar centenares de candidatos que no puedan adaptarse al juego. La IA local no sustituye el criterio artístico ni recibe autorización para modificar funciones existentes. Solo puede incorporar la nueva función cosmética delimitada en 5B, tras completar la validación de los assets. La rama habitual de Aréte no se modifica hasta contar con aprobaciones y comprobaciones.

La mejora de calidad se medirá por el resultado a resolución nativa y en el juego, no por una imagen ampliada espectacular. Conservar un original será preferible a integrar una versión peor o técnicamente incompatible.

## 2. Auditoría preliminar del proyecto actual

Se inspeccionó el ZIP y se leyeron los metadatos de las imágenes principales, los mapas, los consumidores de recursos relevantes y los verificadores existentes. Se visualizaron directamente el Michi adulto frontal, la cama, el atlas del hábitat y el atlas del mapa social. En la revisión 1.1 se compararon los píxeles de los PNG y se ejecutaron cuatro verificadores del proyecto en una copia temporal aislada. No se ejecutó Android ni se modificó el repositorio o el ZIP.

### 2.1. Inventario comprobado de recursos directos

Rutas relativas a la raíz `Arete-main/`.

| Familia | Ruta o patrón | Archivos | Tamaño actual |
|---|---|---:|---|
| Huevo | `app/src/main/res/drawable-nodpi/michi_huevo_*.png` | 11 | 64 × 64 |
| Bebé | `michi_bebe_*.png` en drawable-nodpi | 153 | 64 × 64 |
| Niño | `michi_nino_*.png` | 153 | 64 × 64 |
| Adulto | `michi_adult_*.png` | 153 | 64 × 64 |
| Anciano | `michi_anciano_*.png` | 153 | 64 × 64 |
| Atlas de suelo/hábitat | `app/src/main/assets/michi/habitats/atlas.png` | 1 | 256 × 128 |
| Arquitectura | `app/src/main/assets/michi/habitats/architecture/*.png` | 13 | 64 × 64, 64 × 70, 64 × 73, 64 × 75 |
| Objetos/variaciones | `app/src/main/assets/michi/habitats/props/*.png` | 34 | Variables, verificadas por archivo |
| Michi del mapa social | `app/src/main/res/drawable-nodpi/ui_michi_mapa_atlas.png` | 1 | 704 × 1024 |
| Cara del acceso de Michi | `app/src/main/res/drawable-nodpi/ui_michi_nav_face.png` | 1 | 36 × 36 |
| **Total de recursos directos** | | **673 PNG** | RGBA |

Los 623 PNG de personaje son fotogramas/poses individuales, no un spritesheet global. El conteo de 673 incluye esos sprites, 48 PNG de hábitat y 2 PNG de interfaz/mapa. No se detectaron imágenes vacías en estas familias. Se detectaron 50 PNG del personaje y 9 del hábitat con algún valor alfa intermedio: **no debe eliminarse indiscriminadamente la semitransparencia existente**, ni aplicarse un umbral global de alfa. Preservar el tratamiento original de cada imagen.

### 2.2. Familias de animación del personaje

Cada etapa no embrionaria (bebé, niño, adulto, anciano) contiene el mismo conjunto de 153 recursos:

| Grupo por etapa | Archivos | Contrato a conservar |
|---|---:|---|
| Reposo/direcciones (`idle`) | 4 | Orientación y pose base |
| Marcha (`walk`) | 16 | 4 direcciones, secuencia existente |
| Parpadeo (`blink`) | 3 | Mantener silueta y correspondencia con idle |
| Estados emocionales (`mood_*`) | 24 | Seis estados, cuatro direcciones |
| Dormir (`sleep`) | 4 | Pose de descanso y contacto |
| Comer (`eat`) | 15 | Numeración y particularidades por dirección |
| Beber (`drink`) | 24 | Fotogramas y posición de contacto |
| Rascar (`scratch`) | 24 | Patas, contacto y secuencia |
| Usar terminal (`terminal`) | 16 | Contactos y poses |
| Transición de descanso (`rest_transition`) | 3 | Continuidad con poses relacionadas |
| Gestos (`gesture_*`) | 20 | Orejas, cola, somnolencia y variantes |
| **Total** | **153** | Mantener cada nombre existente |

Huevo: 4 idle y 7 hatch. Conservar la relación exacta entre el primer fotograma de eclosión y `michi_huevo_idle_03`, así como entre el último y `michi_bebe_idle_south`. No añadir un octavo fotograma ni cambiar el orden.

Los gestos se derivan de poses idle o estados emocionales relacionados. No remasterizarlos como imágenes independientes desconectadas: mantener las igualdades, cambios localizados y diferencias que exige cada transición. En particular, los verificadores actuales comprueban coherencia de pies, parpadeo, rascado y eclosión.

#### Hallazgo de la segunda auditoría: reutilización de poses exactas

De los 623 sprites de personaje, **541 tienen contenido de píxeles RGBA distinto**. Hay 53 grupos de imágenes idénticas que contienen 82 copias adicionales. Las comparaciones se efectuaron sobre los píxeles RGBA decodificados, no sobre los bytes comprimidos del PNG. Esto no implica borrar archivos ni reducir animaciones; permite editar una pose base una vez y reutilizar el mismo resultado aprobado en todos los nombres equivalentes.

Ejemplos comprobados:
- Los siete archivos `michi_adult_drink_south_00.png`, `..._drink_south_05.png`, `..._eat_00.png`, `..._eat_05.png`, `..._rest_transition_1.png`, `..._scratch_south_00.png` y `..._scratch_south_05.png` comparten exactamente la misma imagen. Conservar los siete destinos.
- El grupo equivalente del anciano también contiene siete archivos; bebé y niño tienen grupos correspondientes de seis.
- `props/sun_food.png` y `props/sun_food_4.png` son idénticos en el original. Su igualdad debe permanecer.
- Los 80 gestos tienen requisitos de igualdad regional con su base; el verificador exige que las 16 filas inferiores de cada lienzo (filas 48–63) permanezcan idénticos a su pose base remasterizada. En las poses laterales de rascado específicas que comprueba el verificador, todo píxel opaco de la pose de reposo debe coincidir con el equivalente de los fotogramas de extensión; los cambios se restringen a las filas 38–63. No editar esas imágenes independientemente.

Preservar las igualdades explícitas y las igualdades detectadas en el manifiesto; preservar también diferencias visuales relevantes entre frames distintos. No sustituir un grupo de poses diferentes por una sola imagen, ni suavizar/eliminar su movimiento para pasar una comprobación. Para regiones compartidas, propagar el acabado de una base aprobada respetando la diferencia localizada original.

### 2.3. Hábitats: suelo, arquitectura y objetos

`app/src/main/assets/michi/habitats/maps.json` describe cinco mapas de 20 × 12 casillas: `arcade`, `laboratory`, `lounge`, `sanctuary` y `studio`. Es una referencia **de solo lectura**. No modificar sus tiles, colisión, portales, coordenadas, dimensiones, huellas, frameMs, pulseMs, tintes ni bibliotecas.

- Atlas de 256 × 128, rejilla de 8 columnas por 4 filas de 32 × 32: 31 índices válidos según el JSON. Conservar los índices y el espacio no utilizado. No escalar el atlas completo ni reordenar celdas. Respetar continuidad de azulejos y vegetación.
- Arquitectura (13 archivos): `corner_inner_a/b`, `corner_outer_a/b`, `door_closed`, `wall_console`, `wall_neon`, `wall_pipe`, `wall_vent`, `window_octagon`, `window_rect`, `window_round`, `window_square`. Mantener perspectiva, base, proporción y funcionamiento visual de las puertas.
- 18 objetos, representados por 34 PNG:
  - Estáticos: `bed`, `cabinet`, `hologram`, `kiosk_a`, `lamp`, `medical_station`, `plant`, `planter`, `recovery_pod`, `scratch`, `server_a`, `snake_tunnel`, `tropical`, `workstation`.
  - Variantes/fotogramas: `bowl` y sufijos _1–_3 (4); `fountain` y _1–_5 (6); `sun_food` y _1–_5 (6); `terminal` y _1–_3 (4).
- No modificar la posición aparente de camas, comida, agua, rascadores, terminales, túneles o estaciones médicas respecto a Michi. Las variantes deben conservar la información visual de lleno/vacío, uso y demás estados.
- `PixelHabitatBackground.kt` calcula altura de cada objeto y pieza arquitectónica a partir de relación ancho/alto y coloca objetos según su base y footprint. Los cambios de dimensión, relación de aspecto o margen transparente pueden afectar posiciones o áreas de interacción aunque el código permanezca intacto.

### 2.4. Mapa y acceso de Michi

`ui_michi_mapa_atlas.png` contiene 16 filas de variantes de paleta y 11 columnas de fotogramas de 64 × 64, total 176 celdas. El código `gui/mapa/MichiMapPalette.kt` fija `COUNT = 16`, `TILE = 64` y `FRAMES = 11`. `MichiMapaPixel.kt` recorta según estos índices y dibuja con `FilterQuality.None`. Mantener orden, dimensiones, distribución de paletas, direcciones y fotogramas, sin cambiar asignación de colores, identificadores, ubicación o movimiento. Mejorar una base antes de replicar las 16 variaciones sin intercambiar sus colores distintivos. La revisión verificó que en cada una de las 11 columnas las 16 filas de paleta poseen exactamente la misma máscara alfa. Mantener esa relación; transferir únicamente el tratamiento de píxeles de la pose a las variantes de color compatibles, preservando las diferencias entre sus colores originales. No generar las 176 celdas como imágenes independientes ni convertirlas en una única paleta.

El archivo `ui_michi_nav_face.png` de 36 × 36 debe conservar el mismo encuadre y tamaño; no rediseñar su botón. `MimiMapaSprite.kt` dibuja otro gato por Canvas, no es un PNG que pueda remasterizarse: queda fuera de la intervención.

### 2.5. Recursos vinculados a minijuegos — extensión separada

También se detectaron 69 PNG `miau_pixel_*.png` de 32 × 32 (MiauSnake/Bug Eater) y 22 PNG en `app/src/main/assets/ahorcado/pixel/`, incluyendo `michi_idle.png`, seis caras y recursos de escenario, teclado y corrupción visual. Estos 91 PNG no forman parte de los 673 directos.

Si se desea que los minijuegos compartan la misma calidad gráfica, se podrán remasterizar sus assets originales **en un lote posterior, aprobado explícitamente**. No modificar reglas, niveles, tablas, interfaz, bloques de colisión ni animaciones. Para MiauSnake mantener conexiones exactas de cabeza, cuerpo, cola y bordes de tiles; para Ahorcado conservar cada dimensión (32, 64 o 128), estados, recursos y modo por archivo (19 RGBA y 3 RGB comprobados). No convertir los fondos RGB en RGBA automáticamente. El `manifest.json` de Ahorcado registra SHA-256: una edición cambia el hash; no alterar el manifiesto silenciosamente ni desactivar validaciones. Solicitar aprobación para actualizar solo metadatos de integridad si fuera imprescindible; de otro modo no integrar ese lote.

### 2.6. Código y herramientas que consultar, NO cambiar

| Consumidor/verificador | Qué proteger |
|---|---|
| `gui/tamagotchi/PetScreen.kt` y `theme/SpritesMichi.kt` | Referencias R.drawable, tamaño dibujado y escalado nearest-neighbor (`FilterQuality.None`). |
| `MichiBodyMotion.kt`, `MichiGestureSprites.kt`, `MichiEvolutionMotion.kt`, `MichiHatchMotion.kt` | Secuencias, poses, duración, referencias. |
| `PixelHabitatBackground.kt` | Recortes del atlas, posición y dibujo de objetos, iluminación/tintes, acciones y caché de 8 MiB. |
| `HabitatInteraction.kt`, `HabitatNavigation.kt`, `HabitatAutonomy.kt` | Contactos, navegación y autonomía. |
| `gui/mapa/MichiMapaPixel.kt`, `MichiMapPalette.kt` | Atlas 16 × 11, orden de las paletas, índices. |
| `tools/michi-inmersivo/verificar_mapas.py` | Integridad PNG, dimensiones de fotogramas, mapas y accesos. |
| `tools/michi-inmersivo/verificar_sprites05d.py`, `verificar_gestos22a.py`, `verificar_pixel05.py` | Eclosión, rascado, gestos, anclajes, referencias, manifiestos. |
| `scripts/pixel_art/validar-sprites-pixel.py` | Validación de hojas bajo su contrato propio, no aplicarlo ciegamente a todos los PNG actuales. |

### 2.7. Línea base verificada en esta revisión

Estos cuatro scripts existentes se ejecutaron con Python sobre una copia temporal del ZIP, sin modificar sus fuentes ni escribir dentro del ZIP ni del proyecto activo:

| Script | Resultado de partida | Evidencia |
|---|---|---|
| `verificar_mapas.py` | Código de salida 0 | 5 mapas, 40 cuidados, 1009 casillas libres alcanzables, 119 contactos, 10 portales, 45 PNG comprobados por ese script |
| `verificar_sprites05d.py` | Código de salida 0 | 623 PNG válidos, 7 frames únicos de eclosión, 16 poses de rascado lateral, 7 referencias |
| `verificar_gestos22a.py` | Código de salida 0 | 80/80 gestos RGBA, diferencias, pies, conectividad y referencias |
| `verificar_pixel05.py` | Código de salida 0 | 623 sprites, 69 PNG del minijuego Bug Eater, 26 conectores idénticos, 6 retratos de Ahorcado, 692 referencias Kotlin resueltas; 12 parpadeos con máscara alfa conservada; manifiesto de Ahorcado válido |

El último script genera un informe dentro de la copia temporal; no se incorporó ese informe al proyecto. Estas pruebas constituyen una referencia estática comprobada, no una certificación de calidad artística ni de funcionamiento en Android. Repetirlas con los candidatos finales y en el repositorio local real. Cualquier nueva falla en estas comprobaciones se considera regresión.

Nota: el verificador histórico `verificar_sprites05c.py` exige exactamente 536 PNG y hashes históricos; el proyecto actual contiene 623. No se puede tomar ese número anterior como objetivo, ni forzar que pase borrando recursos o cambiando tests. Otros verificadores históricos pueden producir informes o exigir hashes de una revisión previa. Registrar la línea base y distinguir pruebas estructurales vigentes de comprobaciones congeladas. No ejecutar scripts de limpieza que sobrescriban imágenes sin revisar su alcance.

## 3. Dirección artística: remasterización fiel

Se ha constatado que el estilo original ya es pixel art cyberpunk detallado: silueta felina, orejas marcadas, ojos luminosos, pelaje oscuro violeta/azul, piezas mecánicas y acentos cian; el hábitat combina metal, superficies moradas y vegetación verde. Andre aprobó una nueva dirección visual a partir del candidato suavizado: **2D cyberpunk de acabado pulido, con contornos antialias, degradados controlados, luces suaves y materiales definidos, aunque pierda parte o todo el aspecto pixel art.** El smoothed master sustituye la anterior obligación de conservar la apariencia de píxeles escalonados. No cambiar las proporciones, pose, expresiones, silueta, orejas, cola, melena ni las piezas cibernéticas que identifican a Michi. Evitar render fotográfico, apariencia de juguete 3D, desenfoque artificial o exceso de brillo. No recolorear toda la escena de rojo por el tema de la aplicación: mantener su identidad propia y aplicar un acabado suave coherente también a los objetos y ambientes originales.

| Aspecto | Mejorar | No cambiar |
|---|---|---|
| Pelaje y cara | Sombras suaves, separación de mechones, volumen de mejillas/pecho y contraste en ojos | Forma, patrón, expresión de la pose e identidad de cada paleta |
| Piezas cibernéticas | Lectura del metal, bordes selectivos, reflejos y luces localizadas | Número, ubicación y geometría de piezas |
| Contorno | Claridad a escala real, masas de valor y puntos de luz | Máscara exterior y anclajes |
| Texturas de suelo | Reducir ruido visual, separar placas y materiales, conservar detalle | Límites de celdas, conectividad e índices |
| Vegetación | Racimos claros, profundidad, contraste de alturas dentro del dibujo | Silueta, ubicación, especies/objetos presentes |
| Mobiliario | Materiales, formas existentes mejor legibles, brillos controlados | Base, dimensión, silueta, estado y zonas de contacto |
| Animaciones | Coherencia de iluminación y detalles entre fotogramas | Pose, secuencia, duración y cantidad |
| Luces | Reflejos suaves y destellos localizados donde ya hay elementos emisivos | No introducir partículas/efectos nuevos ni halos que amplíen silueta |

Aplicar luces/sombras considerando el acabado existente y mantener criterios por familia. Suavizar el contorno de manera controlada, separar luces/sombras mediante gradientes sutiles y preservar claridad a tamaño real. Evitar desenfoque global, destellos que oculten la expresión, saturación excesiva y detalle fino ilegible. Los acentos brillantes deben coexistir con el tintado diurno/nocturno del renderer, no reemplazarlo.

El primer piloto de producción mantiene **la resolución nativa actual** para respetar el contrato de solo assets y código intacto. El máster artístico suavizado puede conservarse en alta resolución para referencia y exportación de prueba. Si el resultado a resolución nativa no reproduce el suavizado aprobado, no se autoriza automáticamente sustituirlo por un PNG HD: evaluar primero los consumidores del recurso, sus validaciones y el impacto visual. Una eventual ampliación o ajuste de muestreo exclusivamente gráfico deberá formularse como una extensión técnica explícita y ser aprobado por Andre antes de tocar código, dimensiones o contratos. El adulto frontal original mide 64 × 64, pero su caja de píxeles con alfa no nulo es (16, 3, 47, 59), con coordenadas finales exclusivas: solo 31 × 56 píxeles de área delimitadora. Así, agregar microdetalles a una versión de trabajo de mayor tamaño no garantiza que sean legibles en el juego. La prueba artística debe demostrar una mejora dentro de ese límite físico, respetando la distribución de los espacios transparentes. Se puede trabajar artísticamente sobre ampliaciones enteras de referencia (por ejemplo 4×, sin interpolación) para revisar detalles, sin que esa ampliación sea automáticamente un asset final. Un cambio de 64 a 128 multiplicaría por cuatro memoria decodificada de esa textura; y en atlases con recortes fijos rompería la rejilla sin cambios de código. Estos cambios no están autorizados en esta etapa; solo se contemplarán si se aprueba una extensión técnica visual con pilotaje, sin modificar ningún comportamiento o comunicación.

### 3.1. Variantes de color del mismo Michi

El adulto frontal suavizado fue aprobado por Andre como estándar. Se generó una lámina de concepto de ocho variantes, revisada después para mostrar en todas la heterocromía azul/oro solicitada. La lámina es referencia visual, no atlas funcional. Paletas iniciales en orden de izquierda a derecha y arriba abajo:

| Paleta | Pelaje y metal | Luces y melena (los ojos siempre son azul y oro) |
|---|---|---|
| Violeta (original) | Violeta oscuro y púrpura | Cian, lavanda clara |
| Obsidiana | Negro carbón y grafito | Cian frío, gris plata |
| Carmesí | Rojo escarlata y borgoña | Rojo/naranja luminoso, marfil |
| Azul eléctrico | Azul cobalto profundo | Cian eléctrico, azul hielo |
| Esmeralda | Verde esmeralda y teal | Verde menta/neón, menta clara |
| Magenta | Fucsia profundo y borgoña | Rosa neón, lavanda rosada |
| Perla | Blanco y plata, armadura gris lavanda | Cian frío, blanco violáceo |
| Ámbar | Dorado/ámbar y bronce | Dorado luminoso, crema |

Las ocho muestran la misma pose y diseño, pero la lámina generada puede incluir ligeras diferencias; no recortar ni integrar sus figuras como PNG definitivos. La variante violeta es la referencia artística y el recurso de respaldo seguro; no es el color inicial obligatorio, porque Andre eligió asignación aleatoria para Michi sin color registrado. Las demás deben construirse a partir de un máster por pose, con cambios de color controlados por zonas (pelaje, metal, melena, iris, áreas emisivas), no con ocho generaciones geométricamente independientes. Mantener las proporciones, alfa y anclajes entre variantes, además de conservar diferencias entre etapas de edad, estados emocionales y animaciones. La variante negra debe conservar contraste suficiente incluso en ambientes oscuros. El color sutil de felicidad, enfermedad y demás estados debe seguir legible. No reemplazar los colores semánticos de HUD ni alterar su tema.

El inventario de 673 PNG es el inventario original de partida, no un límite de la biblioteca de candidatos. No se autoriza multiplicar por ocho todos los archivos y atlas de forma automática. Proponer un proceso basado en másteres y máscaras de materiales/transformaciones por paleta, que puede generar variantes consistentes sin duplicar trabajo artístico. Evaluar almacenamiento y memoria antes de exportar variantes a producción.

### 3.2. Heterocromía permanente — requisito de identidad

**Todos los Michis, independientemente de su color, edad y estado, cuentan con el iris derecho azul eléctrico/cian y el iris izquierdo dorado/ámbar.** Convención elegida para mantener la lectura coherente: de frente, el observador ve azul a su izquierda y oro a su derecha. Esta asignación es anatómica, no dependiente de las coordenadas de la pantalla.

- Aplicar a las etapas bebé, niño, adulto y anciano, a todas las poses con ojos visibles, retratos, atlas social y cara del acceso. El huevo permanece sin ojos; las poses de espaldas, ojos cerrados, sueño o parpadeo mantienen su expresión y no añaden un ojo visible.
- Para las vistas este/oeste y acciones con giro, seguir el ojo anatómico visible. No reflejar horizontalmente una pose sin corregir la correspondencia de iris; no forzar colores en zonas de pelaje ni alterar la dirección o expresión. En efectos procedurales u overlays, conservar el comportamiento existente y el color base de cada iris.
- Crear máscaras de iris independientes de las máscaras cromáticas de pelaje/armadura. Las paletas de selección no pueden recolorear los iris ni intercambiarlos; el azul y oro son rasgos fijos. Conservar pupilas, reflejos, contornos y profundidad. Revisar a tamaño nativo, en luz diurna/nocturna y durante las animaciones.
- En los minijuegos, si se aprueba ese lote, mantener los colores fijos en los retratos existentes que muestren ojos; no alterar sus mecánicas.

**Separación funcional:** el mapa social ya asigna 16 paletas por identificador mediante `MichiMapPalette.kt`, incluyendo asignación local para evitar colisiones visuales. Las ocho paletas de hábitat no sustituyen ni reducen esos 16 índices. La nueva selección del color de Michi propio se diseñará en la fase 5B, confirmada por Andre, sin modificar la asignación social ni los protocolos existentes. La heterocromía sí debe aparecer también en los 16 colores de mapa cuando se actualicen sus imágenes.

**Evidencias de la dirección aprobada:** máster suavizado de referencia `exec-b83734cc-88e7-46f1-a15e-1d6cce9e8723.png` (anterior a la heterocromía; no utilizar sus iris como estándar); lámina de propuesta cromática previa `exec-5497471a-0010-4f23-a738-1af8e933a819.png`; lámina actualizada con heterocromía `exec-fa2fc411-d20b-484a-91df-1b1fbd17c800.png`. El máster individual definitivo debe incorporar los iris de la lámina actualizada. La lámina tiene fondo oscuro exclusivamente para comparar las variantes y no constituye un atlas ni un paquete de producción. Todas requieren evaluación técnica.

## 4. Fases y puertas de aprobación

### Fase 0 — Auditoría y congelación de la línea base (aquí)

Estado: completada la auditoría cuantitativa, equivalencias exactas, cuatro verificadores estáticos y manifiesto `Inventario_Michi_Arete_base.json` (673 registros, 54 grupos de equivalencia, 110 relaciones especiales y registros de celdas de ambos atlas). Preservar y contrastar los siguientes elementos al integrar:

- Crear un manifiesto por archivo con ruta relativa, SHA-256 del archivo, hash de píxeles RGBA decodificados, ancho/alto, modo, caja alfa, hash de máscara alfa, grupo/etapa/acción/dirección/fotograma, identificador de equivalencia exacta y relaciones con otros assets. Para atlas, registrar sus celdas con fila, columna e índice, hashes y caja alfa; distinguir los slots no usados.
- Guardar copia exacta de originales y capturas de referencia; el ZIP adjunto no se sobrescribe.
- Clasificar las 673 imágenes directas como candidatas; distinguir las variantes de mapa y el minijuego opcional. La lista se puede actualizar al verificar el repositorio local actual, nunca adivinando nombres.
- Registrar imagen base y relaciones especiales (fotogramas idénticos intencionalmente, poses derivadas, colas/patas compartidas, bordes de tiles).
- Producir una ficha de auditoría y un inventario completo, antes de generar candidatos.

**Salida:** inventario verificado y estructura de originales reproducible. No hay cambios del proyecto.

### Fase 1 — Guía visual y prueba de estilo (aquí)

Estado: dirección artística suavizada aprobada; lámina de paletas con heterocromía azul/oro generada; regla de ojos y selección inicial aleatoria confirmadas. Precisión de geometría y acabado nativo pendientes de validación técnica.

- Fijar el Michi adulto frontal real `michi_adult_idle_south.png` como primera referencia: conservar orejas, ojos, piezas mecánicas, pelaje, pose y proporciones; mejorar acabado de detalle dentro de su silueta.
- Utilizar directamente el PNG del ZIP como entrada de edición de imagen (no un prompt de generación desde cero). Trabajar únicamente en copias.
- Preparar una primera propuesta de edición artística controlada; iterar solo cuando sea necesario. Revisarla junto al original a escala real y ampliaciones enteras para auditar la geometría, sobre fondos comparables claro/oscuro y en el encuadre original. Evaluar el acabado suavizado también al tamaño real que utiliza la aplicación. No aumentar el personaje, redibujar la pose o recortar más estrechamente para aparentar una mejora.
- La herramienta de edición de imágenes puede devolver otra resolución o modificar formas pese a las instrucciones. Registrar la salida como candidato no apto para producción hasta comprobarla. No ocultar las desviaciones usando una máscara forzada o un reescalado que destruya detalles. Si el resultado no es útil a 64 × 64, retornar al máster aprobado, realizar retoque localizado/manual sobre la base original o mantener el original; no prometer acabado HD a 64 × 64. Si la limitación esta en resolución o muestreo del renderer, presentar una alternativa gráfica para decidir, sin cambiar código automáticamente.
- Criterios de aprobación visual: mejor lectura de ojos/pelaje/materiales, más volumen y contornos internos deliberados; apariencia original reconocible, misma expresión y pose, paleta coherente, contorno limpio y suavizado sin exceso de ruido. Un aumento de saturación, un filtro de nitidez o una ampliación por sí solos no constituyen una remasterización. En caso de que la calidad original sea superior, no forzar una modificación.
- Revisar que no se hayan inventado elementos, cambiado la identidad del original violeta (salvo las variantes de color expresamente solicitadas), introducido desenfoque o modificado la pose. El suavizado controlado sí está aprobado.
- Si la IA produce un buen concepto pero cambia silueta/encuadre, es candidato artístico no integrable. Reintentar o rechazarlo; no comprometer el original.
- La dirección suavizada fue aprobada por Andre; confirmar las paletas propuestas y el piloto técnico antes de pasar a lotes grandes.

**Salida:** modelo visual original/candidato comparados y guía de estilo breve. No se promete que la salida artística tenga dimensiones finales, rejilla o alfa correctos hasta la fase técnica.

### Fase 2 — Piloto de coherencia entre familias (aquí)

Tras aprobar el adulto frontal, trabajar sobre originales concretos y de uno en uno:

1. Vistas `michi_adult_idle_north.png`, `..._east.png`, `..._west.png`; asegurar identidad en cuatro direcciones.
2. Una secuencia de marcha adulta completa y un par idle/parpadeo; comprobar continuidad de ojos, reflejos, patas y cola.
3. `props/bed.png` como prueba de materiales y contacto, y `props/bowl.png` + variantes como prueba de estado.
4. Una selección de celdas del `atlas.png` tomadas de las originales, en particular metal y vegetación, sin cambiar los bordes que deben coincidir.
5. Comparación de conjunto en una previsualización estática del hábitat sin modificar el mapa.

**Puerta artística:** aprobación visual del personaje y del mundo en conjunto. Si algún tipo de recurso no mejora de forma convincente conservando su identidad, preservar su original; no aprobar un lote por obligación.

**Puerta técnica anticipada:** antes de generar más lotes, enviar únicamente ese piloto a la fase 4 para demostrar que puede recuperar la dimensión, máscara alfa, anclajes, bordes y relaciones de fotogramas originales sin perder el acabado. Idealmente comprobarlo en el dispositivo real con la IA local, en rama de prueba, sin modificar la rama habitual. Repetir el piloto artístico si falla; no pasar directamente a centenares de imágenes. Esta iteración temprana no autoriza cambios de funcionalidad.

### Fase 3 — Remasterización artística por lotes (aquí)

Solo después del piloto aprobado artística y técnicamente. Trabajar en grupos pequeños con revisión antes de continuar; cada lote aprobado vuelve a la fase 4 antes de iniciar o ampliar el siguiente. No se requiere enviar todos los candidatos juntos:

| Lote | Orden propuesto | Control obligatorio |
|---|---|---|
| A | Adulto: idle, walk, blink, mood, gestos, sleep/rest, eat/drink/scratch/terminal | Coherencia de referencias y contactos; preservar todos los frames |
| B | Bebé y niño | Rasgos de etapa, no convertirlos en adultos reducidos |
| C | Anciano | Rasgos de edad existentes y pose |
| D | Huevo y eclosión | Igualdades de fotogramas inicial/final con familias aprobadas |
| E | Atlas de hábitat y arquitectura | Continuidad de celdas, esquinas, ventanas y puerta |
| F | Objetos estáticos y animados | Coherencia de materiales, bases y variaciones de estado |
| G | Atlas del mapa y cara de acceso | Reutilizar coherentemente las 16 paletas y 11 columnas |
| G2 (visual) | Variantes cromáticas del Michi de hábitat | Generar másteres de color y máscaras de iris fijas a partir de poses aprobadas; fase 5B se ocupa de selección y persistencia local |
| H (opcional) | Recursos de los minijuegos | Aprobación separada, conservación de manifiestos y uniones |

La edición de una pose base debe servir para sus derivados. No generar cada fotograma de forma independiente con prompts que puedan variar la anatomía. La estrategia recomendada es editar primero las poses y materiales de referencia, después utilizar sus regiones/paletas aprobadas para retocar de forma coherente las demás poses originales; replicar exactamente el resultado de los grupos de igualdad registrados, sin eliminar ningún destino. Una vez fijados los másteres de referencia, el agente local puede propagar correcciones técnicas/artísticas deterministas estrictamente derivadas de los cambios aprobados, en lugar de aplicar un filtro global. Cualquier nueva decisión de forma, color o estilo debe regresar a revisión artística. No se debe intentar hacer 673 generaciones independientes. Mantener las diferencias de movimiento originales y propagar acabado, colores y materiales de manera controlada; en frames con igualdad de píxeles exigida, usar las mismas regiones remasterizadas. Si resulta inviable editar fielmente determinados frames con la herramienta artística, conservarlos y marcar pendiente para retoque manual.

**Salida:** candidatos individuales o conjuntos equivalentes identificados por ruta original y estado de aprobación. Revisar cada familia mediante comparación antes/después y, cuando sea posible, reproducción a velocidad original. Guardar un punto de recuperación por lote (originales de referencia, candidatos aprobados, manifiesto actualizado, muestra previa y notas). No exportar todavía como reemplazo definitivo ni declarar completados los 673 si no fueron comprobados. Los estados mínimos de seguimiento son: sin revisar, candidato artístico, aprobado visualmente, procesado, validado técnicamente, integrado, mantenido original/pendiente y rechazado. Diferenciar estos estados; «aprobado visualmente» no significa «listo para integrar».

### Fase 4 — Entrega a la IA local y procesamiento técnico

La fase 4 se ejecuta primero sobre el piloto y después sobre cada lote aprobado. La IA local recibe únicamente:

- Copias originales exactas y manifiesto (o referencia a los PNG originales del repositorio verificado).
- Candidatos artísticos aprobados a resolución de trabajo, uno por recurso o grupo claramente mapeado.
- Guía visual, comparaciones, decisiones por lote, recurso rechazado/pendiente y este plan.
- Un manifiesto de correspondencias con `ruta_original`, `sha_original`, `sha_pixeles_original`, `ruta_candidato`, `sha_candidato`, `dimensiones_objetivo`, `modo_original`, `sha_alfa_original`, `grupo_equivalencia`, `estado`, `sha_final` (cuando proceda) y notas de edición. Incluir la guía de relaciones exactas/regionales, de celdas y de contactos. El manifiesto de trabajo es externo al código; nunca reemplaza mapas o manifiestos propios de Aréte.

Estructura de trabajo recomendada fuera de `app/src/main`:

```text
michi_remaster/
  originales/
  candidatos_artisticos/
  aprobados/
  finales_validados/
  informes/
  manifiesto.csv
  Plan_remasterizacion_assets_Michi_Arete.md
```

La IA local podrá usar Pillow/ImageMagick u otros editores de imágenes para **procesamiento técnico**, no para reinterpretar el personaje. Ejecutar sobre copias, no hacer batch destructivo:

1. Verificar hash del original en repositorio real; detener si difiere.
2. Alinear y recortar candidato al lienzo original, sin mover la silueta, suelo, pies, centro ni punto de interacción. Ajustar a la rejilla lógica y usar una exportación de prueba con suavizado controlado; si la vuelta a dimensión nativa destruye el acabado, volver al lote artístico o proponer extensión técnica visual en vez de forzar un reescalado.
3. Mantener exactamente modo de imagen original (RGBA en los recursos directos, RGB en algunos fondos de Ahorcado si se autoriza su lote), ancho/alto y máscara alfa original en el piloto conservador. Para un piloto alternativo de antialias de borde, si el primero resulta insuficiente, proponer y aprobar separadamente una excepción puramente visual de valores alfa de borde, sin ampliar soporte, desplazar límites, cambiar geometría o romper igualdades de máscaras exigidas por poses relacionadas. No aplicar una excepción sin validación y autorización. No llevar a alfa binario recursos con semitransparencias preexistentes. No copiar una máscara si el contenido queda deformado; rechazar la edición. Limpiar únicamente artefactos generados, sin merma de detalles originales.
4. Mantener igualdades intencionales y grupos de duplicados exactos, continuidad de píxeles compartidos, bordes de tiles y anclajes. No cambiar las regiones comprobadas por los verificadores de gestos/rascado. Ensamblar atlases con sus rejillas exactas y comparar celdas individuales; mantener las máscaras entre variantes equivalentes de mapa y las transiciones de celdas en los mapas reales.
5. Exportar PNG sin pérdida, conservar nombres y carpetas; optimización de compresión solo sin cambiar píxeles. No convertir a JPEG ni cambiar tipo de archivo.
6. Comparar automáticamente dimensiones, modos, hash de alfa para cada PNG, cajas delimitadoras, vacíos, orden y conteo de archivos; confirmar hash de píxeles igual entre duplicados y relaciones regionales vigentes. Verificar que originales distintos necesarios para la animación sigan siendo distintos. Hacer revisión visual a escala real. Guardar informes y hashes de finales.

**Puerta técnica:** ningún archivo se copia a producción si falla la comprobación de contrato. No completar automáticamente recursos pendientes o rechazados. Si la máscara es idéntica pero hay recortes visuales, movimiento aparente o deformación interna, también se rechaza. Si no es posible restaurar el aspecto aprobado a dimensiones nativas, se devuelve la propuesta a la fase artística. Comprobar uno o dos resultados antes de procesar el resto de un lote. No convertir esta tarea en una mejora por filtro indiscriminado ni aplicar una edición general a recursos aún no aprobados.

### Fase 5 — Integración por lotes en el repositorio (IA local)

- Crear rama independiente con estado limpio comprobado y respaldo del trabajo ajeno; no usar limpieza global, reset destructivo ni sobreescribir cambios no relacionados.
- Antes de integrar, ejecutar línea base de compilación y pruebas en el repositorio vigente. Usar los cuatro resultados estáticos de la segunda auditoría como referencia y repetirlos localmente; no asumir que el ZIP es la revisión exacta del repositorio. Identificar verificadores que ya fallan o que están congelados por versiones antiguas.
- Copiar solo PNG aprobados en su ruta existente y con nombre idéntico; no añadir archivos de prueba ni originales dentro de assets de producción.
- Integrar primero el lote piloto y verificar pantalla real; luego por familias coherentes (no dejar media animación con estilo nuevo y media con estilo viejo). Un commit por lote y reversión precisa por commit si falla.
- Revisar `git diff --name-only` y `git status`: en producción solo PNG permitidos. No tocar Kotlin, JSON de mapas, dependencias, configuraciones, protocolos o validadores. Los informes de auditoría pueden permanecer fuera del repositorio. Si un manifiesto de integridad exige actualización, aplicar la política de aprobación del apartado 2.5.
- No usar un aumento de resolución que obligue a editar el renderer; mantener los contratos actuales.

### Fase 5B — Personalización cosmética local (IA local, extensión autorizada)

Esta fase debe ser un cambio independiente posterior a la validación de la biblioteca de sprites suavizados y sus ocho variantes iniciales, no una intervención de las funciones de cuidado o una reescritura del sistema de Michi. La interfaz existente de Computador de Michi está implementada en `gui/tamagotchi/PixelHabitatBackground.kt`, mediante `terminalChoice`. El diálogo ofrece **Desinfectar**, **Hangman** y **Cancelar**; las primeras dos acciones mantienen sus callbacks y condiciones actuales (`movementAllowed && allowed("terminal")`, ticket de cuidado CLEAN, `openTerminalGame()`).

#### 5B.1. Asignación aleatoria única y persistente

- Catálogo inicial: las ocho paletas de sección 3.1, usando IDs estables no traducibles (por ejemplo, `violeta`, `obsidiana`, `carmesi`, `azul_electrico`, `esmeralda`, `magenta`, `perla`, `ambar`). Incluir nombres y miniaturas de preview. No asignar el color por índice de UI o por nombre del usuario.
- Cuando un Michi propio válido aún no tenga un color registrado, seleccionar una única paleta al azar entre las disponibles (distribución uniforme como propuesta inicial, sin rarezas ni costes). Para nuevos Michis, inicializar al disponer de su identidad estable y revelar el color al eclosionar. Los Michis existentes sin preferencia también reciben una sola asignación aleatoria al activar la característica; esta es una decisión propuesta para cumplir el criterio aleatorio sin restablecer su progreso. El huevo conserva su aspecto original. Si Andre prefiere conservar el violeta en los existentes, ajustar solo esa política de inicialización antes de ejecutar la fase.
- Guardar inmediatamente la asignación y no volver a sortear al abrir pantalla, recomponer, cambiar hábitat, cerrar/reiniciar la app, evolucionar, curar o reiniciar el mismo Michi. Si el usuario cambia su color, la elección manual reemplaza el valor vigente y persiste.
- Vincular el estado local de apariencia a la identidad de la mascota y su propietario (referencia existente: `ownerId`, `personajeId`, `birthMillis`, utilizados por otros almacenes de Michi). Si ya existe un almacén compatible de apariencia en la versión real, reutilizarlo. Si no, preferir un almacén separado y privado, por ejemplo `MichiAppearanceStore`, que guarde solo el ID de paleta; no alterar el esquema de `PetEntity`, la serialización de mensajes, reglas de simulación, fecha de nacimiento o identificadores. El alta de una identidad realmente nueva inicializa otro color; un cambio de estado de la misma identidad no.
- Resolver de forma atómica la ausencia de preferencia para impedir dos sorteos simultáneos. Inyectar una fuente aleatoria comprobable para pruebas. Si falla el guardado, conservar el valor visual de respaldo (violeta) e informar/reintentar sin declarar éxito; no alternar colores en cada render. Un valor desconocido o una paleta no disponible se trata de modo seguro, sin borrar datos de la mascota ni bloquear el resto de la app.
- Respetar cierre de sesión, eliminación local, aislamiento de cuentas y limpieza de datos existentes; añadir únicamente la limpieza del nuevo almacén cuando corresponda. No utilizar servicios de sincronización, datos compartidos ni permisos adicionales. La preferencia es local a este dispositivo mientras no se autorice por separado otra modalidad.

#### 5B.2. Computador de Michi — cambiar color

Añadir una tercera acción **Personalizar color** en el diálogo existente del computador. No reemplazar, cambiar ni quitar Desinfectar, Hangman o Cancelar. Mantener el acceso mediante la interacción actual del objeto terminal, usando las mismas restricciones y condiciones existentes, además de comprobar que la persona es propietaria del Michi y que sigue siendo la identidad correcta. No permitir que visitantes modifiquen mascotas ajenas.

Flujo propuesto:

1. Pulsar/interactuar con la terminal y abrir el diálogo **Computador de Michi**.
2. Elegir **Personalizar color**. Mostrar las ocho miniaturas del mismo Michi con iris azul/oro invariable y marcar la paleta actual.
3. Seleccionar una miniatura para previsualizar con la etapa de vida y apariencia actuales, sin guardar todavía. No bloquear Desinfectar/Hangman por seleccionar color cuando se vuelva al menú.
4. Confirmar con **Aplicar**: verificar que el propietario, identidad y color siguen siendo válidos; guardar la preferencia local y luego refrescar la apariencia del Michi. Cancelar o retroceder descarta el borrador sin modificar nada.
5. Volver al hábitat manteniendo posición, estado, etapa, necesidades, XP, memoria, rutina, personalidad, animaciones, orientación y resto de datos. Ninguna recompensa, gasto de chispas, minijuego obligatorio, ticket CLEAN, transacción de cuidado, notificación o modificación del reloj. Cambio gratuito y libre las veces que se desee, como propuesta inicial.

Reutilizar componentes y tema original; la interfaz de elección es solo de la terminal, no un ajuste global de Aréte. Cerrar el selector o invalidar su confirmación si cambia el usuario, Michi, sesión o condiciones de acceso. No exponerlo en el perfil de un amigo, visitante ni en el HUD.

#### 5B.3. Aplicación gráfica y protección funcional

- Validar un máster de cada pose/dirección y aplicar la paleta mediante máscaras de materiales o derivaciones de textura controladas. Los iris son dos regiones fijas: derecho azul e izquierdo oro. Mantener las diferencias entre estados y las igualdades entre fotogramas. Evitar una multiplicación ciega de 623 × 8 PNG o texturas decodificadas simultáneamente; comparar memoria y tamaño APK. Elegir estrategia de generación/caché local que preserve todos los índices y requiera menor cambio gráfico.
- Aplicar el color elegido en las vistas locales que comparten la mascota propia, incluidas eclosión, hábitat, retrato y demás vistas que puedan resolver la misma preferencia sin tocar funciones. Respetar la continuidad entre último fotograma de eclosión y bebé frontal para cada variante. Los nuevos recursos/máscaras o código de selección son la excepción explícita al diff limitado a PNG en fase 5.
- Vista social: en el ZIP, el radar asigna 16 colores por ID local, independiente del color del hábitat. Conservar esa asignación y sus protocolos; aplicar la heterocromía a las imágenes del radar. Se puede mostrar la paleta del propietario en otros contextos locales únicamente donde la preferencia sea accesible sin interferir con la asignación existente. **No se promete que otros dispositivos vean instantáneamente el color elegido.** Para eso haría falta comprobar si existe un canal de apariencia ya compatible y, si no, una futura autorización específica, pues no se modificarán protocolos ni comunicación.
- Limitar los cambios de código a la UI del terminal, el resolutor/caché visual, el almacén de apariencia y su inicialización/limpieza estrictamente necesaria. Reutilizar permisos, estados y callbacks originales. No alterar `MichiMapPalette.assign`, BLE, LAN, Mesh, chat, sistema de llamadas, IA, identidad o modelo de negocio. No añadir APIs, campos a mensajes o tablas de servidor.
- Crear rama/commit separado para 5B después del piloto gráfico. Pruebas unitarias de inicialización aleatoria con fuente inyectada, persistencia, aislamiento por identidad/cuenta, error de guardado, selección/cancelación y recuperación segura. Pruebas UI de Computador (Desinfectar y Hangman se invocan como antes; personalización solo para propietario); pruebas de color en las cinco etapas, poses, reinicio, eclosión y estado. Comparar antes/después la totalidad de datos de Michi salvo el nuevo dato local de apariencia. Si alguna ampliación exige tocar reglas, protocolos o privacidad, detenerla y consultarla.

### Fase 6 — Verificación integral y rendimiento (IA local + revisión visual)

Ejecutar pruebas vigentes del proyecto, por ejemplo `./gradlew :app:assembleDebug :app:testDebugUnitTest` (confirmar variantes reales), y pruebas instrumentadas con emulador/dispositivo si está disponible. Usar `verificar_mapas.py`, `verificar_sprites05d.py`, `verificar_gestos22a.py` y verificadores compatibles tras inspeccionarlos. En scripts que generan documentos, ejecutar en copia aislada o separar el informe del diff de producción. No alterar pruebas para obtener verde.

| Validación | Aceptación |
|---|---|
| Inventario | Mismo número de recursos, rutas y dimensiones; hashes nuevos solo de candidatos aprobados |
| Transparencia | Hash de alfa original exacto por PNG, sin fondos, recortes ni sombras extra; preservar modo original |
| Equivalencias | Mantener igualdades exactas entre poses duplicadas y regiones compartidas; diferencias de frames originales necesarias para animar intactas |
| Animaciones | Misma dirección, secuencia, cantidad, tiempos y poses; sin parpadeo de texturas ni saltos |
| Contactos | Comer, beber, dormir, usar terminal, rascar, túnel y cuidados mantienen alineación |
| Etapas | Huevo → bebé → niño → adulto → anciano sin cambios de lógica; eclosión continua |
| Mapas | Celdas, colisiones, huecos, arquitectura, puertas y portales sin modificaciones |
| Escena | Misma composición en cinco hábitats, legible de día/noche, en zoom y orientación soportados |
| Mapa social | Mismas 16 paletas, 11 frames, movimiento, posición e identidad visual; máscaras coincidentes por columna |
| Minijuegos (si se aprueban) | Bordes y estados correctos, manifiesto válido, niveles/reglas intactos |
| Heterocromía | Derecho anatómico azul e izquierdo oro en todas las paletas y poses visibles, sin intercambiarlos al girar; estados cerrados/espaldas intactos |
| Color inicial | Sorteo único por identidad sin preferencia; permanece después de app cerrada, evolución y cambios de hábitat; no sortear dos veces |
| Terminal | Personalizar color confirma y persiste solo la preferencia; cancelar no cambia nada; visitante no puede cambiarla; Desinfectar/Hangman conservan acciones y permisos |
| Regresión | Sin cambios en persistencia existente, autonomía, necesidades, chat, llamadas, BLE, LAN o Mesh; pruebas existentes sin nuevas fallas. Único dato nuevo: preferencia local cosmética separada |
| Rendimiento | Comparación antes/después en mismo dispositivo y escena: memoria de texturas, arranque/carga, tiempo de frame y tamaño del APK; no degradación sostenida atribuible a assets |
| Diff | Fase 5: exclusivamente PNG autorizados; fase 5B: diff separado limitado a selección gráfica y preferencia local, sin cambios de lógica de negocio ni configuraciones |

Probar en las condiciones habituales y en dispositivos modestos, incluyendo Michi en movimiento y con objetos animados. Como las dimensiones finales se mantienen, la memoria RGBA teórica de cada textura no debería crecer; aun así, medir en ejecución y revisar memoria, GC y caché. Registrar valores base y candidatos con misma compilación/dispositivo/escena. No inventar resultados ni afirmar que los assets están integrados si no se compilaron y probaron.

### Fase 7 — Aceptación y cierre

- Andre compara capturas de los recursos aprobados en la app real y da visto bueno por lote.
- Entregar manifiesto final de sustituciones, hashes, recursos no cambiados y razones, capturas antes/después e informe de pruebas/rendimiento.
- Conservar originales y commits por lote para revertir solo el aspecto gráfico sin afectar el resto del proyecto.
- Un candidato que no cumpla identidad, contrato o rendimiento queda pendiente o se mantiene original. No es un fallo conservar un asset que ya tiene buena calidad.

## 5. Instrucción de traspaso para Antigravity u OpenCode

> Procesa primero un piloto aprobado, verifícalo sin modificar la rama habitual, y devuelve los resultados para aprobación antes de trabajar por lotes. Trabaja exclusivamente sobre los PNG originales especificados en el manifiesto aprobado. Recibe los candidatos de edición artística y procesa alineación, transparencia, dimensiones, rejillas, anclajes y exportación sin pérdida, sin crear contenido nuevo ni rediseñar. No modifiques ningún Kotlin, lógica de Michi, comunicación, permisos, persistencia, mapas JSON, dependencias, tema, HUD o configuración. Verifica hashes de la base real, trabaja en una rama separada, conserva originales, integra por lotes y comprueba todos los contratos y pruebas de regresión descritos, incluidos los grupos de igualdad de imagen, las relaciones de píxeles compartidos y las reglas de máscara alfa. No cambies validadores para hacer que pasen. Si un recurso no se puede adaptar fielmente sin modificar código, detén ese recurso y repórtalo: no improvises un cambio funcional. Presenta las diferencias visuales, el diff de archivos y los resultados reales de las pruebas antes de considerar el lote terminado.

**Instrucción adicional para la fase 5B (solo después del piloto gráfico aceptado):** implementa de forma separada la asignación aleatoria inicial de paleta por identidad y el acceso **Personalizar color** en el Computador de Michi existente. Guarda solo la preferencia en almacenamiento local privado, sin cambiar la evolución, necesidades, memoria, personalidad, XP, transacciones ni comunicación. Conserva Desinfectar, Hangman y Cancelar. La heterocromía se mantiene fija para todos los colores. No añadas permisos, servidor, campos wire ni alteres la asignación de paletas social. Informar y detener cualquier requisito de ampliación de alcance.

## 6. Criterio de terminado

- [ ] Inventario completo de los recursos reales, con originales preservados.
- [ ] Michi adulto de referencia y guía artística aprobados.
- [ ] Piloto de personaje, animación, objeto y suelo aprobado visualmente y validado a resolución nativa en la fase 4 antes de ampliar lotes.
- [ ] Todos los lotes seleccionados revisados; pendientes explícitos.
- [ ] PNG finales preservan formato, dimensiones, hash de alfa, anclajes y referencias; igualdad exacta de equivalentes y continuidad regional.
- [ ] Mismos mapas, mecánicas, comunicaciones, navegación y comportamiento existentes.
- [ ] Iris derecho azul e izquierdo dorado fijos en todas las paletas, etapas y vistas visibles.
- [ ] En la fase 5B, asignación aleatoria inicial persistente, cambio confirmado en el computador solo por propietario, acceso existente a Desinfectar/Hangman intacto, sin modificar el progreso.
- [ ] Pruebas estructurales, compilación y regresiones ejecutadas y documentadas.
- [ ] Comparación artística y rendimiento validados en dispositivo; vuelta atrás disponible.
- [ ] Ninguna incorporación no autorizada a producción.

## 7. Decisiones y límites de esta entrega

La segunda revisión confirma que procede una remasterización estrictamente visual. Se verificaron cantidades, tamaños, duplicados exactos, máscaras equivalentes de las paletas de mapa y cuatro comprobaciones estáticas. El inventario detallado por archivo ya está persistido; falta ejecutar Android y comprobar los candidatos. El cambio metodológico más importante es validar el piloto técnicamente antes de ampliar la edición artística: fases 3 y 4 se alternarán por lotes, no se esperará a acabar las 673 imágenes para detectar una incompatibilidad.

Se mantiene la resolución nativa para el piloto conservador y proteger recortes/verificadores; la calidad real del suavizado se comprobará en pantalla. No se garantiza que un máster HD pueda verse igual con el muestreo actual. En caso de limitaciones, se propondrá retoque o alternativa exclusivamente visual con autorización antes de modificar contratos. El acabado suavizado está aprobado y las ocho paletas con heterocromía son propuestas visuales aún no integradas. Andre confirmó el color inicial al azar y el cambio en el computador existente. La selección/persistencia local es la única extensión funcional autorizada en este plan y está separada en fase 5B; los minijuegos completos y cualquier sincronización nueva entre dispositivos quedan fuera de alcance. **Se crearon únicamente candidatos artísticos externos al proyecto; no se han modificado los assets originales ni el código.** Se verificó que el SHA-256 del ZIP sigue siendo el indicado en la cabecera.

**Siguiente paso:** ajustar el máster adulto frontal con heterocromía, realizar un piloto con vistas laterales y posterior, una animación y una muestra de mobiliario/escenario; antes de extender el trabajo, validar el resultado real del máster suavizado a resolución nativa y con las relaciones de animación existentes. No sustituir archivos ni iniciar las 673 remasterizaciones por lotes hasta superar la puerta técnica.
