package com.upr.proxy

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.io.StringReader
import java.util.Base64

/**
 * Verificación y validación del manifiesto firmado de Android.
 *
 * La firma Ed25519 cubre los bytes exactos de `manifest.json`. Este objeto no
 * conoce Android ni la red: se prueba directamente en la JVM con vectores
 * compartidos con el actualizador de escritorio.
 */
object UpdateManifest {
    const val PRODUCT = "upr-proxy-android"
    private const val SCHEMA = 1
    private const val REPO = "storm2801/upr-proxy"
    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val MAX_SIGNATURE_BYTES = 4 * 1024
    private const val MAX_NOTES_CHARS = 32 * 1024
    private const val MAX_ASSET_SIZE = 512L * 1024L * 1024L
    private const val MAX_VERSION_CODE = 2_100_000_000L

    /** Claves públicas Ed25519 embebidas; la segunda queda lista para rotar. */
    val ANDROID_KEYS: Map<String, String> = mapOf(
        "android-2026-01" to "/9ujk5ZcUT+eQraAi+jHMwv/QHIVmUFqu5msS0PizJg=",
        "android-2027-01" to "bN1EhtS/J2VsUmsYUnL4rx2CdFT6SoBSHo1Y/pojG8Y=",
    )

    sealed class Outcome {
        data class Available(val info: UpdateInfo) : Outcome()
        data class UpToDate(val versionName: String) : Outcome()
        data class Invalid(val message: String) : Outcome()
    }

    private class InvalidManifest(message: String) : Exception(message)

    private data class Asset(
        val name: String,
        val size: Long,
        val sha256: String,
        val versionCode: Long,
        val signaturePrefix: String?,
    )

    /**
     * Verifica firma, esquema y campos; devuelve la actualización disponible o
     * el error. `keys` solo se sustituye en pruebas unitarias.
     */
    @JvmStatic
    @JvmOverloads
    fun evaluate(
        manifestBytes: ByteArray,
        signatureBytes: ByteArray,
        installedVersionCode: Long,
        installedFingerprint: String,
        keys: Map<String, String> = ANDROID_KEYS,
    ): Outcome {
        return try {
            parseAndVerify(manifestBytes, signatureBytes, installedVersionCode, installedFingerprint, keys)
        } catch (error: InvalidManifest) {
            Outcome.Invalid(error.message ?: "Manifiesto de actualización inválido")
        }
    }

    private fun parseAndVerify(
        manifestBytes: ByteArray,
        signatureBytes: ByteArray,
        installedVersionCode: Long,
        installedFingerprint: String,
        keys: Map<String, String>,
    ): Outcome {
        if (manifestBytes.isEmpty() || manifestBytes.size > MAX_MANIFEST_BYTES) {
            throw InvalidManifest("Tamaño de manifiesto inválido")
        }
        if (signatureBytes.isEmpty() || signatureBytes.size > MAX_SIGNATURE_BYTES) {
            throw InvalidManifest("Firma de manifiesto inválida")
        }

        val sigObj = parseObject(signatureBytes, "firma")
        requireExactKeys(sigObj, setOf("schema", "key_id", "signature"), "firma")
        if (intField(sigObj, "schema") != SCHEMA) {
            throw InvalidManifest("Esquema de firma desconocido")
        }
        val keyId = stringField(sigObj, "key_id")
        val publicKeyB64 = keys[keyId] ?: throw InvalidManifest("Clave de firma desconocida")
        val signature = decodeBase64(stringField(sigObj, "signature"), "firma")
        if (signature.size != 64) throw InvalidManifest("Firma de manifiesto inválida")

        val publicKey = decodeBase64(publicKeyB64, "clave pública")
        if (publicKey.size != 32) throw InvalidManifest("Clave pública inválida")
        val verifier = Ed25519Signer()
        // BouncyCastle 1.87 valida el punto al construir la clave y lanza
        // IllegalArgumentException si los 32 bytes no forman una clave Ed25519.
        val publicKeyParams = try {
            Ed25519PublicKeyParameters(publicKey, 0)
        } catch (error: IllegalArgumentException) {
            throw InvalidManifest("La firma del manifiesto no es válida")
        }
        verifier.init(false, publicKeyParams)
        verifier.update(manifestBytes, 0, manifestBytes.size)
        if (!verifier.verifySignature(signature)) {
            throw InvalidManifest("La firma del manifiesto no es válida")
        }

        val manifest = parseObject(manifestBytes, "manifiesto")
        requireExactKeys(
            manifest,
            setOf("schema", "product", "version", "tag", "channel", "published_at", "mandatory", "notes", "assets"),
            "manifiesto",
        )
        if (intField(manifest, "schema") != SCHEMA) {
            throw InvalidManifest("Esquema de manifiesto desconocido")
        }
        if (stringField(manifest, "product") != PRODUCT) {
            throw InvalidManifest("Producto inesperado en el manifiesto")
        }
        val version = stringField(manifest, "version")
        if (!VERSION_REGEX.matches(version) || version.length > 64) {
            throw InvalidManifest("Versión inválida en el manifiesto")
        }
        val tag = stringField(manifest, "tag")
        if (tag != "v$version") {
            throw InvalidManifest("La etiqueta no coincide con la versión")
        }
        if (stringField(manifest, "channel") != "stable") {
            throw InvalidManifest("Canal inesperado en el manifiesto")
        }
        val publishedAt = stringField(manifest, "published_at")
        if (publishedAt.isEmpty() || publishedAt.length > 64) {
            throw InvalidManifest("Fecha de publicación inválida")
        }
        val mandatory = booleanField(manifest, "mandatory")
        val notes = stringField(manifest, "notes")
        if (notes.length > MAX_NOTES_CHARS) {
            throw InvalidManifest("Notas de la versión demasiado largas")
        }

        val assetsElement = manifest.get("assets")
        if (assetsElement == null || !assetsElement.isJsonArray) {
            throw InvalidManifest("Lista de artefactos inválida")
        }
        val assetsJson = assetsElement.asJsonArray
        if (assetsJson.size() == 0 || assetsJson.size() > 32) {
            throw InvalidManifest("Lista de artefactos inválida")
        }
        val assets = parseAssets(assetsJson)

        val installedPrefix = installedFingerprint.lowercase().take(8)
        val chosen = assets.firstOrNull { it.signaturePrefix != null && it.signaturePrefix == installedPrefix }
            ?: assets.firstOrNull { it.signaturePrefix == null }
            ?: throw InvalidManifest("No hay un APK compatible con la firma instalada")

        if (chosen.versionCode <= installedVersionCode) {
            return Outcome.UpToDate(version)
        }
        return Outcome.Available(
            UpdateInfo(
                versionName = version,
                tagName = tag,
                versionCode = chosen.versionCode,
                apkUrl = "https://github.com/$REPO/releases/download/$tag/${chosen.name}",
                apkSize = chosen.size,
                apkSha256 = chosen.sha256,
                apkName = chosen.name,
                changelog = notes,
                mandatory = mandatory,
                publishedAt = publishedAt,
                htmlUrl = "https://github.com/$REPO/releases/tag/$tag",
                signaturePrefix = chosen.signaturePrefix,
            ),
        )
    }

    private fun parseAssets(array: JsonArray): List<Asset> {
        val result = ArrayList<Asset>(array.size())
        val names = HashSet<String>()
        val prefixes = HashSet<String?>()
        var versionCode: Long? = null
        for (element in array) {
            if (!element.isJsonObject) throw InvalidManifest("Artefacto inválido")
            val obj = element.asJsonObject
            val allowed = setOf(
                "os", "arch", "kind", "name", "size", "sha256", "version_code", "signature_prefix",
            )
            requireExactKeys(obj, allowed, "artefacto", optional = setOf("signature_prefix"))
            if (stringField(obj, "os") != "android"
                || stringField(obj, "arch") != "universal"
                || stringField(obj, "kind") != "apk"
            ) {
                throw InvalidManifest("Artefacto de Android inválido")
            }
            val name = stringField(obj, "name")
            if (!NAME_REGEX.matches(name) || name.contains("..") || !name.endsWith(".apk")) {
                throw InvalidManifest("Nombre de APK inválido")
            }
            if (!names.add(name)) throw InvalidManifest("Artefacto duplicado")
            val size = longField(obj, "size", 1L, MAX_ASSET_SIZE, "tamaño de APK inválido")
            val sha256 = stringField(obj, "sha256")
            if (!SHA256_REGEX.matches(sha256)) throw InvalidManifest("SHA-256 del APK inválido")
            val code = longField(obj, "version_code", 1L, MAX_VERSION_CODE, "versionCode inválido")
            if (versionCode != null && versionCode != code) {
                throw InvalidManifest("versionCode distinto entre APK")
            }
            versionCode = code
            val prefix = if (obj.has("signature_prefix")) {
                val value = stringField(obj, "signature_prefix")
                if (!PREFIX_REGEX.matches(value)) throw InvalidManifest("Prefijo de firma inválido")
                value
            } else {
                null
            }
            if (!prefixes.add(prefix)) throw InvalidManifest("Artefacto duplicado")
            result.add(Asset(name, size, sha256, code, prefix))
        }
        return result
    }

    private fun parseObject(bytes: ByteArray, what: String): JsonObject {
        val text = String(bytes, Charsets.UTF_8)
        val reader = JsonReader(StringReader(text))
        reader.setStrictness(Strictness.STRICT)
        try {
            val element: JsonElement = JsonParser.parseReader(reader)
            if (reader.peek() != JsonToken.END_DOCUMENT || !element.isJsonObject) {
                throw InvalidManifest("JSON de $what inválido")
            }
            return element.asJsonObject
        } catch (error: InvalidManifest) {
            throw error
        } catch (_: Exception) {
            throw InvalidManifest("JSON de $what inválido")
        }
    }

    private fun requireExactKeys(
        obj: JsonObject,
        allowed: Set<String>,
        what: String,
        optional: Set<String> = emptySet(),
    ) {
        if (obj.keySet().any { it !in allowed }) throw InvalidManifest("Campo desconocido en $what")
        val required = allowed - optional
        if (!obj.keySet().containsAll(required)) throw InvalidManifest("Falta un campo en $what")
    }

    private fun stringField(obj: JsonObject, name: String): String {
        val value = obj.get(name)
        if (value == null || !value.isJsonPrimitive || !value.asJsonPrimitive.isString) {
            throw InvalidManifest("Campo $name inválido")
        }
        return value.asString
    }

    private fun booleanField(obj: JsonObject, name: String): Boolean {
        val value = obj.get(name)
        if (value == null || !value.isJsonPrimitive || !value.asJsonPrimitive.isBoolean) {
            throw InvalidManifest("Campo $name inválido")
        }
        return value.asBoolean
    }

    private fun intField(obj: JsonObject, name: String): Int {
        val value = longField(obj, name, Long.MIN_VALUE, Long.MAX_VALUE, "Campo $name inválido")
        if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) throw InvalidManifest("Campo $name inválido")
        return value.toInt()
    }

    private fun longField(
        obj: JsonObject,
        name: String,
        minimum: Long,
        maximum: Long,
        error: String,
    ): Long {
        val value = obj.get(name)
        if (value == null || !value.isJsonPrimitive || !value.asJsonPrimitive.isNumber) {
            throw InvalidManifest(error)
        }
        val raw = value.asString
        if (!INTEGER_REGEX.matches(raw)) throw InvalidManifest(error)
        val parsed = raw.toLongOrNull() ?: throw InvalidManifest(error)
        if (parsed < minimum || parsed > maximum) throw InvalidManifest(error)
        return parsed
    }

    private fun decodeBase64(value: String, what: String): ByteArray {
        return try {
            Base64.getDecoder().decode(value)
        } catch (_: IllegalArgumentException) {
            throw InvalidManifest("Base64 inválido en $what")
        }
    }

    private val VERSION_REGEX = Regex("^[0-9]+\\.[0-9]+\\.[0-9]+(-[0-9A-Za-z-]+(\\.[0-9A-Za-z-]+)*)?$")
    private val NAME_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private val PREFIX_REGEX = Regex("^[0-9a-f]{8}$")
    private val INTEGER_REGEX = Regex("^-?[0-9]+$")
}
