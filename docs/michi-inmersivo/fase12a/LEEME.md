# Fase 12A — Simulaciones sociales y contrato de mensajes

Base: Arete-main(1)(1).zip y parches 00–11 aplicados en orden (incluye 05A–05D).

## Instalación
Descomprimir este ZIP en la raíz que contiene gradlew. Aceptar reemplazos. No hay carpeta Arete-main adicional. Los cambios son diferenciales. Para revertir, recuperar los cinco archivos Kotlin reemplazados desde el estado 11 y eliminar los archivos nuevos indicados en INVENTARIO.tsv.

## Funcionalidad
- Botón «Simular conversación» en el diálogo del Michi y solicitud escrita explícita. Escena de dos líneas, rotulada como ficción, con variante del temperamento propio. No hay afirmación de que el otro personaje haya hablado realmente.
- Si la consulta pública está habilitada, se puede usar una etiqueta visible de mascota de amistad procedente del filtro existente; si no hay dato elegible se utiliza un personaje genérico. No se usa el estado textual de la otra mascota como diálogo.
- Los resultados sociales se muestran de forma temporal; no se añaden al historial, recuerdos, afinidad ni transacciones. El límite temporal queda acotado también por el instante de captura del contexto. Se revalida la sesión local y primer plano en la entrada del ViewModel y después de consultar contexto.
- Consultas de encuentros y órdenes de envío devuelven una respuesta de indisponibilidad; no disparan descubrimiento ni consulta social. No hay intercambio real implementado.
- Contrato Kotlin puro `MichiSocialMessagePolicy`: saludo e invitación de juego (sin texto libre), versión 1, identidades de propietario/personaje/nacimiento, destinatario exacto, amistad y consentimiento bilateral, bloqueo, primer plano, vigencia del consentimiento (20 s), TTL máximo (60 s), intervalo mínimo (30 s), deduplicación por ID. No serializado, conectado ni desplegado: los datos de autorización deben proceder de una sesión y un transporte autenticados. El conjunto de recibos y límite de frecuencia requieren almacenamiento y confirmación atómica antes de habilitar recepción. No se otorgan XP ni se abren partidas automáticamente.

## Bloqueo de integración de encuentros
`RepositorioPersonajesLocal` utiliza preferencias globales; `Recuerdo` no incluye identidad de propietario/personaje local. Los campos `conQuienId` y `firmaMutua` no bastan para atribuir ni verificar un encuentro del Michi actual. El código de visitas guarda firmas, no conserva en `Recuerdo` todos los campos del recibo firmado. Por eso no se leen ni migran dichos recuerdos desde el chat. No se ha modificado el flujo social original.

## Verificación
Ejecutar `bash tools/michi-inmersivo/verificar_fase12a.sh`. Pasaron 3.983 comprobaciones del dominio (combinaciones de privacidad, seis temperamentos, no persistencia, rechazo de órdenes de envío y política de mensajes). También pasaron fase 11, fase 10, JVM original y auditoría de mapas. Los scripts JVM usan una anotación Serializable mínima de prueba, no el plugin ni runtime Android. Véanse registros adjuntos. Gradle no compiló (fallo de descarga). No se afirma validez de integración Android.

## Pendientes (12B y siguientes)
- Diseñar repositorio de recibos con propietario y personaje de ambos extremos, recibo completo verificable y migración conservadora; no adjudicar recuerdos antiguos de identidad incierta.
- Integrar transporte existente solo con autenticación de remitente, autorización bilateral verificable y revocación, recepción atómica y anti-replay, límites persistentes, compatibilidad con versiones antiguas y consentimiento explícito; no enviar automáticamente ni exponer información privada. Las invitaciones requieren aceptación humana. No activar comunicación con desconocidos.
- Pruebas físicas de Bluetooth/Wi-Fi, cambio de cuenta, bloqueo, cierre, duplicados, caducidad y revocación. Sin conectividad no inventar entrega ni respuesta.
- Comprobar diálogo horizontal, teclado, tamaño de la nueva fila y desaparición del resultado temporal en Android. Conservar pendientes artísticos de fase 05.
