package com.upr.proxy

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStreamReader
import java.util.Base64

class UpdateManifestTest {
    private val vector: JsonObject by lazy { loadVector() }

    private fun loadVector(): JsonObject {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("android-vector.json")) {
            "Falta app/src/test/resources/android-vector.json"
        }
        return stream.use {
            JsonParser.parseReader(InputStreamReader(it, Charsets.UTF_8)).asJsonObject
        }
    }

    private fun keyId(): String = vector.get("key_id").asString

    private fun publicKey(): String = vector.get("public_key").asString

    private fun keys(): Map<String, String> = mapOf(keyId() to publicKey())

    private fun manifestBytes(): ByteArray =
        Base64.getDecoder().decode(vector.get("manifest_b64").asString)

    private fun signatureBytes(): ByteArray =
        Base64.getDecoder().decode(vector.get("signature_b64").asString)

    private fun installedFingerprint(): String = vector.get("installed_fingerprint").asString

    private fun evaluate(
        manifest: ByteArray = manifestBytes(),
        signature: ByteArray = signatureBytes(),
        installedCode: Long = vector.get("installed_version_code").asLong,
        fingerprint: String = installedFingerprint(),
        keyMap: Map<String, String> = keys(),
    ): UpdateManifest.Outcome = UpdateManifest.evaluate(
        manifest,
        signature,
        installedCode,
        fingerprint,
        keyMap,
    )

    private fun sign(manifest: ByteArray, signingKeyId: String = keyId()): ByteArray {
        // Clave de prueba del vector compartido: semilla 0x11 repetida 32 veces.
        val privateKey = Ed25519PrivateKeyParameters(ByteArray(32) { 0x11 }, 0)
        val signer = Ed25519Signer()
        signer.init(true, privateKey)
        signer.update(manifest, 0, manifest.size)
        val signature = Base64.getEncoder().encodeToString(signer.generateSignature())
        return """{"schema":1,"key_id":"$signingKeyId","signature":"$signature"}"""
            .toByteArray(Charsets.UTF_8)
    }

    private fun baseManifestObject(): JsonObject = JsonParser.parseString(
        String(manifestBytes(), Charsets.UTF_8),
    ).asJsonObject

    private fun evaluateSigned(manifest: JsonObject, signingKeyId: String = keyId()): UpdateManifest.Outcome {
        val bytes = manifest.toString().toByteArray(Charsets.UTF_8)
        return evaluate(manifest = bytes, signature = sign(bytes, signingKeyId))
    }

    private fun invalidMessage(outcome: UpdateManifest.Outcome): String {
        assertTrue("Se esperaba Invalid, llegó $outcome", outcome is UpdateManifest.Outcome.Invalid)
        return (outcome as UpdateManifest.Outcome.Invalid).message
    }

    @Test
    fun sharedVectorVerifiesAndSelectsAssetByInstalledSignature() {
        val expected = vector.getAsJsonObject("expected")
        val outcome = evaluate()
        assertTrue(outcome is UpdateManifest.Outcome.Available)
        val info = (outcome as UpdateManifest.Outcome.Available).info
        assertEquals(expected.get("version").asString, info.versionName)
        assertEquals(expected.get("tag").asString, info.tagName)
        assertEquals(expected.get("version_code").asLong, info.versionCode)
        assertEquals(expected.get("mandatory").asBoolean, info.mandatory)
        assertEquals(expected.get("keyed_apk").asString, info.apkName)
        assertEquals(
            "https://github.com/storm2801/upr-proxy/releases/download/v2.1.0/" +
                expected.get("keyed_apk").asString,
            info.apkUrl,
        )
        assertEquals(2345L, info.apkSize)
        assertEquals("22".repeat(32), info.apkSha256)
        assertEquals("8e637c7c", info.signaturePrefix)
        assertEquals("Mejoras de estabilidad y seguridad.", info.changelog)

        val otherKeyed = evaluate(fingerprint = "deadbeef" + "ab".repeat(28))
        assertTrue(otherKeyed is UpdateManifest.Outcome.Available)
        assertEquals(
            expected.get("other_keyed_apk").asString,
            (otherKeyed as UpdateManifest.Outcome.Available).info.apkName,
        )

        val main = evaluate(fingerprint = "00000000" + "ab".repeat(28))
        assertTrue(main is UpdateManifest.Outcome.Available)
        val mainInfo = (main as UpdateManifest.Outcome.Available).info
        assertEquals(expected.get("main_apk").asString, mainInfo.apkName)
        assertEquals(1234L, mainInfo.apkSize)
        assertEquals("11".repeat(32), mainInfo.apkSha256)

        val same = evaluate(installedCode = 70)
        assertTrue(same is UpdateManifest.Outcome.UpToDate)
        val newer = evaluate(installedCode = 71)
        assertTrue(newer is UpdateManifest.Outcome.UpToDate)
    }

    @Test
    fun tamperedManifestOrSignatureIsRejected() {
        val manifest = manifestBytes()
        val position = String(manifest, Charsets.UTF_8).indexOf("\"2.1.0\"") + 2
        val tampered = manifest.clone()
        tampered[position] = '9'.code.toByte()
        val badManifest = evaluate(manifest = tampered)
        assertEquals(
            "La firma del manifiesto no es válida",
            invalidMessage(badManifest),
        )

        val signature = signatureBytes()
        val badSignature = evaluate(signature = signature + " x".toByteArray())
        invalidMessage(badSignature)

        val sigObj = JsonParser.parseString(String(signature, Charsets.UTF_8)).asJsonObject
        val signatureValue = sigObj.get("signature").asString
        val flipped = Base64.getDecoder().decode(signatureValue).clone()
        flipped[0] = (flipped[0].toInt() xor 1).toByte()
        sigObj.addProperty("signature", Base64.getEncoder().encodeToString(flipped))
        val badBytes = evaluate(signature = sigObj.toString().toByteArray(Charsets.UTF_8))
        invalidMessage(badBytes)

        val unknown = JsonParser.parseString(String(signature, Charsets.UTF_8)).asJsonObject
        unknown.addProperty("key_id", "otra-clave")
        val unknownKey = evaluate(signature = unknown.toString().toByteArray(Charsets.UTF_8))
        assertEquals("Clave de firma desconocida", invalidMessage(unknownKey))

        val wrongKey = evaluate(keyMap = mapOf(keyId() to Base64.getEncoder().encodeToString(ByteArray(32))))
        assertEquals("La firma del manifiesto no es válida", invalidMessage(wrongKey))

        val shortKey = evaluate(keyMap = mapOf(keyId() to Base64.getEncoder().encodeToString(ByteArray(31))))
        assertEquals("Clave pública inválida", invalidMessage(shortKey))
    }

    @Test
    fun signedManifestRulesAreStrict() {
        assertEquals("Producto inesperado en el manifiesto", invalidMessage(
            evaluateSigned(JsonObject().apply {
                baseManifestObject().entrySet().forEach { (key, value) -> add(key, value) }
                addProperty("product", "upr-proxy-desktop")
            }),
        ))

        val wrongTag = baseManifestObject()
        wrongTag.addProperty("tag", "v9.9.9")
        assertEquals("La etiqueta no coincide con la versión", invalidMessage(evaluateSigned(wrongTag)))

        val unknownField = baseManifestObject()
        unknownField.addProperty("extra", true)
        assertEquals("Campo desconocido en manifiesto", invalidMessage(evaluateSigned(unknownField)))

        val badPrefix = baseManifestObject()
        badPrefix.getAsJsonArray("assets")[1].asJsonObject.addProperty("signature_prefix", "XYZ")
        assertEquals("Prefijo de firma inválido", invalidMessage(evaluateSigned(badPrefix)))

        val badVersionCode = baseManifestObject()
        badVersionCode.getAsJsonArray("assets")[0].asJsonObject.addProperty("version_code", 71)
        assertEquals("versionCode distinto entre APK", invalidMessage(evaluateSigned(badVersionCode)))

        val duplicate = baseManifestObject()
        val assets = duplicate.getAsJsonArray("assets")
        val second = assets[1].asJsonObject
        second.addProperty("name", assets[0].asJsonObject.get("name").asString)
        assertEquals("Artefacto duplicado", invalidMessage(evaluateSigned(duplicate)))

        val missingField = baseManifestObject()
        missingField.remove("notes")
        assertEquals("Falta un campo en manifiesto", invalidMessage(evaluateSigned(missingField)))

        val malformedVersion = baseManifestObject()
        malformedVersion.addProperty("version", "2.1")
        malformedVersion.addProperty("tag", "v2.1")
        invalidMessage(evaluateSigned(malformedVersion))
    }

    @Test
    fun mandatoryComesFromSignedFieldNotFromNotes() {
        val manifest = baseManifestObject()
        manifest.addProperty("mandatory", false)
        manifest.addProperty("notes", "[MANDATORY] texto antiguo")
        val outcome = evaluateSigned(manifest)
        assertTrue(outcome is UpdateManifest.Outcome.Available)
        val info = (outcome as UpdateManifest.Outcome.Available).info
        assertFalse(info.mandatory)
        assertEquals("[MANDATORY] texto antiguo", info.changelog)

        val required = baseManifestObject()
        required.addProperty("mandatory", true)
        required.addProperty("notes", "Texto normal sin prefijo")
        val outcomeRequired = evaluateSigned(required)
        assertTrue(outcomeRequired is UpdateManifest.Outcome.Available)
        val infoRequired = (outcomeRequired as UpdateManifest.Outcome.Available).info
        assertTrue(infoRequired.mandatory)
        assertEquals("Texto normal sin prefijo", infoRequired.changelog)
    }

    @Test
    fun embeddedAndroidKeysAreValidEd25519PublicKeys() {
        for ((id, value) in UpdateManifest.ANDROID_KEYS) {
            val raw = try {
                Base64.getDecoder().decode(value)
            } catch (error: IllegalArgumentException) {
                throw AssertionError("Clave base64 inválida: $id", error)
            }
            assertEquals("Longitud incorrecta para $id", 32, raw.size)
        }
    }

    @Test
    fun unknownSigningKeyIsRejected() {
        val outcome = evaluateSigned(baseManifestObject(), signingKeyId = "clave-desconocida")
        assertEquals("Clave de firma desconocida", invalidMessage(outcome))
    }
}
