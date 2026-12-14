# Índice General de la Documentación — Aréte

Bienvenido al repositorio de documentación técnica, funcional y comunitaria de **Aréte**, la red social táctica, libre y descentralizada (100% Local-First / Mesh P2P).

> ✊ **Manifiesto y Autoría:**  
> Aréte es desarrollada por un **único contribuyente**, **estudiante de Tecnología en Desarrollo de Software**, en colaboración con **Inteligencia Artificial**.  
> Nace con el anhelo de ser un **proyecto colectivo, emancipador y de Software Libre (*Free Software*)**, una aplicación **100% al servicio de la comunidad** para comunicarse libremente sin que sus datos sean recolectados ni comercializados, y **sin la necesidad de ningún algoritmo** manipulador de la atención.

---

## 🏛️ 1. Arquitectura y Seguridad Central

Los documentos fundamentales que describen la ingeniería, protocolos y superficie de seguridad del sistema:

| Documento | Descripción |
|---|---|
| [**ARQUITECTURA.md**](ARQUITECTURA.md) | Arquitectura técnica 100% local, Clean Architecture, capas del sistema (Dominio puro, Datos y Presentación Compose), criptografía E2EE v4, protocolos BLE/GATT y Wi-Fi LAN. |
| [**COMUNICACION_MESH.md**](COMUNICACION_MESH.md) | Bluetooth LE, Wi‑Fi LAN, relays Nostr por Internet y estados de entrega. |
| [**Especificación de operaciones de comunidades**](protocolo/ESPECIFICACION_V1.md) | Formato del sobre firmado, autoridad y claves de época. |
| [**Relay HTTP experimental**](relay/HTTP_EXPERIMENTAL.md) | Servidor de referencia y límites frente al cliente Android. |
| [**Auditoría y plan**](auditoria/README.md) | Informes, plan de implementación, diagnóstico histórico y resultados en Motorola. |
| [**seguridad/MODELO_DE_AMENAZAS.md**](seguridad/MODELO_DE_AMENAZAS.md) | Análisis de superficie de ataque, vectores de amenaza en redes ad-hoc, firmas ECDSA, mitigaciones TOFU, replay protection y privacidad en radar. |
| [**POLITICA_PRIVACIDAD.md**](POLITICA_PRIVACIDAD.md) | Política de privacidad integral: cero servidores centrales, cero telemetría, almacenamiento estrictamente local, conforme a directrices de F-Droid y software libre. |
| [**EULA.md**](EULA.md) | Términos de Servicio, Acuerdo de Licencia de Usuario Final (EULA) y Normas Comunitarias (+18, tolerancia cero CSAM/acoso, moderación humana y descargo de responsabilidad). |

---

## 🗺️ 2. Guías Funcionales y Dinámicas Sociales

Especificación de las características de usuario y dinámicas de interacción comunitaria:

| Documento | Descripción |
|---|---|
| [**GUIA_FUNCIONAL.md**](GUIA_FUNCIONAL.md) | Especificación de dinámicas sociales: radar de cercanía, salas regionales, eventos comunitarios, intercambio consentido de pases, mensajería E2EE y bitácora efímera. |
| [**miau-snake/README.md**](miau-snake/README.md) | Arquitectura del motor de Miau Snake: bucle de paso fijo, PRNG determinista, verificación de repeticiones y protocolo de retos P2P. |
| [**miau-snake/PRIVACIDAD.md**](miau-snake/PRIVACIDAD.md) | Garantías de privacidad del minijuego: almacenamiento local, paquetes de reto anónimos sin telemetría ni rastreo. |
| [**Banco de mapas de Miau Snake**](miau-snake/BANCO_MAPAS_PYTHON.md) | Scripts para diseñar y validar mapas. |
| [**Ahorcado**](ahorcado/README.md) | Diseño y [lista de publicación](ahorcado/CHECKLIST_RELEASE.md) del minijuego. |

---

## 🎨 3. Diseño Visual y Mundo Pixel Art

Especificaciones de diseño de interfaz de usuario y sistemas gráficos:

| Documento | Descripción |
|---|---|
| [**diseno/SISTEMA_DISENO.md**](diseno/SISTEMA_DISENO.md) | Sistema visual: tokens de color Material 3 (blanco/grafito/rojo), componentes tácticos (`TarjetaTacticalBox`), shaders CRT Matrix y desacoplamiento tema/ciclo solar. |
| [**diseno/SISTEMA_MICHI_PIXEL_ART.md**](diseno/SISTEMA_MICHI_PIXEL_ART.md) | Especificación de Michi: renderizado de sprites en pixel art con escala entera, ambientes sociales compartidos y mimis en el mapa. |
| [**diseno/diagrama-clases-app-campus.puml**](diseno/diagrama-clases-app-campus.puml) | Diagrama UML PlantUML de entidades y relaciones del sistema. |
| [**Michi inmersivo**](michi-inmersivo/PLAN_MAESTRO_IMPLEMENTACION_v1.1.md) | Plan maestro, con [instrucciones de instalación de fases](michi-inmersivo/INSTALACION.md). |
| [**Versiones de Pixel Art**](pixel_art/versiones/README.md) | Notas históricas de v218 y v223, y prototipos anteriores [v216](michi-pixel-v216/README.md) y [v217](michi-pixel-v217/README.md). |

---

## 🤝 4. Desarrollo y Comunidad

| Documento | Descripción |
|---|---|
| [**CONTRIBUTING.md**](CONTRIBUTING.md) | Guía de contribución para el desarrollo comunitario bajo licencia libre GNU GPL-3.0. |
| [**PRUEBAS.md**](PRUEBAS.md) | Comandos, cobertura de regresión y verificaciones que requieren dispositivos. |
| [**CHANGELOG.md**](CHANGELOG.md) | Registro de versiones y cambios del proyecto (Keep a Changelog / SemVer). |
| [**LICENCIA_RECURSOS.md**](LICENCIA_RECURSOS.md) | Inventario, atribución y licenciamiento libre (CC-BY-4.0 / GPL-3.0 / CC0) de todas las ilustraciones, fondos e iconos. |
| [**index.html**](index.html) | Landing page de presentación del proyecto con enlace directo de descarga del APK para GitHub Pages. |
