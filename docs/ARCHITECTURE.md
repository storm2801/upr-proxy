# Arquitectura

## Flujo del tráfico

```
Apps → VPN local → SOCKS5 → Proxy UPR → Internet
```

La app crea una VPN local que captura todo el tráfico IP, lo pasa por un SOCKS5 interno y lo envía al proxy con autenticación Basic.

## Componentes

| Clase | Función |
|---|---|
| `MainActivity` | Formulario, verificación del proxy, métricas. |
| `ProxyVpnService` | Crea la interfaz TUN, mantiene la notificación. |
| `ProxyForwarder` | Arranca el puente SOCKS5 y el motor nativo. |
| `Socks5HttpBridge` | SOCKS5 en 127.0.0.1:1080 → CONNECT al proxy; sale directo por WiFi para hosts UPR y rangos privados. |
| `DirectRoutePolicy` | Política pura de salida directa: `upr.edu.cu`, IPv4 privadas y caché de IP resueltas con TTL. |
| `ProxyStatus` | Estado global: conexiones, bytes, velocidad. |
| `TestConnection` | CONNECT de prueba sin activar la VPN. |
| `SecurePrefs` | Credenciales cifradas (AES-256-GCM). |
| `UpdateChecker` | Consulta `manifest.json` y `manifest.json.sig` de la última release; delega en `UpdateManifest`. |
| `UpdateManifest` / `UpdateDownloader` | Valida firma Ed25519, `versionCode` y firma del APK; descarga reanudable con SHA-256 y reintentos. |
| `LogSanitizer` / `L` | Redacta secretos antes de escribir en Logcat y en el búfer de logs. |
| `DiagnosticReportBuilder` | Construye el reporte de soporte sin usuario, contraseña, SSID, IP local ni DNS. |
| `ConnectionMessages` / `UprNetworkPolicy` | Mensajes instructivos en español y reglas de red permitida (WiFi UPR, pérdida o cambio de red). |
| `DeviceHelp` | Pasos de ahorro de batería por fabricante y guía de Play Protect. |
| `BentoBackdropView` | Fondo bento con degradados, halos verdes en deriva lenta y cuadrícula tenue. |
| `HeroBackdropView` | Fondo animado de la tarjeta hero: ondas, contornos, estado iluminado, error y onda de conexión. |
| `StatusOrbView` | Orbe animado de estado (reposo, procesando, conectado, error) con pulso y fundido cruzado. |
| `BusyBarView` | Barra indeterminada que aparece mientras se procesa una conexión. |
| `SparklineView` | Gráfica del tráfico reciente con la paleta verde de marca. |
| `ThemeController` / `UprApp` | Preferencia de tema claro/oscuro y aplicación del modo nocturno antes de abrir cada actividad. |

## Flujo de conexión

1. Usuario pulsa **Conectar**.
2. Se hace una prueba de conexión al proxy.
3. Si responde, se pide permiso de VPN al sistema.
4. Se crea la interfaz TUN.
5. Se arranca el puente SOCKS5.
6. El tráfico empieza a fluir.

## Seguridad

| Medida | Implementación |
|---|---|
| Credenciales cifradas | EncryptedSharedPreferences + AES-256-GCM |
| Sin backup | `allowBackup=false` |
| Sin autofill | `importantForAutofill=no` |
| HTTPS obligatorio | `networkSecurityConfig` |
| Componentes internos | `exported=false` |
| Portapapeles | Limpieza a los 60 s |
| Actualizaciones firmadas | Firma Ed25519 del manifiesto, SHA-256, `versionCode` y firma del APK |
| Registro y diagnóstico | `LogSanitizer` redacta credenciales y tokens; reporte exportable sin usuario, contraseña, SSID, IP local ni DNS |
| Red | La VPN solo se mantiene con WiFi permitida y se detiene al perderla o cambiar de red |
