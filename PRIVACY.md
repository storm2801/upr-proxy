# Política de privacidad

Última actualización: 25 de diciembre de 2026.

Esta política describe qué datos trata **UPR Proxy** para Android (la «app») y
este repositorio, y con qué finalidad.

## 1. Responsable

UPR Proxy es un proyecto independiente mantenido por la comunidad. No cuenta
con afiliación, patrocinio ni respaldo oficial de la Universidad de Pinar del
Río (UPR) ni de sus dependencias. El responsable del tratamiento es el
mantenedor del proyecto, [@storm2801](https://github.com/storm2801),
contactable en el [repositorio](https://github.com/storm2801/upr-proxy). Para
vulnerabilidades, usa el aviso privado descrito en [SECURITY.md](SECURITY.md).

## 2. Resumen

- **Sin telemetría, analíticas ni rastreo.** La app no envía estadísticas de
  uso a ningún servidor del proyecto.
- **Sin cuentas propias.** No hay registro ni inicio de sesión en servidores del
  proyecto.
- **Las credenciales del campus se guardan cifradas en el dispositivo** con
  Android Keystore; no se envían a servidores del proyecto.
- **El diagnóstico solo sale del teléfono si el usuario lo comparte**, después
  de generarlo y revisarlo. La app no activa copias de seguridad de Android
  (`allowBackup="false"`).

## 3. Datos que la app guarda en tu dispositivo

| Dato | Ubicación | Finalidad |
|---|---|---|
| Usuario y contraseña del portal UPR | `EncryptedSharedPreferences` con AES-256-GCM y clave maestra en Android Keystore (`upr_proxy_secure`) | Autenticación ante el proxy y el portal de la UPR |
| Servidor y puerto del proxy | El mismo almacén cifrado (por defecto `proxy.upr.edu.cu:8080`) | Destino de la conexión; solo cambia con el modo desarrollador |
| Preferencias de la app | `SharedPreferences` privadas: tema claro/oscuro, onboarding y modo desarrollador | Recordar la apariencia y el estado de la interfaz |
| Actualización pospuesta | `upr_proxy_update` en `SharedPreferences` privadas | Recordar la versión que el usuario decidió posponer |
| Registro de sesión | Solo en memoria durante la ejecución | Mostrar el detalle técnico en Logs y en el diagnóstico; pasa por un redactor que oculta credenciales, tokens, cookies y parámetros sensibles |
| Diagnóstico exportado | `cacheDir/diagnostics/diagnostico-upr-proxy-*.txt` | Lo genera el usuario al solicitar «Compartir diagnóstico»; incluye versión, dispositivo y registro saneado, sin usuario, contraseña, SSID, IP local ni DNS |
| APK descargado para actualizar | `cacheDir` de la app | Instalar la actualización firmada cuando el usuario la acepta |

La app no lee el contenido de tu navegación ni guarda el historial de tráfico.
Las métricas de sesión viven en memoria.

> En dispositivos muy antiguos donde el cifrado con Keystore no esté
> disponible, `SecurePrefs` recurre a `SharedPreferences` privadas para no
> bloquear la app. Esa carpeta también es privada del sistema Android.

## 4. Datos que se envían fuera del dispositivo

La app solo se comunica con:

- **El proxy de la UPR** (`proxy.upr.edu.cu:8080`, con respaldo en
  `10.2.1.80`): envía usuario y contraseña mediante autenticación Basic y las
  conexiones a los destinos que solicites. Ese tráfico depende de la red del
  campus y de sus políticas, no del proyecto.
- **El portal cautivo de la UPR** (`upr-wifi.upr.edu.cu:8003`): cuando el login
  automático o manual está activo, envía las credenciales del usuario al portal
  de la universidad para iniciar sesión. El usuario también puede abrir la
  intranet desde la app.
- **La intranet y los servicios `*.upr.edu.cu`**: el tráfico a esos dominios y
  a rangos IPv4 privados sale directo por la WiFi, sin pasar por el proxy.
- **GitHub Releases** (`github.com`, servidores de descarga de GitHub): al
  comprobar actualizaciones o descargar el APK, la app envía peticiones HTTPS
  para descargar `manifest.json`, `manifest.json.sig` y el APK. No envía
  credenciales del campus. GitHub aplica su propia política de privacidad.

La app no envía datos a servidores propios del proyecto ni los vende o comparte
con terceros con fines comerciales.

## 5. Diagnósticos y registros

- El registro de la sesión se mantiene en memoria, pasa por un redactor que
  oculta credenciales, tokens y cookies, y no se envía a ningún servidor.
- «Compartir diagnóstico» crea un archivo `.txt` local (sin usuario,
  contraseña, SSID, IP local ni DNS) y abre el selector de Android para que
  elijas a quién enviarlo. **No se envía automáticamente.** Aun así, puede
  incluir el servidor configurado y destinos de red: revísalo antes de
  compartirlo en un issue o reporte.
- Los reportes de seguridad deben enviarse por el aviso privado descrito en
  [SECURITY.md](SECURITY.md), nunca en issues públicos con secretos.

## 6. Permisos

- **Servicio de VPN de Android**: necesario para crear la VPN local que envía
  el tráfico al proxy. Android muestra su propio aviso y se puede revocar.
- **Internet y estado de red**: comprobar la conexión y detectar la WiFi de la
  UPR.
- **Servicio en primer plano y notificaciones**: mantener la VPN activa y
  avisar del estado; se puede denegar la notificación sin afectar a la VPN.
- **Instalar paquetes desconocidos**: solo para instalar las actualizaciones
  firmadas que el usuario acepta.
- **Wake lock y vibración**: mantener la sesión y dar aviso háptico; no
  recopilan datos.

## 7. Menores

La app no está dirigida a menores de 13 años y no recopila datos personales de
menores de forma consciente. Las credenciales de la red del campus son las del
usuario que las introduce.

## 8. Conservación y eliminación

Los datos permanecen en tu dispositivo hasta que los borres:

- Para olvidar las credenciales guardadas: borra los datos de la app desde
  **Ajustes → Aplicaciones → UPR Proxy → Almacenamiento → Borrar datos**.
- Para borrar preferencias y estado del actualizador: borra los datos de la
  app o desinstálala.
- Para borrar un diagnóstico o un APK descargado: usa «Borrar datos» o elimina
  la carpeta de caché correspondiente.
- Al desinstalar la app se borran sus datos locales y su clave del Keystore;
  el archivo de diagnóstico que hayas compartido previamente queda en la app o
  el destino donde lo guardaste.

## 9. Seguridad

Las credenciales se guardan cifradas en el dispositivo. El actualizador verifica
la firma Ed25519 del manifiesto, el `versionCode`, el SHA-256 y la firma del
APK antes de instalar. La VPN es local y la app no usa proxies ni servidores
del proyecto. Ninguna medida de seguridad es infalible; consulta
[SECURITY.md](SECURITY.md) para reportar problemas.

## 10. Derechos

Como los datos se guardan localmente y el proyecto no mantiene una base de
datos de usuarios, puedes ejercer el acceso, la rectificación y la supresión
directamente en tu dispositivo. Para cualquier duda, contacta con el mantenedor
en el repositorio.

## 11. Cambios en esta política

Esta política puede actualizarse si cambian la app o sus prácticas de datos. La
versión vigente se publica en este archivo con su fecha de actualización.

## 12. Terceros

La Universidad de Pinar del Río, GitHub, el fabricante de tu dispositivo y los
proveedores de tu sistema operativo tienen sus propias políticas de privacidad.
Este proyecto no controla esos servicios ni sus prácticas.
