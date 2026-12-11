# Política de seguridad

## Versiones con soporte

| Versión | Soporte |
|---|---|
| `1.3.x` | Sí, versión actual |
| `1.2.x` y anteriores | No |

## Reportar una vulnerabilidad

**No abras un issue público.** Usa uno de estos canales:

- [GitHub Security Advisories](https://github.com/storm2801/upr-proxy/security/advisories/new) (recomendado).
- Contacto directo con [@storm2801](https://github.com/storm2801).

Incluye, si es posible:

- Descripción del problema y su impacto.
- Versión afectada de la app.
- Pasos para reproducirlo.
- Modelo y versión de Android.
- Prueba de concepto o logs, sin datos personales.

## Qué se considera una vulnerabilidad

- Exposición de credenciales o del tráfico del usuario.
- Fallos en la validación de la firma del APK de actualización.
- Ejecución de código o acceso no autorizado desde componentes de la app.
- Almacenamiento inseguro de usuario y contraseña.
- Omisión del túnel VPN por fallos de enrutamiento.

Los fallos que dependen de la red, del portal o del proxy de la universidad pueden quedar fuera del alcance de la app. Aun así, repórtalos si afectan a la seguridad del usuario.

## Respuesta

| Etapa | Objetivo |
|---|---|
| Acuse de recibo | 48 horas |
| Evaluación inicial | 7 días |
| Corrección o mitigación | 30 días |
| Divulgación pública | Después de publicar la corrección |

Los tiempos son objetivos, no garantías. Te mantendremos informado del progreso.

## Divulgación responsable

No publiques detalles técnicos, pruebas de concepto ni capturas del fallo antes de que exista una corrección o se acuerde una fecha de divulgación.

## Medidas de seguridad de la app

| Medida | Implementación |
|---|---|
| Credenciales cifradas | AES-256-GCM con Android Keystore |
| Sin copias de seguridad | `allowBackup=false` |
| Sin autocompletado | `importantForAutofill=no` |
| HTTPS obligatorio | `networkSecurityConfig` |
| Componentes internos | `exported=false` |
| Portapapeles | Limpieza a los 60 s |
| Actualizaciones | Verificación de firma antes de instalar |

Gracias por ayudar a mantener la app segura.
