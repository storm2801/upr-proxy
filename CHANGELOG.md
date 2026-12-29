# Changelog

Todos los cambios notables en este proyecto serán documentados en este archivo.

El formato está basado en [Keep a Changelog](https://keepachangelog.com/es/1.1.0/),
y este proyecto se adhiere al [Versionado Semántico](https://semver.org/lang/es/).

## [2.2.7] - 2026-12-29

### Añadido
- **«Acerca de» · Creadores**: el botón de LinkedIn de Héctor Manuel abre su perfil. El de Marcel sigue atenuado y deshabilitado hasta recibir su perfil.
- **Capturas y demostración**: capturas nuevas de la pantalla principal en tema oscuro y claro, con estados desconectado y conectado, y un `demo.gif` animado. Las capturas de «Conectado» se tomaron en emulador contra un proxy local simulado y se documentan como demostración, no como validación de la red UPR.

### Cambiado
- **README**: renueva la sección de capturas en español e inglés, con el GIF, los estados conectados y la nota de demostración.

## [2.2.6] - 2026-12-28

### Cambiado
- **«Acerca de» · Creadores**: más aire en las dos tarjetas con 12dp de relleno, 4dp de separación entre tarjetas, avatar de 36dp, mayor separación entre nombre, handle e insignia y más margen sobre el divisor. Ambas tarjetas mantienen el borde verde activo y la misma altura.

## [2.2.5] - 2026-12-28

### Cambiado
- **«Acerca de» · Creadores**: la tarjeta de Marcel lleva también el borde verde activo, igual que la de Héctor. Ambas comparten anchura, altura y alineación interna; se retira el fondo de tarjeta atenuada.

## [2.2.4] - 2026-12-28

### Cambiado
- **«Acerca de» · Creadores**: Héctor Manuel (`@storm2801`) y Marcel (`@m4rc3lex`) aparecen en tarjetas lado a lado con su avatar de GitHub, rol, botón de GitHub, botón de LinkedIn y enlace externo al perfil. La cabecera «Creadores» muestra el contador de creadores.
- **Tema claro y oscuro**: nuevos colores para el borde activo de la tarjeta destacada y el aro del avatar.
- **Botones de LinkedIn**: quedan visibles pero desactivados hasta configurar los perfiles; se activan solos al rellenar su URL en `AboutActivity`.

## [2.2.3] - 2026-12-27

### Añadido
- **CI**: comprobación de coherencia de versión con `scripts/check-version.mjs` y Dependabot para Gradle y GitHub Actions.
- **Pruebas**: `CampusHttpChunkedTest` cubre la decodificación `Transfer-Encoding: chunked` usada por las actualizaciones.

### Cambiado
- **CI**: acciones actualizadas a sus últimas versiones mayores (`checkout@v7`, `setup-java@v6.3.0`, `setup-node@v7`, `cache@v6`, `upload-artifact@v7`, `action-gh-release@v3.1.1`).
- **Android**: Gradle 8.14.9, AGP 8.13.2, Kotlin 2.4.21, `compileSdk 36` y dependencias actualizadas (AppCompat 1.8.0, Material 1.14.0, ConstraintLayout 2.2.2, RecyclerView 1.4.0, Security Crypto 1.1.0, SplashScreen 1.2.0, Gson 2.15.0, BouncyCastle 1.87). `targetSdk` sigue en 34 hasta validar edge-to-edge en dispositivo real.
- **Publicación**: se elimina el APK firmado con clave alternativa y sus secretos; cada release publica un único `UPRProxy-<versión>.apk`.
- **Gradle**: los espejos de Aliyun pasan a ser opcionales con `-PuprMirrors` o `UPR_USE_MIRRORS=1`; por defecto se usan `google()` y `mavenCentral()`.

### Corregido
- **Android 14+**: `MainActivity` registra el receptor de estado con `ContextCompat.registerReceiver` y `RECEIVER_NOT_EXPORTED`, como exige Android 14 para transmisiones no protegidas.
- **Actualizaciones**: `UpdateManifest` trata una clave pública Ed25519 inválida como error de firma en lugar de propagar `IllegalArgumentException` con BouncyCastle 1.87.
- **Diagnóstico**: `DiagnosticReport` maneja `applicationInfo` nulo con `compileSdk 36`.

## [2.2.2] - 2026-12-26

### Cambiado
- **Capturas del README**: `docs/screenshots/black-theme.png` y `white-theme.png` sustituyen a las capturas anteriores en ambos README, en PNG real sin EXIF.
- **Banners**: `hero.svg`, `hero-en.svg` y `social-preview.svg` renovados con la composición del banner de escritorio, el icono real de la app y el flujo de tráfico; `social-preview.png` regenerado.
- **Aviso de proyecto independiente**: redacción más cercana en README y documentos legales, manteniendo que no hay afiliación, patrocinio ni respaldo oficial de la Universidad de Pinar del Río.

## [2.2.1] - 2026-12-25

### Añadido
- **Documentos legales**: `LICENSE.es.md`, `TERMS.md`, `PRIVACY.md`, `THIRD_PARTY_NOTICES.md` y revisión del `CODE_OF_CONDUCT.md`. README y README_EN enlazan los documentos y aclaran que el proyecto no está afiliado ni respaldado oficialmente por la Universidad de Pinar del Río.
- **Enlace a la app de escritorio** en los README y en la sección de créditos.

### Cambiado
- **«Acerca de»**: el texto con icono de «Buscar actualizaciones», «Ahorro de batería», «Guía de Play Protect» y «Preguntas frecuentes» queda alineado a la izquierda, con el icono pegado al inicio y el estilo existente intacto.
- **Identidad visual**: `hero.svg`, `hero-en.svg`, `flow.svg`, `flow-en.svg`, `social-preview.svg` y `social-preview.png` pasan a la paleta verde oscura de la app de escritorio. Las capturas reales de la app no se recolorean.
- **README**: texto para todo tipo de usuario, enlaces a escritorio y documentos legales, y créditos sin cargos.
- **Licencia**: `LICENSE` pasa a inglés canónico (MIT, titular `storm2801`) y la traducción de referencia queda en `LICENSE.es.md`.
- **Versión 2.2.1 (versionCode 77)**.

### Notas
- Verificación manual pendiente en dispositivos físicos Android 14/15 conectados a la WiFi de la UPR.

## [2.2.0] - 2026-12-25

### Añadido
- **Preguntas frecuentes**: guía `docs/FAQ.md` enlazada desde el README, la documentación y «Acerca de → Preguntas frecuentes».
- **Diagnóstico sanitizado exportable**: reporte sin usuario, contraseña, SSID, IP local ni DNS, con copia y archivo compartido mediante `FileProvider`.
- **Ahorro de batería por fabricante**: pasos para Samsung, Xiaomi, Huawei, OnePlus, OPPO, vivo, Motorola y otros, accesibles desde «Acerca de».
- **Guía de Play Protect** dentro de la app.

### Cambiado
- **Mensajes de conexión instructivos en español**: los detalles técnicos quedan solo en Logs; la VPN se detiene al perder la WiFi o cambiar de red para no usar datos móviles.
- **Logs y Logcat sanitizados**: `LogSanitizer` redacta credenciales, tokens, cookies y parámetros sensibles antes de registrar.
- **Versión 2.2.0 (versionCode 76)**.

### Corregido
- **Tolerancia a cambios de red**: se atienden `onLost` y los cambios de WiFi sin dejar la VPN colgada.

### Notas
- Verificación manual pendiente en dispositivos físicos Android 14/15 conectados a la WiFi de la UPR.

## [2.1.5] - 2026-12-23

### Cambiado
- **Cabecera principal más compacta**: sin la etiqueta «PROXY CORPORATIVO» y con menos espacio vertical.
- **«Acerca de» público**: versión visible, creadores con enlace a GitHub, acceso al repositorio y búsqueda de actualizaciones.
- **Menú de desarrollador renovado**: estado en vivo, servidor de prueba, diagnóstico, resolución de ruta directa UPR y mantenimiento.

## [2.1.4] - 2026-12-23

### Corregido
- **Cabecera de la pantalla principal**: el nombre de la universidad queda en una sola línea y la etiqueta `PROXY CORPORATIVO` pasa a una fila propia alineada con el título, sin apretar ni desalinear el bloque de marca.

## [2.1.3] - 2026-12-23

### Cambiado
- **Logo de la app**: la cabecera, la bienvenida y el menú de desarrollador usan el icono verde con emblema blanco del lanzador en lugar del emblema pequeño tintado.

## [2.1.2] - 2026-12-23

### Corregido
- **Diálogo de actualización**: ahora cabe en pantalla y **Más tarde** siempre queda visible.
- **Novedades legibles**: resumen limpio de 3 líneas; **Ver todo** abre el detalle desplazable.

## [2.1.1] - 2026-12-23

### Corregido
- **Acceso a la intranet de la UPR con la VPN activa**: el tráfico a `*.upr.edu.cu` y a todos los rangos IPv4 privados (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16` y `169.254.0.0/16`) sale directamente por la WiFi, igual que en la app de escritorio, en vez de enviarse al proxy corporativo. El resto del tráfico sigue pasando por el proxy.
- **Resolución y reintento de direcciones**: cada destino directo prueba todas las direcciones IPv4 (y luego IPv6) con timeout por intento y un límite total; si la primera IP no responde, prueba la siguiente. Los sockets se atan a la red WiFi física cuando existe y las IP resueltas para hosts de la UPR se recuerdan temporalmente (10 minutos) para conexiones que usen la IP literal.
- **Diagnóstico sin datos sensibles**: los fallos directos solo registran host, IP, puerto y tipo de error; nunca cuerpos, cabeceras, cookies ni credenciales.

## [2.1.0] - 2026-12-23

### Añadido
- **Actualizador firmado**: la app consulta `manifest.json` y `manifest.json.sig` de la última release, verifica la firma Ed25519 con claves públicas embebidas y valida el esquema antes de confiar en la actualización.
- **Verificación integral antes de instalar**: comprueba `versionCode`, tamaño, SHA-256, paquete, `versionCode` del APK y que esté firmado con los mismos certificados que la app instalada. El campo `mandatory` solo cambia el estilo y el texto del aviso; **Más tarde** sigue disponible siempre.
- **Descarga robusta**: archivo `.part` reanudable con `Range`, reintentos con espera creciente, redirecciones restringidas a GitHub y limpieza de descargas antiguas.
- **Versión pospuesta recordada**: si el usuario elige **Más tarde**, la comprobación automática no vuelve a ofrecer esa versión; la búsqueda manual sí lo hace.
- **Pruebas JVM y vector compartido** con el actualizador de escritorio para verificar firma, selección de APK por firma instalada y reglas del manifiesto.

### Cambiado
- **Publicación de releases**: el workflow genera, firma y verifica el manifiesto, lo publica con los APK y comprueba el archivo descargado de la release. Las notas se toman de `CHANGELOG.md`.

## [2.0.4] - 2026-12-22

### Cambiado
- **Animaciones de conexión y desconexión**: la tarjeta hero usa anillos dobles (principal y secundario con retardo), un brillo diagonal al conectar y una contracción más suave al desconectar.
- **Orbe de estado**: pulso inmediato al conectar y aro de salida que se contrae al desconectar.
- **Transiciones de interfaz**: el botón principal funde su color de fondo, texto e icono; la píldora de estado hace crossfade y un pequeño realce al cambiar.
- **Colores del estado conectado**: degradado más definido, borde menta más visible y texto con mayor contraste en tema claro y oscuro.

## [2.0.3] - 2026-12-22

### Cambiado
- **Tarjeta principal**: el botón Conectar ocupa ahora el espacio de la antigua actividad de red; la cabecera usa el logo en blanco y se quitó la gráfica de actividad.
- **Estado conectado**: la tarjeta hero usa verde salvia en tema claro y esmeralda profundo en tema oscuro, con más contraste frente al estado desconectado; el botón Desconectar es rojo con texto e icono blancos.
- **Animaciones**: se mantiene la onda de conexión y se añade una onda de contracción al desconectar.
- **Notificación**: se eliminó la imagen grande para dejar una notificación más limpia.
- **Tile de Acceso rápido**: icono monocromo y subtítulo Conectado/Desconectado en Android 10 o superior.

### Corregido
- **Tile de Acceso rápido**: el subtítulo y la descripción solo se asignan en Android 10 o superior para evitar errores en versiones anteriores.

## [2.0.2] - 2026-12-21

### Cambiado
- **Logo UPR**: nuevo logo oficial de la Universidad de Pinar del Río en la app, iconos de lanzamiento (adaptativo, legacy y redondo), splash, notificación y documentación.
- **Paleta de colores**: los verdes pasan a los tonos UPR en tema claro y oscuro (botones, tarjetas, orbes, halos, ondas y fondos), manteniendo animaciones y layouts.
- **Documentación y redes**: README, badges, diagramas, `docs/brand` y la vista previa social actualizados; capturas nuevas de la app.

## [2.0.1] - 2026-12-20

### Cambiado
- **Icono de la app**: el icono de lanzamiento y el logo de arranque usan ahora el mismo icono verde con estrella y ondas que la app de escritorio, con fondo adaptativo en degradado y variante monocroma.
- **Nuevo estilo visual alineado con la app de escritorio**: fondo bento oscuro con degradados y halos verdes, tarjetas con bordes translúcidos, tipografía Outfit embebida y textos en español en todas las pantallas, diálogos y menú de desarrollador.
- **Tema claro y oscuro**: botón luna/sol en la cabecera para alternar entre ambos temas, con preferencia guardada independiente del ajuste del sistema. La paleta clara replica `Theme.light` de la app de escritorio.
- **Animaciones de escritorio**: halos del fondo que derivan lentamente, ondas y contornos de la tarjeta hero que se mueven (7 s y 9 s), pulso del orbe cada 5.2 s, transición de estado con fundido cruzado, brillo y onda de conexión, barra indeterminada al procesar y giro del icono luna/sol.
- **Orbe de estado y gráfica de actividad**: la pantalla principal muestra un orbe animado (reposo, procesando, conectado) y una sparkline verde del tráfico reciente.
- **Flujo de trabajo unificado**: `CONTRIBUTING.md` y la plantilla de PR siguen el modelo de la app de escritorio; CI (`build.yml`) y release (`release.yml`) quedaron separados y las etiquetas `v*` se validan contra `versionName`.

### Corregido
- **Permiso de vibración**: se declaró `VIBRATE` en el manifiesto para la vibración al activar el modo desarrollador.

## [2.0] - 2026-12-18

### Cambiado
- **Migración completa a Kotlin**: las 23 clases Java de la app se reescribieron en Kotlin manteniendo la misma interfaz, preferencias, acciones y flujo de actualizaciones firmadas.

### Corregido
- **Acceso a direcciones locales de la UPR**: el tráfico a `*.upr.edu.cu` y a `10.2.0.0/16` sale directamente por la WiFi de la universidad, sin pasar por el proxy corporativo.
- **Compilación en GitHub Actions**: se aumentó el heap de Gradle para que R8 pueda minificar el APK release con Kotlin 2.2.

## [1.3.7] - 2026-12-15

### Corregido
- **Regresión de conexión en 1.3.6**: `TProxyStartService` crea el hilo nativo y retorna de inmediato; ya no se interpreta ese retorno como caída del motor. La VPN vuelve a conectarse.
- **Actualizaciones desde la app en la WiFi de la UPR**: la comprobación de versión y la descarga del APK usan el proxy corporativo con las credenciales guardadas cuando la app está en la red de la UPR.

## [1.3.6] - 2026-12-15

### Corregido
- **Credenciales incorrectas**: el proxy ahora devuelve el error `407` real y la app muestra «Usuario o contraseña incorrectos» sin activar la VPN ni fingir conexión.
- **Conexión bloqueada tras corregir credenciales**: el servicio espera a que el túnel y el puente local terminen de apagarse antes de aceptar una conexión nueva, por lo que ya no queda atascado ni hace falta desinstalar la app.
- **Estado de conexión**: la VPN solo se marca como conectada cuando el túnel local arrancó correctamente.
- **Login automático del portal**: no se da por bueno si el proxy sigue rechazando las credenciales.

## [1.3.5] - 2026-12-09

### Añadido
- **Login automático de la intranet**: al pulsar **Conectar**, si el portal de la UPR sigue pendiente, la app inicia sesión sola con el usuario y la contraseña guardados y después activa la VPN. Ya no hay que abrir la intranet a mano cada día.
- **Renovación automática**: si la WiFi se reconecta o la red vuelve, la app intenta renovar la sesión del portal en segundo plano.
- La notificación muestra «Preparando conexión…» e «Iniciando sesión en la intranet…» durante el arranque.

### Corregido
- **Fuga de conexiones**: los sockets contra el proxy se liberaban solo al desconectar la VPN. Ahora se cierran al terminar cada conexión, evitando que la app agote los descriptores en sesiones largas.
- **Reintentos del proxy**: se toleran mejor los 503 transitorios, se usa la IP directa si falla el DNS y se añadió keep-alive y timeout de handshake para evitar conexiones colgadas.

## [1.3.4] - 2026-12-09

### Corregido
- **Notificación**: ahora usa el nuevo logo de la estrella con ondas en la barra de estado y muestra el logo a color en la notificación expandida. Se ajustaron los tamaños por densidad para que se vea nítido.

## [1.3.3] - 2026-12-09

### Corregido
- **Icono del lanzador**: el logo ahora tiene márgenes equilibrados y ya no queda pegado a los bordes del icono. Se ajustaron también los iconos redondos, la pantalla de inicio y el logo interior de la app.

## [1.3.2] - 2026-12-09

### Añadido
- **Nuevo icono e identidad visual**: la estrella con ondas de conexión sustituye al logo anterior en el lanzador, la cabecera, el onboarding, el menú de desarrollador y la pantalla de inicio. Fondo blanco para el icono y versión transparente dentro de la app.

### Corregido
- **Estado de conexión**: el botón, la notificación y el servicio VPN ya no pueden quedar desincronizados. Se ignoran los toques repetidos mientras hay una conexión o desconexión en curso y la interfaz solo refleja el estado real del servicio.
- **Desconexión bloqueada**: se eliminó el mecanismo que forzaba «desconectado» en la interfaz cuando el servicio todavía seguía activo; ahora se reintenta cerrar el servicio sin falsear el estado.
- **Actualizaciones**: el comprobador elige el APK firmado con la misma clave que la app instalada, permitiendo actualizar tanto desde versiones 1.3.x como desde versiones anteriores.

## [1.3.1] - 2026-12-08

### Cambiado
- **Onboarding**: el texto «Solo 4 datos» pasa a «Solo 2 datos», ya que solo se piden usuario y contraseña.
- **Pantalla principal**: eliminado el botón «Configurar WiFi»; «Abrir intranet UPR» queda centrado y a todo el ancho.
- **Servidor y puerto**: ocultos de la pantalla principal; ahora solo se configuran desde el menú de desarrollador (nueva sección «Servidor proxy»).

### Añadido
- **Aviso de actualización**: al abrir la app se comprueba si hay una versión nueva y se muestra un aviso con el botón «Actualizar ahora», que descarga e instala automáticamente tras verificar que el APK está firmado con la clave oficial.

## [1.3.0] - 2026-12-08

### Añadido
- **Verificación de firma en actualizaciones**: antes de instalar un APK descargado se compara su huella SHA-256 con la de la app instalada, garantizando que solo se aceptan compilaciones firmadas con la clave oficial de UPR Proxy.

### Cambiado
- **Rediseño visual**: nueva cabecera con degradado verde, tarjetas más limpias, métricas de estado en mosaico y accesos rápidos con iconos (pantalla principal, onboarding, logs y login UPR).
- Se mantiene la paleta corporativa verde de la UPR en todos los elementos.

### Corregido
- **`ProxyVpnService`**: eliminados bloques duplicados de DNS, `WakeLock` y monitor de red; el DNS interno `10.0.0.1` ya solo se registra una vez.
- **`MainActivity`**: doble llamada a `super.onResume()` y refresco de UI que podía quedar duplicado tras volver a la app.
- **Notificación**: se usa el icono de notificación correcto en lugar del icono de lanzador.
- **Login UPR**: escapado seguro de saltos de línea y separadores Unicode en las credenciales inyectadas por JavaScript.
- **Tile de ajustes rápidos**: el estado se revalida después de conectar/desconectar.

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
