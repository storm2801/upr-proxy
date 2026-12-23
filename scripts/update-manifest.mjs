#!/usr/bin/env node
// Genera, firma y verifica el manifiesto de actualizaciones de UPR Proxy Android.
// Usa solo módulos integrados de Node; la clave privada se lee de UPDATE_SIGNING_KEY
// (PEM PKCS#8 Ed25519 o su base64) y nunca se imprime.

import { createHash, createPrivateKey, createPublicKey, sign, verify } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export const PRODUCT = 'upr-proxy-android';
export const SCHEMA = 1;
export const PRODUCT_TAG_PREFIX = 'v';

export const ANDROID_PUBLIC_KEYS = Object.freeze({
  'android-2026-01': '/9ujk5ZcUT+eQraAi+jHMwv/QHIVmUFqu5msS0PizJg=',
  'android-2027-01': 'bN1EhtS/J2VsUmsYUnL4rx2CdFT6SoBSHo1Y/pojG8Y=',
});

const VERSION_RE = /^[0-9]+\.[0-9]+\.[0-9]+(?:-[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?$/;
const NAME_RE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$/;
const SHA256_RE = /^[0-9a-f]{64}$/;
const PREFIX_RE = /^[0-9a-f]{8}$/;
const BASE64_64_RE = /^[A-Za-z0-9+/]{86}==$/;
const BASE64_32_RE = /^[A-Za-z0-9+/]{43}=$/;
const SPKI_ED25519_PREFIX = Buffer.from('302a300506032b6570032100', 'hex');

export const MAX_MANIFEST_BYTES = 64 * 1024;
export const MAX_SIGNATURE_BYTES = 4 * 1024;
export const MAX_NOTES_CHARS = 32 * 1024;
export const MAX_ASSET_SIZE = 512 * 1024 * 1024;
export const MAX_VERSION_CODE = 2_100_000_000;

export function sha256Hex(bytes) {
  return createHash('sha256').update(bytes).digest('hex');
}

export function sha256File(path) {
  return sha256Hex(readFileSync(path));
}

function assertVersion(version) {
  if (typeof version !== 'string' || version.length > 64 || !VERSION_RE.test(version)) {
    throw new Error(`Versión inválida: ${version}`);
  }
}

function assertVersionCode(versionCode) {
  if (!Number.isInteger(versionCode) || versionCode <= 0 || versionCode > MAX_VERSION_CODE) {
    throw new Error('versionCode debe ser un entero positivo válido');
  }
}

export function collectAndroidAssets(releaseDir, version, versionCode) {
  assertVersion(version);
  assertVersionCode(versionCode);
  const mainName = `UPRProxy-${version}.apk`;
  const mainPath = join(releaseDir, mainName);
  if (!existsSync(mainPath) || !statSync(mainPath).isFile()) {
    throw new Error(`Falta el APK principal: ${mainName}`);
  }
  let names = [];
  for (const entry of readdirSync(releaseDir)) {
    if (entry === mainName) continue;
    if (!entry.startsWith('UPRProxy-key') || !entry.endsWith('.apk')) continue;
    const prefix = entry.slice('UPRProxy-key'.length, -'.apk'.length);
    if (!PREFIX_RE.test(prefix)) continue;
    const path = join(releaseDir, entry);
    if (!statSync(path).isFile()) continue;
    names.push({ name: entry, prefix });
  }
  names.sort((a, b) => a.name.localeCompare(b.name));
  names = [{ name: mainName, prefix: null }, ...names];

  return names.map(({ name, prefix }) => {
    if (!NAME_RE.test(name) || name.includes('..') || !name.endsWith('.apk')) {
      throw new Error(`Nombre de APK inválido: ${name}`);
    }
    const path = join(releaseDir, name);
    const size = statSync(path).size;
    if (size < 1 || size > MAX_ASSET_SIZE) {
      throw new Error(`Tamaño de APK inválido: ${name}`);
    }
    const asset = {
      os: 'android',
      arch: 'universal',
      kind: 'apk',
      name,
      size,
      sha256: sha256File(path),
      version_code: versionCode,
    };
    if (prefix !== null) asset.signature_prefix = prefix;
    return asset;
  });
}

/** Prepara las notas: un prefijo `[MANDATORY]` fuerza mandatory y se elimina. */
export function prepareNotes(rawNotes, mandatory = false) {
  let notes = String(rawNotes ?? '');
  let forced = Boolean(mandatory);
  const marker = notes.match(/^\s*\[MANDATORY\]\s*/i);
  if (marker) {
    forced = true;
    notes = notes.slice(marker[0].length);
  }
  if (notes.length > MAX_NOTES_CHARS) {
    throw new Error('Las notas superan el máximo permitido');
  }
  return { notes, mandatory: forced };
}

export function buildManifestObject({ version, versionCode, notes, mandatory, publishedAt, assets }) {
  assertVersion(version);
  assertVersionCode(versionCode);
  if (!Array.isArray(assets) || assets.length === 0 || assets.length > 32) {
    throw new Error('Lista de artefactos inválida');
  }
  if (typeof mandatory !== 'boolean') throw new Error('mandatory debe ser booleano');
  const manifest = {
    schema: SCHEMA,
    product: PRODUCT,
    version,
    tag: `${PRODUCT_TAG_PREFIX}${version}`,
    channel: 'stable',
    published_at: publishedAt || new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'),
    mandatory,
    notes: String(notes ?? ''),
    assets,
  };
  validateManifestObject(manifest);
  return manifest;
}

export function serializeManifest(manifest) {
  return `${JSON.stringify(manifest, null, 2)}\n`;
}

export function loadPrivateKey(material) {
  const raw = String(material ?? '').trim();
  if (!raw) throw new Error('Falta UPDATE_SIGNING_KEY');
  let pem;
  if (raw.includes('-----BEGIN')) {
    pem = raw;
  } else {
    try {
      pem = Buffer.from(raw, 'base64').toString('utf8');
    } catch {
      throw new Error('UPDATE_SIGNING_KEY no es base64 válido');
    }
  }
  if (!pem.includes('-----BEGIN PRIVATE KEY-----') || !pem.includes('-----END PRIVATE KEY-----')) {
    throw new Error('UPDATE_SIGNING_KEY no es una clave privada PKCS#8 PEM');
  }
  let key;
  try {
    key = createPrivateKey({ key: pem, format: 'pem', type: 'pkcs8' });
  } catch {
    throw new Error('UPDATE_SIGNING_KEY no es una clave privada PKCS#8 Ed25519 válida');
  }
  if (key.asymmetricKeyType !== 'ed25519') {
    throw new Error('UPDATE_SIGNING_KEY no es una clave Ed25519');
  }
  return key;
}

export function publicKeyFromBase64(rawBase64) {
  if (typeof rawBase64 !== 'string' || !BASE64_32_RE.test(rawBase64)) {
    throw new Error('Clave pública inválida');
  }
  const raw = Buffer.from(rawBase64, 'base64');
  if (raw.length !== 32) throw new Error('Clave pública inválida');
  return createPublicKey({
    key: Buffer.concat([SPKI_ED25519_PREFIX, raw]),
    format: 'der',
    type: 'spki',
  });
}

export function signManifestBytes(manifestBytes, privateKey, keyId) {
  if (!Buffer.isBuffer(manifestBytes) || manifestBytes.length === 0 || manifestBytes.length > MAX_MANIFEST_BYTES) {
    throw new Error('Tamaño de manifiesto inválido');
  }
  const signature = sign(null, manifestBytes, privateKey);
  if (signature.length !== 64) throw new Error('No se pudo generar la firma Ed25519');
  const sigObject = {
    schema: SCHEMA,
    key_id: keyId,
    signature: signature.toString('base64'),
  };
  const sigBytes = Buffer.from(`${JSON.stringify(sigObject, null, 2)}\n`, 'utf8');
  if (sigBytes.length > MAX_SIGNATURE_BYTES) throw new Error('Firma demasiado grande');
  return sigBytes;
}

function exactKeys(object, required, optional = []) {
  if (object === null || typeof object !== 'object' || Array.isArray(object)) {
    throw new Error('Objeto JSON inválido');
  }
  const allowed = new Set([...required, ...optional]);
  for (const key of Object.keys(object)) {
    if (!allowed.has(key)) throw new Error(`Campo desconocido: ${key}`);
  }
  for (const key of required) {
    if (!(key in object)) throw new Error(`Falta el campo: ${key}`);
  }
}

function validateManifestObject(manifest) {
  exactKeys(
    manifest,
    ['schema', 'product', 'version', 'tag', 'channel', 'published_at', 'mandatory', 'notes', 'assets'],
  );
  if (manifest.schema !== SCHEMA) throw new Error('Esquema de manifiesto desconocido');
  if (manifest.product !== PRODUCT) throw new Error('Producto inesperado en el manifiesto');
  assertVersion(manifest.version);
  if (manifest.tag !== `${PRODUCT_TAG_PREFIX}${manifest.version}`) {
    throw new Error('La etiqueta no coincide con la versión');
  }
  if (manifest.channel !== 'stable') throw new Error('Canal inesperado en el manifiesto');
  if (typeof manifest.published_at !== 'string' || manifest.published_at.length === 0 || manifest.published_at.length > 64) {
    throw new Error('Fecha de publicación inválida');
  }
  if (typeof manifest.mandatory !== 'boolean') throw new Error('Campo mandatory inválido');
  if (typeof manifest.notes !== 'string' || manifest.notes.length > MAX_NOTES_CHARS) {
    throw new Error('Notas de la versión inválidas');
  }
  if (!Array.isArray(manifest.assets) || manifest.assets.length === 0 || manifest.assets.length > 32) {
    throw new Error('Lista de artefactos inválida');
  }
  const names = new Set();
  const prefixes = new Set();
  let versionCode = null;
  for (const asset of manifest.assets) {
    exactKeys(
      asset,
      ['os', 'arch', 'kind', 'name', 'size', 'sha256', 'version_code'],
      ['signature_prefix'],
    );
    if (asset.os !== 'android' || asset.arch !== 'universal' || asset.kind !== 'apk') {
      throw new Error('Artefacto de Android inválido');
    }
    if (typeof asset.name !== 'string' || !NAME_RE.test(asset.name) || asset.name.includes('..') || !asset.name.endsWith('.apk')) {
      throw new Error('Nombre de APK inválido');
    }
    if (names.has(asset.name)) throw new Error('Artefacto duplicado');
    names.add(asset.name);
    if (!Number.isInteger(asset.size) || asset.size < 1 || asset.size > MAX_ASSET_SIZE) {
      throw new Error('Tamaño de APK inválido');
    }
    if (typeof asset.sha256 !== 'string' || !SHA256_RE.test(asset.sha256)) {
      throw new Error('SHA-256 del APK inválido');
    }
    if (!Number.isInteger(asset.version_code) || asset.version_code < 1 || asset.version_code > MAX_VERSION_CODE) {
      throw new Error('versionCode inválido');
    }
    if (versionCode !== null && versionCode !== asset.version_code) {
      throw new Error('versionCode distinto entre APK');
    }
    versionCode = asset.version_code;
    const prefix = asset.signature_prefix ?? null;
    if (prefix !== null && (typeof prefix !== 'string' || !PREFIX_RE.test(prefix))) {
      throw new Error('Prefijo de firma inválido');
    }
    if (prefixes.has(prefix)) throw new Error('Artefacto duplicado');
    prefixes.add(prefix);
  }
}

export function verifyManifest(manifestBytes, signatureBytes, keys = ANDROID_PUBLIC_KEYS) {
  if (!Buffer.isBuffer(manifestBytes) || manifestBytes.length === 0 || manifestBytes.length > MAX_MANIFEST_BYTES) {
    throw new Error('Tamaño de manifiesto inválido');
  }
  if (!Buffer.isBuffer(signatureBytes) || signatureBytes.length === 0 || signatureBytes.length > MAX_SIGNATURE_BYTES) {
    throw new Error('Firma de manifiesto inválida');
  }
  let sigObject;
  try {
    sigObject = JSON.parse(signatureBytes.toString('utf8'));
  } catch {
    throw new Error('JSON de firma inválido');
  }
  exactKeys(sigObject, ['schema', 'key_id', 'signature']);
  if (sigObject.schema !== SCHEMA) throw new Error('Esquema de firma desconocido');
  if (typeof sigObject.key_id !== 'string' || !Object.hasOwn(keys, sigObject.key_id)) {
    throw new Error('Clave de firma desconocida');
  }
  if (typeof sigObject.signature !== 'string' || !BASE64_64_RE.test(sigObject.signature)) {
    throw new Error('Firma de manifiesto inválida');
  }
  const signature = Buffer.from(sigObject.signature, 'base64');
  if (signature.length !== 64) throw new Error('Firma de manifiesto inválida');
  const publicKey = publicKeyFromBase64(keys[sigObject.key_id]);
  if (!verify(null, manifestBytes, publicKey, signature)) {
    throw new Error('La firma del manifiesto no es válida');
  }
  let manifest;
  try {
    manifest = JSON.parse(manifestBytes.toString('utf8'));
  } catch {
    throw new Error('JSON de manifiesto inválido');
  }
  validateManifestObject(manifest);
  return manifest;
}

function parseArgs(argv) {
  const options = {};
  const flags = new Set();
  for (let index = 0; index < argv.length; index += 1) {
    const arg = argv[index];
    if (!arg.startsWith('--')) throw new Error(`Argumento inesperado: ${arg}`);
    const eq = arg.indexOf('=');
    if (eq > 0) {
      options[arg.slice(2, eq)] = arg.slice(eq + 1);
      continue;
    }
    const name = arg.slice(2);
    const next = argv[index + 1];
    if (next === undefined || next.startsWith('--')) {
      flags.add(name);
    } else {
      options[name] = next;
      index += 1;
    }
  }
  return { options, flags };
}

function readNotes(options) {
  if (options['notes-file']) {
    return readFileSync(options['notes-file'], 'utf8');
  }
  return options.notes ?? '';
}

function buildCommand(argv) {
  const { options, flags } = parseArgs(argv);
  const releaseDir = resolve(options['release-dir'] ?? '.');
  const outDir = resolve(options['out-dir'] ?? releaseDir);
  const version = options.version;
  if (!version) throw new Error('Falta --version');
  const versionCodeText = options['version-code'];
  if (!/^[0-9]+$/.test(versionCodeText ?? '')) throw new Error('Falta --version-code válido');
  const versionCode = Number(versionCodeText);
  const keyId = options['key-id'] ?? 'android-2026-01';
  if (!Object.hasOwn(ANDROID_PUBLIC_KEYS, keyId)) {
    throw new Error(`key-id sin clave pública embebida: ${keyId}`);
  }
  const { notes, mandatory } = prepareNotes(readNotes(options), flags.has('mandatory'));
  const assets = collectAndroidAssets(releaseDir, version, versionCode);
  const manifest = buildManifestObject({
    version,
    versionCode,
    notes,
    mandatory,
    publishedAt: options['published-at'],
    assets,
  });
  const manifestBytes = Buffer.from(serializeManifest(manifest), 'utf8');
  const privateKey = loadPrivateKey(process.env.UPDATE_SIGNING_KEY);
  const signatureBytes = signManifestBytes(manifestBytes, privateKey, keyId);
  verifyManifest(manifestBytes, signatureBytes);
  mkdirSync(outDir, { recursive: true });
  writeFileSync(join(outDir, 'manifest.json'), manifestBytes);
  writeFileSync(join(outDir, 'manifest.json.sig'), signatureBytes);
  console.log(
    `Manifiesto firmado: ${manifest.product} ${manifest.version} (versionCode ${versionCode}, ` +
      `${assets.length} APK, mandatory=${mandatory})`,
  );
}

function verifyCommand(argv) {
  const { options } = parseArgs(argv);
  const manifestPath = resolve(options.manifest ?? 'manifest.json');
  const sigPath = resolve(options.sig ?? 'manifest.json.sig');
  const manifest = verifyManifest(readFileSync(manifestPath), readFileSync(sigPath));
  console.log(`firma válida: producto ${manifest.product} · versión ${manifest.version} (${manifest.tag})`);
}

function main(argv) {
  const command = argv[0];
  if (command === 'build') {
    buildCommand(argv.slice(1));
  } else if (command === 'verify') {
    verifyCommand(argv.slice(1));
  } else {
    throw new Error('uso: update-manifest.mjs <build|verify> [opciones]');
  }
}

const isMain = process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  try {
    main(process.argv.slice(2));
  } catch (error) {
    console.error(`Error: ${error.message}`);
    process.exit(1);
  }
}
