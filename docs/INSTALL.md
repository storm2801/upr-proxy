# Instalación

## Requisitos

- Android **8.0** o superior
- WiFi de la UPR
- Credenciales del proxy

No funciona en iOS, Windows, macOS, Linux ni Android TV.

## Pasos

### 1. Descarga el APK

https://github.com/storm2801/upr-proxy/releases/latest

### 2. Guía de Play Protect

Google Play Protect puede mostrar un aviso al instalar APKs que no vienen de Play Store. Es normal en las versiones publicadas en GitHub.

1. Si aparece el aviso, pulsa **Más detalles** y elige **Instalar de todos modos**.
2. Si Play Protect bloquea la instalación sin dejar continuar, abre Play Store → foto de perfil → **Play Protect** → engranaje → desactiva **Analizar apps con Play Protect**.
3. Play Protect se vuelve a activar solo en unos días. Si quieres recuperarlo antes, activa de nuevo esa opción.
4. Vuelve a abrir UPR Proxy e intenta instalar o actualizar otra vez.

La app también incluye esta guía en **Acerca de → Guía de Play Protect**.

### 3. Permite instalar apps desconocidas

Ajustes → Aplicaciones → Acceso especial → Instalar apps desconocidas → elige tu navegador o gestor de archivos → activa.

Rutas alternativas:
- Samsung: Ajustes → Biometría y seguridad → Instalar apps desconocidas
- Xiaomi: Ajustes → Privacidad → Permisos especiales

### 4. Instala el APK

Gestor de archivos → Descargas → toca el APK → Instalar.

### 5. Conéctate a la WiFi de la UPR

Conéctate a la red WiFi de la universidad. No hace falta abrir la intranet: al pulsar **Conectar**, la app inicia sesión sola en el portal con tus credenciales. Si falla, usa el botón **Abrir intranet UPR** y hazlo manualmente.

La VPN solo se activa con WiFi: si estás en datos móviles o en una WiFi que no es la de la UPR, la app lo indica y no abre el túnel. Tampoco mantiene la VPN si se pierde la WiFi de la UPR o si la red cambia; así evita gastar datos móviles sin avisar.

### 6. Configura tus datos en la app

| Campo | Valor |
|---|---|
| Usuario | tu usuario UPR |
| Contraseña | tu contraseña UPR |

El servidor (`proxy.upr.edu.cu`) y el puerto (`8080`) ya vienen configurados; no aparecen en la pantalla principal.

Pulsa **Conectar** y acepta el permiso de VPN. Cuando el estado cambie a **Conectado** ya puedes navegar.

### 7. Evita cortes en segundo plano (ahorro de batería)

Algunos fabricantes suspenden apps en segundo plano aunque la VPN esté activa. Permite que UPR Proxy funcione sin restricciones de batería. La app muestra estos pasos en **Acerca de → Ahorro de batería** y ofrece un botón para abrir los ajustes.

| Fabricante | Pasos |
|---|---|
| Samsung (One UI) | Ajustes → Cuidado del dispositivo → Batería → Límites de uso en segundo plano → UPR Proxy → Sin restricciones. Alternativa: Ajustes → Aplicaciones → UPR Proxy → Batería → Sin restricciones. En Aplicaciones → UPR Proxy revisa que el ahorro de datos esté desactivado. |
| Xiaomi, Redmi o POCO (MIUI/HyperOS) | Ajustes → Aplicaciones → Permisos → Ahorro de batería → UPR Proxy → Sin restricciones. Ajustes → Batería → Ahorro de batería → UPR Proxy → Sin restricciones. Seguridad → Autoinicio → activa UPR Proxy. En Recientes, desliza la tarjeta de UPR Proxy y pulsa el candado para fijarla. |
| Huawei u Honor (EMUI/MagicOS) | Ajustes → Batería → Inicio de aplicaciones → UPR Proxy → Administrar manualmente. Activa Autoinicio, Secundaria y Ejecución en segundo plano. Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar. |
| OnePlus (OxygenOS) | Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar. Ajustes → Aplicaciones → UPR Proxy → Batería → Permitir actividad en segundo plano. Ajustes → Batería → Ahorro de batería → desactiva la optimización si impide conectar. |
| OPPO o Realme (ColorOS) | Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar. Ajustes → Batería → Consumo en segundo plano → UPR Proxy → Permitir. Ajustes → Seguridad → Autoinicio → activa UPR Proxy. |
| vivo o iQOO (FuntouchOS) | Ajustes → Batería → Consumo en segundo plano → UPR Proxy → Permitir. Ajustes → Batería → Ahorro de batería → UPR Proxy → Sin restricciones. Gestor de aplicaciones → Autoinicio → activa UPR Proxy. |
| Motorola | Ajustes → Aplicaciones → UPR Proxy → Batería → Sin restricciones. Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar. |
| Otro Android | Ajustes → Aplicaciones → UPR Proxy → Batería → Sin restricciones. Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar. En los ajustes de batería del fabricante, permite la actividad en segundo plano de UPR Proxy. |

## Problemas comunes

¿Otra duda? Consulta las [Preguntas frecuentes](FAQ.md).

- "App no instalada" → desinstala la versión anterior (firma distinta) e instala el APK de la última release.
- "Play Protect bloqueó" → repite la guía de Play Protect (paso 2).
- "Usuario o contraseña incorrectos" → revisa tus datos UPR y vuelve a intentarlo.
- "No se pudo contactar el proxy" → confirma que estás en la WiFi de la UPR y pulsa **Probar conexión**.
- No conecta → usa **Probar conexión** en la app. El detalle técnico queda en **Logs**; en pantalla solo se muestran pasos útiles.
- La VPN se detuvo al perder la WiFi → es lo esperado: no se usan datos móviles. Vuelve a conectarte a la WiFi de la UPR y pulsa **Conectar**.
- La VPN no se desconecta → espera 6 s. Si sigue, reinicia el teléfono.
- La conexión se corta en segundo plano → revisa el paso 7 de ahorro de batería.
- La intranet de la UPR no carga con la VPN activa → actualiza a 2.1.1 o superior; el tráfico a `*.upr.edu.cu` y rangos privados sale directo por la WiFi.

## Compatibilidad Android 14 y 15

- La app compila y apunta a **Android 14 (API 34)**; `minSdk` es 26 (Android 8.0).
- El servicio VPN declara `foregroundServiceType="specialUse"`, el permiso `FOREGROUND_SERVICE_SPECIAL_USE` y el subtipo `proxy_vpn`. En Android 14 se llama a `startForeground` con `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`; en versiones anteriores se usa la variante sin tipo.
- El receptor de estado usa `RECEIVER_NOT_EXPORTED` en Android 13 o superior.
- Android 15 aplica edge-to-edge obligatorio a apps con `targetSdk 35`; esta versión todavía usa `targetSdk 34`. Se revisará al subir de SDK.
- Verificación automática: `./gradlew assembleDebug lintDebug testDebugUnitTest --no-daemon --stacktrace`.
- Verificación manual pendiente en dispositivos reales Android 14 y 15 conectados a la WiFi de la UPR.

## Actualizar

La app avisa sola cuando hay versión nueva. Pulsa **Actualizar ahora** y sigue los pasos. No hace falta desinstalar.

Si instalas una versión desde GitHub manualmente, al abrir la app se comprueba el manifiesto firmado y se avisa de actualizaciones posteriores.
