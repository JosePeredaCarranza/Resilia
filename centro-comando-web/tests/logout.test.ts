import assert from 'node:assert/strict';
import test from 'node:test';
import { createServices } from '../src/services/create-services.ts';
import { MemoryStorage, deferred, json, session } from './helpers.ts';

const baseUrl = 'http://localhost:8000';

test('cierre local inmediato offline, cola persistente y reintento idempotente', async () => {
  const storage = new MemoryStorage();
  const services = createServices({ baseUrl, storage, fetcher: async input => {
    if (String(input).endsWith('/login')) return json(session());
    throw new TypeError('Offline');
  } });
  await services.auth.login('operador', 'clave');
  services.auth.logout();
  assert.equal(services.auth.restore(), null);
  assert.equal(await services.auth.flushPendingRevocations(), false);
  const tokens: string[] = [];
  const restarted = createServices({ baseUrl, storage, fetcher: async (_, init) => {
    tokens.push(new Headers(init!.headers).get('Authorization')!);
    return new Response(null, { status: 204 });
  } });
  assert.equal(restarted.auth.restore(), null);
  assert.equal(await restarted.auth.flushPendingRevocations(), true);
  assert.deepEqual(tokens, ['Bearer token-de-prueba']);
  assert.equal(await restarted.auth.flushPendingRevocations(), true);
  assert.equal(tokens.length, 1);
  assert.equal([...storage.entries.values()].join().includes('token-de-prueba'), false);
});

test('401 y 503 no se confunden con confirmación de una revocación', async () => {
  for (const status of [401, 503]) {
    const storage = new MemoryStorage();
    const services = createServices({ baseUrl, storage, fetcher: async input => String(input).endsWith('/login')
      ? json(session()) : json({}, status) });
    await services.auth.login('operador', 'clave');
    services.auth.logout();
    assert.equal(await services.auth.flushPendingRevocations(), false);
    assert.equal([...storage.entries.values()].join().includes('token-de-prueba'), true);
  }
});

test('un reintento en curso no borra una nueva sesión ni su token', async () => {
  const revoke = deferred<Response>();
  let token = 'primero';
  const auth = createServices({ baseUrl, storage: new MemoryStorage(), fetcher: async input =>
    String(input).endsWith('/login') ? json(session(token)) : revoke.promise }).auth;
  await auth.login('operador', 'clave');
  auth.logout();
  const flush = auth.flushPendingRevocations();
  assert.strictEqual(flush, auth.flushPendingRevocations());
  token = 'segundo';
  await auth.login('operador', 'clave');
  revoke.resolve(new Response(null, { status: 204 }));
  assert.equal(await flush, true);
  assert.equal(auth.restore()?.access_token, 'segundo');
});

test('si falla guardar el cierre, se informa y se mantiene la sesión anterior', async () => {
  const storage = new MemoryStorage();
  const auth = createServices({ baseUrl, storage, fetcher: async () => json(session()) }).auth;
  await auth.login('operador', 'clave');
  storage.failWrite = true;
  assert.throws(() => auth.logout(), { code: 'storage' });
  assert.deepEqual(auth.restore(), session());
});
