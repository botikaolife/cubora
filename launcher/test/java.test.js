'use strict';

const assert = require('node:assert/strict');
const { test } = require('node:test');
const { useFetch } = require('../src/main/core/net');
const { findDownload } = require('../src/main/core/java');

test('Java comes from Azul when Adoptium does not answer', async () => {
  useFetch(async (url) => {
    if (url.includes('adoptium')) return new Response('offline', { status: 403 });
    if (url.endsWith('/abc')) return Response.json({ name: 'zulu.zip', download_url: 'https://cdn.azul.com/zulu.zip', sha256_hash: 'a'.repeat(64), size: 5 });
    return Response.json([{ package_uuid: 'abc' }]);
  });
  assert.deepEqual(await findDownload(21), { url: 'https://cdn.azul.com/zulu.zip', sha256: 'a'.repeat(64), name: 'zulu.zip', size: 5 });
  useFetch((...args) => fetch(...args));
});
