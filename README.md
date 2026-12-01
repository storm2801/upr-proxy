# UPR Proxy

Proxy para Android de la UPR.

Enruta el trafico por el proxy de la UPR.

## Instalacion

1. Descarga el APK de Releases.
2. Concede bateria sin restricciones.
3. Usuario + contrasena + Conectar.

## Uso

Si el chequeo falla, pulsa
"Conectar de todos modos".

## Como funciona

Apps -> TUN -> hev-socks5-tunnel
     -> Socks5HttpBridge :1080
     -> proxy.upr.edu.cu:8080
     -> Internet

## Compilar

Requisitos: JDK 17, SDK 34, NDK r26b.

git clone URL
./gradlew assembleDebug

## Troubleshooting

Connection reset: MTU 1280.
Timeout DNS: usar 1.1.1.1.
No conecta: probar otro puerto.

## Licencia

MIT. Ver LICENSE.

## Requisitos en el móvil

Para que la VPN funcione correctamente, **es imprescindible** desactivar el proxy manual en la configuración WiFi del dispositivo:

1.  Ve a **Ajustes → Conexiones → WiFi**.
2.  Toca el engranaje ⚙️ junto a la red **UPR**.
3.  Busca la opción **Proxy** y cámbiala de **"Manual"** a **"Ninguno"**.
4.  Guarda los cambios.

> **¿Por qué?** Si el proxy del WiFi está activo, Android intentará usarlo en paralelo con la VPN, causando errores de autenticación (`407`) y conflictos de red.
