# Fase 25 — Consolidación de la nueva base de Areté

## Instalación

Aplicar exclusivamente sobre la raíz extraída de `Arete-main(2).zip` (donde está `gradlew`). El parche añade documentación y herramientas; no reemplaza archivos de la aplicación. No reinstalar el acumulativo 00–24 sobre esta base: revertiría cambios posteriores. Para revertir fase 25, eliminar exclusivamente las rutas del inventario de esta entrega. Los inventarios históricos y `.gitignore` se conservan sin cambios.

## Evidencia

- `BASE_RECIBIDA.tsv`: 2.060 archivos originales con tamaño y SHA-256. Se generó a partir del ZIP, no de archivos alterados por pruebas. No incluye los nuevos archivos de fase 25 ni futuros cambios.
- `DIFERENCIAS_00-24.tsv`: comparación con `Arete-main(1)(1).zip` más `Arete_Michi_Parche_Acumulativo_00-24.zip`. 1.981 idénticos, 66 modificados, 13 nuevos y 187 ausentes (todos `.log`). Los logs históricos ausentes no se reconstituyen ni se afirma que se hayan ejecutado de nuevo.
- `PLAN_25-45.md`: ruta de cierre complementaria con criterios de aceptación.
- `RESULTADOS.txt`: resultados de las comprobaciones realizadas en esta entrega.

El inventario de la fase 24 verifica 1.980/2.233 rutas sobre esta base; no es un indicador de corrupción, porque corresponde a otra instantánea. No se reemplaza ni se actualiza para hacer desaparecer las diferencias. Usar el verificador nuevo al instalar la fase 25. No exigir que la instantánea siga coincidiendo después de modificar el código en fases posteriores.

## Comandos

```bash
python3 scripts/verificar-base25.py
python3 scripts/test_verificar_base25.py
bash scripts/verificar-fase25.sh
bash scripts/verificar-fase25.sh --android
```

Python 3.9+; los validadores gráficos/sonoros requieren las herramientas que ya usa el repositorio (Pillow y ffmpeg/ffprobe según el validador). El resultado se escribe en `build/auditoria-fase25/`, fuera del inventario recibido. La prueba de integridad no evalúa rutas adicionales ni verifica la firma de un APK. No sustituye la validación Android.

## Publicación

El código declara `versionCode 3` y Room v10; el informe identifica el APK descargable como `versionCode 2`. El SHA-256 de `docs/arete.apk` coincide con el ZIP original. Se conserva sin modificar; no se presenta como APK actualizado. Gradle no está disponible en este entorno por fallo DNS al descargar 9.5.0. No se han repetido las 33 suites JVM de fase 24, ni las pruebas Gradle o instrumentadas históricas del informe general. La siguiente fase es 26: aislamiento y eliminación verificable de datos.
