package com.upr.proxy

/**
 * Redacción de secretos para registros y diagnósticos.
 *
 * Aplica dos capas: patrones conocidos (URLs con credenciales, cabeceras de
 * autorización, cookies, parámetros de consulta y asignaciones `clave=valor`)
 * y valores exactos de usuario/contraseña cuando se conocen. Es Kotlin puro,
 * sin dependencias de Android, para probarlo en la JVM.
 */
object LogSanitizer {
    const val PLACEHOLDER = "[REDACTADO]"

    private val SENSITIVE_KEYS = listOf(
        "proxy-authorization",
        "set-cookie",
        "authorization",
        "refresh_token",
        "access_token",
        "contraseña",
        "contrasena",
        "credentials",
        "auth_pass",
        "auth_user",
        "api_key",
        "id_token",
        "passphrase",
        "session_id",
        "sessionid",
        "jsessionid",
        "phpsessid",
        "credential",
        "password",
        "passwd",
        "cookie",
        "secret",
        "apikey",
        "api-key",
        "token",
        "session",
        "username",
        "usuario",
        "clave",
        "creds",
        "pass",
        "user",
        "pwd",
        "auth",
    ).sortedByDescending { it.length }.joinToString("|")

    private val URL_USERINFO = Regex(
        """([A-Za-z][A-Za-z0-9+.-]*://)([^/?#\s"'<>]+)@([^/?#\s"'<>]+)""",
    )

    private val BARE_USERINFO = Regex(
        """(^|[\s,;()\[\]{}"'<>/=])([^\s,;()\[\]{}"'<>/=@]+:[^\s,;()\[\]{}"'<>/=@]+)@""",
    )

    private val AUTH_SCHEME = Regex(
        """(?i)\b(basic|bearer)\s+(?!\[REDACTADO\])([^\s"',;)\]}]+)""",
    )

    private val QUERY_VALUE = Regex(
        """([?&])([A-Za-z0-9_.%\-]+)=([^&\s"'#<>()]*)""",
    )

    private val ASSIGNMENT = Regex(
        """(?i)(?<![A-Za-z0-9_])($SENSITIVE_KEYS)(\s*["']?\s*[:=]\s*)("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|(?!\[REDACTADO\])[^\s&,;)\]}"'<>]+)""",
    )

    /** Redacta solo con patrones, sin conocer las credenciales activas. */
    @JvmStatic
    fun redactSensitive(text: String): String {
        var output = URL_USERINFO.replace(text) { match ->
            val groups = match.groupValues
            "${groups[1]}$PLACEHOLDER@${groups[3]}"
        }
        output = BARE_USERINFO.replace(output) { match ->
            "${match.groupValues[1]}$PLACEHOLDER@"
        }
        output = AUTH_SCHEME.replace(output) { match ->
            "${match.groupValues[1]} $PLACEHOLDER"
        }
        output = QUERY_VALUE.replace(output) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}=$PLACEHOLDER"
        }
        output = ASSIGNMENT.replace(output) { match ->
            val groups = match.groupValues
            val raw = groups[3]
            val safeValue = when {
                raw.startsWith("\"") -> "\"$PLACEHOLDER\""
                raw.startsWith("'") -> "'$PLACEHOLDER'"
                else -> PLACEHOLDER
            }
            "${groups[1]}${groups[2]}$safeValue"
        }
        return output
    }

    /** Redacta patrones y valores secretos conocidos (contraseña, tokens). */
    @JvmStatic
    fun sanitize(text: String, secrets: List<String> = emptyList()): String {
        var output = redactSensitive(text)
        secrets.asSequence()
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }
            .forEach { secret -> output = output.replace(secret, PLACEHOLDER) }
        return output
    }

    /**
     * Redacta usuario y contraseña. La contraseña se sustituye en cualquier
     * posición; el usuario solo como palabra completa para no romper textos.
     */
    @JvmStatic
    fun sanitizeForCredentials(text: String, username: String, password: String): String {
        var output = sanitize(text, listOf(password))
        val trimmedUser = username.trim()
        if (trimmedUser.isNotEmpty()) {
            output = replaceIdentifier(output, trimmedUser, PLACEHOLDER)
        }
        return output
    }

    private fun replaceIdentifier(text: String, identifier: String, replacement: String): String {
        val output = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            if (text.regionMatches(index, identifier, 0, identifier.length) &&
                isBoundaryBefore(text, index) &&
                isBoundaryAfter(text, index + identifier.length)
            ) {
                output.append(replacement)
                index += identifier.length
            } else {
                output.append(text[index])
                index++
            }
        }
        return output.toString()
    }

    private fun isBoundaryBefore(text: String, index: Int): Boolean =
        index == 0 || !isWordChar(text[index - 1])

    private fun isBoundaryAfter(text: String, index: Int): Boolean =
        index >= text.length || !isWordChar(text[index])

    private fun isWordChar(char: Char): Boolean = char.isLetterOrDigit() || char == '_'
}
