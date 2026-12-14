# Fase 06 — Chat

Entrega incremental acumulada sobre fases 00–05. Solo se modifican cuatro archivos de `gui/mensajeria`; se añaden un componente de iconos, nueve vectores y tres ilustraciones PNG transparentes. No se cambian dependencias.

- Activos, Amigos y Cercanos: selección semántica, tarjetas, estados vacíos ilustrados únicamente cuando la lista original está vacía.
- Conversación: cabecera con Michi original, burbujas propias moradas y ajenas sobre superficie, metadatos de entrega legibles, decoración pixelada discreta. Los estados de entrega conservan sus textos y origen, sin confirmaciones ficticias.
- Entrada: botones de adjuntar/enviar de 48 dp con descripción accesible, campo redondeado y adaptación al teclado. El diálogo de adjuntos no cambia.
- PTT, E2EE y TOFU: se cambia únicamente la presentación de PTT y E2EE; el bloque TOFU se conserva byte a byte. Se conservan la lógica de envío, reanudación, pausa, moderación, llamadas, búsqueda de cercanía y selección de conversación.
- No se añade buscador ni botón de agregar amigo; no se introducen nuevas funciones de comunicación. Mapa y hábitat aplazados.

Los tres PNG se componen localmente con sprites existentes; son ilustraciones preliminares. Las pruebas son estáticas y no sustituyen compilación, validación de accesibilidad en dispositivo ni pruebas reales de intercambio de mensajes. El SDK de Android no está disponible. La puerta de distribución física de MiauSnake no se altera.

Aplicación: extraer el ZIP sobre la carpeta contenedora de `Arete-main` o copiar su contenido a la raíz del repositorio. No elimina ningún archivo. `verify_phase06.py` comprueba el estado exacto de esta fase sobre el proyecto reconstruido; las huellas de fases anteriores siguen disponibles.
