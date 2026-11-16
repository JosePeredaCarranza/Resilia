import assert from 'node:assert/strict';
import test from 'node:test';
import { HttpClient } from '../src/services/http/client.ts';
import { json } from './helpers.ts';

test('Bearer actual, cookies omitidas y redirecciones rechazadas en cada petición', async () => {
  const calls: RequestInit[] = [];
  let token = 'primero';
  const client = new HttpClient('https://nodo.example/api/', () => token, async (url, init) => {
    assert.equal(String(url), 'https://nodo.example/api/v1/reports');
    calls.push(init!);
    return json({});
  });
  await client.json('/v1/reports', {}, value => value);
  token = 'segundo';
  await client.json('/v1/reports', {}, value => value);
  assert.equal(new Headers(calls[0]!.headers).get('Authorization'), 'Bearer primero');
  assert.equal(new Headers(calls[1]!.headers).get('Authorization'), 'Bearer segundo');
  assert.equal(calls[0]!.credentials, 'omit');
  assert.equal(calls[0]!.redirect, 'error');
  assert.equal(calls[0]!.cache, 'no-store');
});

test('sin sesión no hay solicitud; tampoco se envían tokens a otra URL o fuera del prefijo', async () => {
  let requests = 0;
  const client = new HttpClient('https://nodo.example/api', () => 'token', async () => { requests++; return json({}); });
  for (const path of ['https://otro.example', '//otro.example', '/\\otro.example', '/../v1/reports']) {
    await assert.rejects(client.json(path, {}, value => value), { code: 'configuration' });
  }
  const noSession = new HttpClient('https://nodo.example', () => null, async () => { requests++; return json({}); });
  await assert.rejects(noSession.json('/v1/reports', {}, value => value), { code: 'unauthenticated' });
  assert.equal(requests, 0);
});

test('rechaza URL configurada con credenciales, protocolo o consulta impropios', () => {
  for (const url of ['file:///nodo', 'https://usuario:clave@nodo.example', 'https://nodo.example?token=x', 'https://nodo.example#x']) {
    assert.throws(() => new HttpClient(url, () => null), { code: 'configuration' });
  }
});

test('HTTP 401, 403, 404, 422, 429 y 503 conservan causas distinguibles', async () => {
  for (const [status, code] of [[401, 'unauthenticated'], [403, 'forbidden'], [404, 'not_found'],
    [422, 'validation'], [429, 'rate_limit'], [503, 'server']] as const) {
    const client = new HttpClient('https://nodo.example', () => 'token', async () => json({ private: 'dato-no-expuesto' }, status));
    await assert.rejects(client.json('/v1/reports', {}, value => value), error => {
      assert.equal((error as { code: string }).code, code);
      assert.equal((error as { status: number }).status, status);
      assert.equal(String(error).includes('dato-no-expuesto'), false);
      return true;
    });
  }
});

test('JSON corrupto es respuesta inválida y una excepción fetch es conexión', async () => {
  const malformed = new HttpClient('https://nodo.example', () => 'token', async () => new Response('{corrupto'));
  await assert.rejects(malformed.json('/v1/reports', {}, value => value), { code: 'invalid_response' });
  const offline = new HttpClient('https://nodo.example', () => 'token', async () => { throw new TypeError(); });
  await assert.rejects(offline.json('/v1/reports', {}, value => value), { code: 'network' });
});

test('timeout y cancelación del consumidor conservan significados diferentes', async () => {
  const fetcher: typeof fetch = async (_, init) => new Promise((_, reject) => {
    init!.signal!.addEventListener('abort', () => reject(init!.signal!.reason), { once: true });
  });
  const client = new HttpClient('https://nodo.example', () => 'token', fetcher, 10);
  // El temporizador del test mantiene vivo Node mientras AbortSignal.timeout está pendiente.
  const keepAlive = setTimeout(() => {}, 1000);
  try { await assert.rejects(client.json('/v1/reports', {}, value => value), { code: 'timeout' }); }
  finally { clearTimeout(keepAlive); }
  const controller = new AbortController();
  const request = client.json('/v1/reports', { signal: controller.signal }, value => value);
  controller.abort();
  await assert.rejects(request, { name: 'AbortError' });
});
