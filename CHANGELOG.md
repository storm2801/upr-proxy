# Changelog

Todos los cambios notables en este proyecto serán documentados en este archivo.

El formato está basado en [Keep a Changelog](https://keepachangelog.com/es/1.1.0/),
y este proyecto se adhiere al [Versionado Semántico](https://semver.org/lang/es/).

## [1.1.0] - 2026-12-01

### Añadido
- **Fake-IP DNS (`mapdns`)**: Integración con `hev-socks5-tunnel` para interceptar consultas DNS y responder con IPs ficticias (`198.18.0.0/16`). Esto permite que el proxy de la UPR reciba **hostnames** en lugar de IPs literales, solucionando el error `403 Forbidden` en aplicaciones como Google, YouTube y Chrome.
- **DNS interno**: El túnel ahora usa `10.0.0.1` como primer servidor DNS para el correcto funcionamiento del `mapdns`.
- **Requisito de red**: Documentación explícita sobre la necesidad de configurar el proxy del WiFi en "Ninguno" para evitar conflictos con el proxy del sistema Android.

### Cambiado
- **`Socks5HttpBridge`**: El *reverse DNS* ahora se ejecuta **solo como reintento** cuando el proxy devuelve un error `403`, en lugar de en cada conexión. Esto reduce drásticamente la latencia.
- **Rendimiento del `pipe`**: Se implementó un *flush* coalescido (cada 20ms o 16KB) y se aumentaron los buffers de socket a 128KB, mejorando la velocidad de streaming de audio y video.
- **Timeouts**: Se redujo el timeout de conexión a 8 segundos y se ajustó el reintento de `503` a 1 intento con 200ms de espera.

### Corregido
- **Error `403 Forbidden`** en aplicaciones que resolvían a IPs literales (Google, YouTube, etc.). Ahora el proxy recibe `hostname:443` y las conexiones se establecen correctamente.
- **Lentitud general** en el tráfico de WhatsApp, Instagram y otras apps, causada por el bloqueo del *reverse DNS* en cada conexión.
