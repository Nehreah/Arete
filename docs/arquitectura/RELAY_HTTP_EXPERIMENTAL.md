# Relay HTTP experimental de Aréte

Implementación de referencia en [`server/relay/`](../../server/relay/). El cliente Android usa relays Nostr opcionales por `wss://`; este servidor HTTP no está integrado en el puente de producción.

## Alcance

- El servidor guarda cargas opacas en buzones etiquetados. El cifrado corresponde al cliente; el servidor puede observar la IP, las etiquetas, los horarios y el tamaño de las solicitudes.
- El almacenamiento está en memoria: un reinicio pierde los sobres. El servidor elimina los sobres al confirmar `ack` o al vencer el TTL, que por defecto es de 48 horas.
- La lectura no autentica al destinatario. La [auditoría general](../seguridad/auditoria/INFORME_AUDITORIA_GENERAL_2026-12-12.md#mensajería-bluetooth-wifi-e-internet) recoge los requisitos de autorización y persistencia si se integra.

## Compilación y Ejecución Local
```bash
cd server/relay
go run main.go
```
Por defecto escucha en el puerto `8080`.

## Prueba local con Docker
```bash
cd server/relay
docker build -t arete-relay .
docker run --rm -p 127.0.0.1:8080:8080 --name arete-relay arete-relay
```
