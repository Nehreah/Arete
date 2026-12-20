# Documentación de Aréte

Bienvenido al repositorio de documentación técnica, funcional, legal y web de **Aréte**, la red social táctica, libre y descentralizada (100 % Local-First / Mesh P2P).

> ✊ **Manifiesto y Autoría:**  
> Aréte es desarrollada por un **único contribuyente**, **estudiante de Tecnología en Desarrollo de Software**, en colaboración con **Inteligencia Artificial**.  
> Nace con el anhelo de ser un **proyecto colectivo, emancipador y de Software Libre (*Free Software*)**, una aplicación **100 % al servicio de la comunidad** para comunicarse libremente sin que sus datos sean recolectados ni comercializados, y **sin la necesidad de ningún algoritmo** manipulador de la atención.

---

## 🌐 1. Sitio Web (`web/`)

| Recurso | Descripción |
|---|---|
| [**web/README.md**](web/README.md) | Guía de arquitectura de navegación, publicación en GitHub Pages y notas editoriales del sitio. |
| [**web/index.html**](web/index.html) | Portada del proyecto y descarga directa del APK ([`web/arete.apk`](web/arete.apk)). |
| [**web/diagrama-sitio-web.puml**](web/diagrama-sitio-web.puml) | Diagrama PlantUML de la estructura y navegación del sitio web. |

---

## 🏛️ 2. Arquitectura y Protocolos (`arquitectura/`)

| Documento | Descripción |
|---|---|
| [**arquitectura/ARQUITECTURA.md**](arquitectura/ARQUITECTURA.md) | Arquitectura técnica 100 % local, Clean Architecture, capas del sistema, criptografía E2EE v4, BLE/GATT y Wi‑Fi LAN. |
| [**arquitectura/COMUNICACION_MESH.md**](arquitectura/COMUNICACION_MESH.md) | Bluetooth LE, Wi‑Fi LAN, relays Nostr por Internet y estados de entrega. |
| [**arquitectura/PROTOCOLO_COMUNIDADES_V1.md**](arquitectura/PROTOCOLO_COMUNIDADES_V1.md) | Formato canónico del sobre firmado (`OperationEnvelope`), autoridad y claves de época. |
| [**arquitectura/RELAY_HTTP_EXPERIMENTAL.md**](arquitectura/RELAY_HTTP_EXPERIMENTAL.md) | Servidor HTTP de referencia y límites frente al cliente Android. |
| [**arquitectura/PLAN_MEJORA_ESTRUCTURAL.md**](arquitectura/PLAN_MEJORA_ESTRUCTURAL.md) | Plan de refactorización estructural y criterios SOLID por capacidad del producto. |
| [**arquitectura/transicion-arquitectonica.html**](arquitectura/transicion-arquitectonica.html) | Guía visual de la transición arquitectónica del proyecto. |

---

## 🛡️ 3. Seguridad, Pruebas y Auditoría (`seguridad/`)

| Documento | Descripción |
|---|---|
| [**PENDIENTES_VALIDACION.md**](PENDIENTES_VALIDACION.md) | Comprobaciones físicas aplazadas y estado del APK candidato. |
| [**seguridad/MODELO_DE_AMENAZAS.md**](seguridad/MODELO_DE_AMENAZAS.md) | Análisis de superficie de ataque, vectores en redes ad-hoc, firmas ECDSA, TOFU, replay protection y privacidad en radar. |
| [**seguridad/PRUEBAS.md**](seguridad/PRUEBAS.md) | Comandos de ejecución de suites JVM, instrumentadas, validadores y verificaciones en dispositivos físicos. |
| [**seguridad/auditoria/README.md**](seguridad/auditoria/README.md) | Índice de auditorías técnicas, plan de implementación, reconexión y pruebas de campo. |

---

## 🗺️ 4. Guías Funcionales y Minijuegos (`guias/`)

| Documento | Descripción |
|---|---|
| [**guias/GUIA_FUNCIONAL.md**](guias/GUIA_FUNCIONAL.md) | Dinámicas sociales: radar de cercanía, salas regionales, eventos, pases consentidos, mensajería E2EE y bitácora efímera. |
| [**guias/miau-snake/README.md**](guias/miau-snake/README.md) | Motor determinista de Miau Snake, protocolo P2P, [privacidad](guias/miau-snake/PRIVACIDAD.md), [banco de mapas](guias/miau-snake/BANCO_MAPAS_PYTHON.md), [matriz QA](guias/miau-snake/QA_MATRIZ.md) y [checklist de salida](guias/miau-snake/CHECKLIST_RELEASE.md). |
| [**guias/ahorcado/README.md**](guias/ahorcado/README.md) | Diseño y [checklist de publicación](guias/ahorcado/CHECKLIST_RELEASE.md) del minijuego Ahorcado. |

---

## 🎨 5. Diseño Visual (`diseno/`)

| Documento | Descripción |
|---|---|
| [**diseno/SISTEMA_DISENO.md**](diseno/SISTEMA_DISENO.md) | Tokens de color Material 3 (blanco/grafito/rojo táctico), componentes y desacoplamiento tema/ciclo solar. |
| [**diseno/SISTEMA_MICHI_PIXEL_ART.md**](diseno/SISTEMA_MICHI_PIXEL_ART.md) | Especificación de Michi: renderizado en pixel art con escala entera, ambientes compartidos y mimis en el mapa. |
| [**diseno/diagrama-clases.puml**](diseno/diagrama-clases.puml) | Diagrama UML PlantUML de entidades y relaciones del sistema. |

---

## ⚖️ 6. Documentos Legales y Licencias (`legal/`)

| Documento | Descripción |
|---|---|
| [**legal/EULA.md**](legal/EULA.md) | Términos de Servicio, EULA y Normas Comunitarias (+18, tolerancia cero CSAM/acoso, moderación y descargo). |
| [**legal/POLITICA_PRIVACIDAD.md**](legal/POLITICA_PRIVACIDAD.md) | Política de privacidad integral: cero servidores centrales, cero telemetría y almacenamiento local. |
| [**legal/LICENCIA_RECURSOS.md**](legal/LICENCIA_RECURSOS.md) | Inventario, atribución y licenciamiento libre (CC-BY-4.0 / GPL-3.0 / CC0) de recursos gráficos. |

---

## 🤝 7. Proyecto y Comunidad (`proyecto/`)

| Documento | Descripción |
|---|---|
| [**proyecto/CONTRIBUTING.md**](proyecto/CONTRIBUTING.md) | Guía de contribución para el desarrollo comunitario bajo licencia GNU GPL-3.0. |
| [**proyecto/CHANGELOG.md**](proyecto/CHANGELOG.md) | Registro de versiones y cambios del proyecto (Keep a Changelog / SemVer). |
