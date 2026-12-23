import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync } from 'node:crypto';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

import {
  ANDROID_PUBLIC_KEYS,
  buildManifestObject,
  collectAndroidAssets,
  publicKeyFromBase64,
  loadPrivateKey,
  prepareNotes,
  serializeManifest,
  signManifestBytes,
  verifyManifest,
} from './update-manifest.mjs';

function sharedVector() {
  const path = fileURLToPath(new URL('../app/src/test/resources/android-vector.json', import.meta.url));
  return JSON.parse(readFileSync(path, 'utf8'));
}

test('verifica el vector firmado compartido con Android y escritorio', () => {
  const vector = sharedVector();
  const manifestBytes = Buffer.from(vector.manifest_b64, 'base64');
  const signatureBytes = Buffer.from(vector.signature_b64, 'base64');
  const keys = { [vector.key_id]: vector.public_key };
  const manifest = verifyManifest(manifestBytes, signatureBytes, keys);
  assert.equal(manifest.product, 'upr-proxy-android');
  assert.equal(manifest.version, vector.expected.version);
  assert.equal(manifest.tag, vector.expected.tag);
  assert.equal(manifest.mandatory, vector.expected.mandatory);
  assert.equal(manifest.assets.length, 3);
  assert.equal(manifest.assets[0].name, vector.expected.main_apk);
  assert.equal(manifest.assets[1].name, vector.expected.keyed_apk);
  assert.equal(manifest.assets[1].signature_prefix, '8e637c7c');
  assert.equal(manifest.assets[2].name, vector.expected.other_keyed_apk);

  const tampered = Buffer.from(manifestBytes);
  tampered[tampered.indexOf(Buffer.from('2.1.0'))] ^= 1;
  assert.throws(
    () => verifyManifest(tampered, signatureBytes, keys),
    /La firma del manifiesto no es válida/,
  );

  assert.throws(
    () => verifyManifest(manifestBytes, signatureBytes, { 'clave-desconocida': vector.public_key }),
    /Clave de firma desconocida/,
  );
});

test('genera, firma y verifica un manifiesto Android de prueba', () => {
  const dir = mkdtempSync(join(tmpdir(), 'upr-manifest-'));
  try {
    writeFileSync(join(dir, 'UPRProxy-2.1.0.apk'), Buffer.from('apk principal de prueba'));
    writeFileSync(join(dir, 'UPRProxy-key8e637c7c.apk'), Buffer.from('apk con clave alternativa'));
    writeFileSync(join(dir, 'UPRProxy-keydeadbeef.apk'), Buffer.from('apk con otra clave'));
    writeFileSync(join(dir, 'UPRProxy-keynohex.apk'), Buffer.from('se ignora por prefijo inválido'));

    const assets = collectAndroidAssets(dir, '2.1.0', 70);
    assert.equal(assets.length, 3);
    assert.equal(assets[0].name, 'UPRProxy-2.1.0.apk');
    assert.equal('signature_prefix' in assets[0], false);
    assert.equal(assets[0].version_code, 70);
    assert.equal(assets[1].name, 'UPRProxy-key8e637c7c.apk');
    assert.equal(assets[1].signature_prefix, '8e637c7c');
    assert.equal(assets[2].name, 'UPRProxy-keydeadbeef.apk');

    const prepared = prepareNotes('  [MANDATORY] Notas de la versión\n- Cambio', false);
    assert.equal(prepared.mandatory, true);
    assert.equal(prepared.notes, 'Notas de la versión\n- Cambio');

    const manifest = buildManifestObject({
      version: '2.1.0',
      versionCode: 70,
      notes: prepared.notes,
      mandatory: prepared.mandatory,
      publishedAt: '2026-12-23T00:00:00Z',
      assets,
    });
    const manifestBytes = Buffer.from(serializeManifest(manifest), 'utf8');

    const { privateKey, publicKey } = generateKeyPairSync('ed25519');
    const rawPublicKey = publicKey.export({ format: 'der', type: 'spki' }).subarray(-32).toString('base64');
    const exportedPem = privateKey.export({ format: 'pem', type: 'pkcs8' }).toString('utf8');
    const loadedKey = loadPrivateKey(Buffer.from(exportedPem, 'utf8').toString('base64'));
    const signatureBytes = signManifestBytes(manifestBytes, loadedKey, 'android-test');
    const keys = { 'android-test': rawPublicKey };

    const verified = verifyManifest(manifestBytes, signatureBytes, keys);
    assert.equal(verified.tag, 'v2.1.0');
    assert.equal(verified.mandatory, true);
    assert.equal(verified.assets.length, 3);

    const tampered = Buffer.from(manifestBytes);
    tampered[tampered.length - 2] ^= 1;
    assert.throws(
      () => verifyManifest(tampered, signatureBytes, keys),
      /La firma del manifiesto no es válida/,
    );

    rmSync(join(dir, 'UPRProxy-2.1.0.apk'));
    assert.throws(() => collectAndroidAssets(dir, '2.1.0', 70), /Falta el APK principal/);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('todas las claves públicas embebidas son Ed25519 válidas', () => {
  for (const [id, key] of Object.entries(ANDROID_PUBLIC_KEYS)) {
    assert.doesNotThrow(() => publicKeyFromBase64(key), `clave inválida: ${id}`);
  }
});

test('rechaza materiales de clave inválidos sin incluirlos en el error', () => {
  assert.throws(() => loadPrivateKey(''), /Falta UPDATE_SIGNING_KEY/);
  assert.throws(() => loadPrivateKey('no-es-pem'), /no es una clave privada PKCS#8 PEM/);
});
