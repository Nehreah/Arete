# Aréte · Traspaso de Michi a Antigravity
**Entrega 2.1: referencias, originales, inventarios y plan integral. No es una aplicación modificada.**

## Primero
1. Descomprime este paquete **fuera** de `app/src`. Conserva tu repositorio Aréte actual; el código completo no se duplica aquí.
2. Abre ese repositorio en Antigravity y proporciona esta carpeta como contexto de trabajo.
3. Lee [Plan_integral_Michi_Arete_Antigravity.md](Plan_integral_Michi_Arete_Antigravity.md), especialmente el orden por fases y §12 con el prompt de arranque. Ejecuta `python validacion/verificar_paquete.py` desde la carpeta del paquete.
4. Pide a Antigravity comprobar la base, trabajar primero el piloto y entregar pruebas reales antes de avanzar. **No copiar los PNG de referencias al proyecto.** No sustituir a ciegas la carpeta de originales.
5. Cada ampliación tendrá un commit separado: gráficos, apariencia, reorganización local del mobiliario mensajes de fallo sobre objetos y ascensor único con entrada táctil corregida.

## Contenido
- **Plan integral:** remasterización, heterocromía fija, 8 colores, todas las edades, animaciones, hábitat, Miau Snake, Hangman, editor local del mobiliario, mensajes contextuales y selector directo de habitaciones mediante ascensor.
- **auditoria/**: inventario de 673 recursos directos + 91 de minijuegos, índices de las 60 referencias, diagnóstico de colisiones del mobiliario original.
- **originales/**: 764 PNG exactos del ZIP fuente con sus rutas reales. Incluye maps.json y manifest.json como documentos de referencia.
- **referencias/**: archivos artísticos identificados por familia y numerados de 01 a 60. Algunos son pruebas y otros necesitan reparación de transparencias/consistencia; no son reemplazos directos.
- **validacion/**: verificador de integridad de los archivos de este paquete, sin dependencias externas.
- **documentacion_historica/**: v1.3 y ficha del piloto inicial; no seguir las instrucciones de alcance supersedidas.

No se tocó el código, el ZIP original ni la lógica de Aréte. La revisión técnica local debe conservar chat, llamadas, comunicación, privacidad, BLE/LAN/Mesh, IA, evolución, cuidados, reglas de juegos, economía y todo el progreso. Las cuatro funciones nuevas son deliberadamente locales y aisladas; el arte de los minijuegos es visual únicamente. El mapa social, cara del acceso y varias poses/texturas de minijuegos siguen pendientes como trabajo de derivación técnica/artística. El plan no afirma haber integrado los 764 PNG ni haber ejecutado Android.

## Prompt corto para Antigravity
Lee el plan integral y los manifiestos. Verifica la base con los hashes y usa una rama aislada. Ejecuta un piloto de producción fiel al original antes de convertir el resto. No toques funciones existentes fuera de las excepciones locales explícitas (color, mobiliario, avisos y ascensor único). Devuelve capturas reales, diffs, tests, riesgos y rollback por fase. No trates imágenes maestras ni los originales empaquetados como un parche indiscriminado. No publiques ni mezcles la rama hasta que Andre revise el piloto.
