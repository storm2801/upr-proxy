#!/usr/bin/env node
// Comprueba que la versión de la app coincide en Gradle, version.json,
// CHANGELOG y documentación de actualizaciones.

import { readFileSync } from 'node:fs';

function fail(message) {
  console.error(message);
  process.exit(1);
}

function need(text, fragment, file) {
  if (!text.includes(fragment)) fail(`Falta '${fragment}' en ${file}`);
}

const gradle = readFileSync('app/build.gradle', 'utf8');
const version = gradle.match(/versionName\s+"([^"]+)"/)?.[1];
const versionCode = gradle.match(/versionCode\s+(\d+)/)?.[1];
if (!version || !versionCode) fail('No se pudieron leer versionName/versionCode de app/build.gradle');

const versionJson = JSON.parse(readFileSync('version.json', 'utf8'));
if (versionJson.versionName !== version) {
  fail(`version.json versionName='${versionJson.versionName}', se esperaba '${version}'`);
}
if (Number(versionJson.versionCode) !== Number(versionCode)) {
  fail(`version.json versionCode='${versionJson.versionCode}', se esperaba '${versionCode}'`);
}
const expectedUrl = `https://github.com/storm2801/upr-proxy/releases/download/v${version}/UPRProxy-${version}.apk`;
if (versionJson.apkUrl !== expectedUrl) {
  fail(`version.json apkUrl='${versionJson.apkUrl}', se esperaba '${expectedUrl}'`);
}

const changelog = readFileSync('CHANGELOG.md', 'utf8');
need(changelog, `## [${version}]`, 'CHANGELOG.md');

const updates = readFileSync('docs/ACTUALIZACIONES.md', 'utf8');
need(updates, `**${version}**`, 'docs/ACTUALIZACIONES.md');

console.log(`Versión coherente: ${version} (versionCode ${versionCode})`);
