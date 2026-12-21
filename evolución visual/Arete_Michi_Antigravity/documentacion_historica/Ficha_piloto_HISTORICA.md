# Ficha del piloto artístico — Michi adulto frontal

**Estado:** candidato artístico 01, pendiente de aprobación de Andre. No aprobado técnicamente, no integrar.

## Origen

- Recurso base: `app/src/main/res/drawable-nodpi/michi_adult_idle_south.png`
- ZIP original: `Arete-main (1).zip`
- SHA-256 PNG original: `5e70c70447d6bb80667b7d8d4a6c7d5b78830ddb783e27a6f03e65090b1a713e`
- Candidato visual generado mediante edición de la referencia original: `exec-06349316-76f9-4cd5-af1f-b053e618f493.png`
- SHA-256 candidato: `7a43960bd227b95e215c2de4649a2f1c99968349a1271617346047ecaf9d6d46`

## Dirección artística del candidato

Mantener la pose frontal y la anatomía del Michi adulto; conservar pelaje violeta/azul, ojos cian, hocico lavanda, orejas rosa, cola alzada detrás de la cabeza y detalles tecnológicos ya presentes. Se buscaron superficies más legibles, volumen en el pelaje y metal, sombras organizadas y reflejos controlados, con pixel art de cuadrícula visible. No se añadieron objetos ni un fondo.

## Comparación preliminar

| Atributo | Original | Candidato 01 |
|---|---|---|
| Lienzo | 64 × 64 RGBA | 1254 × 1254 RGBA |
| Caja visible (alfa ≥ 128; xyxy exclusivo) | (16, 3, 47, 59) | (327, 56, 906, 1146), equivale aprox. a (16,7; 2,9; 46,2; 58,5) en cuadrícula 64 × 64 |
| Máscara | 1310 píxeles opacos y 2786 transparentes; sin semitransparencia | 497624 píxeles semitransparentes; no cumple la máscara original |
| Superposición aproximada de silueta | Referencia | 92,3 % de intersección sobre unión (IoU) al muestrear en 64 × 64 por vecino más próximo y umbral 128, sin alineación final |
| Uso | Asset original del juego | Propuesta artística únicamente |

La visualización ampliada conserva gran parte de la identidad, pero presenta pequeñas diferencias de ojos, contorno y proporciones internas; no se ha demostrado que mejore el acabado a 64 × 64. La medida IoU es diagnóstica, no aprobación. El resultado debe ser rechazado como reemplazo directo: la máscara exacta, dimensiones, cuadrícula y relaciones con otras poses aún no cumplen. No basta con reducirlo de resolución. Debe trasladarse el tratamiento visual aprobado sobre el original y evaluar la lectura a tamaño nativo, o conservar el original si el cambio resulta inferior.

## Decisión pendiente

1. Validar con Andre si el acabado de este candidato es el rumbo visual deseado.
2. Si se aprueba el rumbo, preparar una muestra de estilo equivalente en el lienzo nativo mediante procesamiento técnico controlado y verificar máscara/anclajes; si se pierde la calidad, realizar retoque localizado fiel o rechazar el candidato.
3. No iniciar las poses restantes hasta aprobar el piloto. Preservar el grupo de equivalencia exacta EQ-011 del adulto frontal y sus gestos/parpadeo derivados según el manifiesto. La eclosión final corresponde al bebé frontal, no al adulto.

No se ha modificado ni compilado Aréte. El ZIP original permanece intacto.
