# Fase 15 — Privacidad, persistencia y optimización (parcial)

Aplicar después de la fase 14. Extraer el ZIP en la raíz que contiene `gradlew`, sin carpeta adicional. Guardar una copia o commit antes de sustituir archivos. Para revertir, restaurar los nueve archivos reemplazados desde la base de fase 14 y eliminar los archivos nuevos de esta entrega.

## Cambios

- Excluye preferencias de personalidad y rutina de Auto Backup, respaldo en nube y transferencia entre dispositivos. El almacén principal de mascotas ya estaba excluido. No cambia las preferencias visuales globales.
- La capa ViewModel verifica propietario, aplicación en primer plano y cuenta activa antes de acceder a recuerdos, y antes de devolver resultados de memoria y chat. No es una autorización nueva en todas las API del repositorio; tampoco revierte una escritura que ya fue confirmada durante un cambio de sesión.
- Chat y recuerdos tienen composición aislada por propietario/personaje/nacimiento. Se cierran al recibir `onStop` de ProcessLifecycleOwner; chat limpia sus estados visibles también ante resultados nulos. El ciclo de vida de proceso puede tener un pequeño retardo en Android, no es una protección de capturas de pantalla.
- Límites previos a parseo de JSON opcional (en caracteres UTF-16, no bytes): memoria 131072, chat 262144, recibos sociales 1048576, personalidad 65536 y rutina 131072. Registro ausente usa los valores iniciales; registro inválido sigue los fallbacks existentes. No se truncan silenciosamente registros ni se cambia el esquema. El borrado explícito de memoria/chat mantiene su mecanismo de recuperación; recibos dañados se rechazan para no perder marcadores antirrepetición. No se limita aquí la carga total del XML de SharedPreferences, ni se introduce una cuota global por cuenta. Las preferencias dañadas conservan el fallback existente.
- El manifiesto de mapas se lee una vez por instancia de caché del hábitat, con acceso sincronizado; cada carga construye su propio JSONObject. Se conserva el caché de bitmaps de 8 MiB, las rutas y las reglas de interacción. No se añaden dependencias ni assets.

## Pruebas ejecutadas

`bash tools/michi-inmersivo/verificar_fase15.sh`: 1064 comprobaciones JVM y tres secciones XML verificadas. También se ejecutaron las pruebas de dominio 09 y 10, las originales y la auditoría de mapas. La revisión sintáctica PSI no es compilación Android.

Gradle bloqueado por UnknownHostException de services.gradle.org. No se ha compilado el APK ni medido tiempos de frame, memoria, CPU, batería o almacenamiento real.

## Validación pendiente

1. En Android ejecutar `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug` e instalar. Abrir memoria/chat, minimizar, volver, cambiar de cuenta y mascota con una consulta en curso: ninguna respuesta de la identidad anterior debe quedar visible.
2. Verificar que activar/desactivar guardado, borrar recuerdos, historial y preferencias sigue funcionando tras cerrar y reabrir. Inyectar registros opcionales dañados y sobredimensionados en un entorno de pruebas; comprobar que los cuidados no se bloquean y que no se pierde el registro de recibos válidos por recuperación insegura.
3. Verificar reglas de backup/transferencia en dispositivo de prueba; no usar información privada real.
4. Recorrer los cinco hábitats, repetir portales y comprobar FPS, heap, tiempos de carga y consumo. No se han realizado mediciones comparativas; no se afirma una mejora cuantitativa.
5. Pendientes fuera del alcance: auditoría completa de los repositorios y de la eliminación de cuentas/mascotas, límites agregados y limpieza de identidades antiguas, optimización de recomposiciones y corrutinas, activación social real con consentimiento, pendientes anatómicos y sonido ambiental.
