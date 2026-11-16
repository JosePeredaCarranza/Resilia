import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { createServices } from '../../src/services/create-services.ts';
import { canReadReports } from '../../src/services/auth/models.ts';
import { MemoryStorage } from '../helpers.ts';
import { startBackend } from './node-backend.ts';

let backend: Awaited<ReturnType<typeof startBackend>>;
before(async () => { backend = await startBackend(); });
after(async () => { await backend?.stop(); });

function services(storage = new MemoryStorage()) {
  return createServices({ baseUrl: backend.baseUrl, storage });
}

test('login, restauración, cuenta y revocación contra FastAPI real por HTTP', async () => {
  const storage = new MemoryStorage();
  const client = services(storage);
  const session = await client.auth.login('operador-prueba', 'clave-de-prueba-integracion');
  assert.equal(session.expires_in, null);
  assert.equal(canReadReports(session.user), true);
  const restored = services(storage);
  assert.deepEqual(restored.auth.restore(), session);
  assert.deepEqual(await restored.auth.refreshAccount(), session);
  restored.auth.logout();
  assert.equal(restored.auth.restore(), null);
  assert.equal(await restored.auth.flushPendingRevocations(), true);
  const old = await fetch(backend.baseUrl + '/v1/auth/me', { headers: { Authorization: `Bearer ${session.access_token}` } });
  assert.equal(old.status, 401);
});

test('consultas J2 reales tras ingesta: un mensaje, dos recepciones y resumen filtrado', async () => {
  const client = services();
  const session = await client.auth.login('operador-prueba', 'clave-de-prueba-integracion');
  const origin = 'prueba-' + crypto.randomUUID();
  const message = {
    protocol_version: 1, id: crypto.randomUUID(), origin_id: origin, type: 'SOS', priority: 'P1',
    created_at: new Date(Date.now() - 60_000).toISOString().replace(/\.\d{3}Z$/, 'Z'),
    expires_at: new Date(Date.now() + 3_600_000).toISOString().replace(/\.\d{3}Z$/, 'Z'),
    max_hops: 8, payload: { description: 'SOS ficticio de integración web: ubicación opcional' }, signature: null,
  };
  for (const hopCount of [1, 2]) {
    const result = await fetch(backend.baseUrl + '/v1/messages/batch', {
      method: 'POST', headers: { Authorization: `Bearer ${session.access_token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ protocol_version: 1, batch_id: crypto.randomUUID(), sender_id: 'web-prueba',
        messages: [{ message, transit: { hop_count: hopCount } }] }),
    });
    assert.equal(result.status, 200);
  }
  const page = await client.reports.list({ origin_id: origin, type: 'SOS', limit: 1 });
  assert.equal(page.items.length, 1);
  assert.equal(page.next_cursor, null);
  assert.deepEqual(page.items[0]!.message, message);
  const detail = await client.reports.detail(message.id);
  assert.equal(detail.reception_count, 2);
  assert.equal(detail.min_hop_count, 1);
  assert.equal(detail.authenticity, 'UNVERIFIED');
  const summary = await client.reports.summary({ origin_id: origin });
  assert.equal(summary.total_reports, 1);
  assert.equal(summary.total_receptions, 2);
  const first = await client.reports.receptions(message.id, { limit: 1 });
  assert.ok(first.next_cursor);
  const second = await client.reports.receptions(message.id, { limit: 1, cursor: first.next_cursor });
  assert.equal(second.next_cursor, null);
  assert.notEqual(first.items[0]!.receipt_id, second.items[0]!.receipt_id);
  await assert.rejects(client.reports.detail(crypto.randomUUID()), { code: 'not_found', status: 404 });
  await assert.rejects(client.reports.list({ limit: 101 }), { code: 'validation', status: 422 });
});

test('el servidor decide permisos: cuenta universitaria recibe 403 conservando su sesión', async () => {
  const client = services();
  const session = await client.auth.login('miembro-prueba', 'clave-de-prueba-integracion');
  assert.equal(canReadReports(session.user), false);
  await assert.rejects(client.reports.list(), { code: 'forbidden', status: 403 });
  assert.deepEqual(client.auth.restore(), session);
  await assert.rejects(client.auth.login('miembro-prueba', 'clave-incorrecta'), { code: 'credentials', status: 401 });
});

test('cierre offline y posterior revocación usando la sesión persistida', async () => {
  const storage = new MemoryStorage();
  const session = await services(storage).auth.login('operador-prueba', 'clave-de-prueba-integracion');
  const offline = createServices({ baseUrl: backend.baseUrl, storage, fetcher: async () => { throw new TypeError(); } });
  assert.deepEqual(offline.auth.restore(), session);
  await assert.rejects(offline.reports.list(), { code: 'network' });
  offline.auth.logout();
  assert.equal(offline.auth.restore(), null);
  assert.equal(await offline.auth.flushPendingRevocations(), false);
  const online = services(storage);
  assert.equal(await online.auth.flushPendingRevocations(), true);
  const response = await fetch(backend.baseUrl + '/v1/auth/me', { headers: { Authorization: `Bearer ${session.access_token}` } });
  assert.equal(response.status, 401);
});

test('preflight permite Bearer desde el origen web configurado', async () => {
  const response = await fetch(backend.baseUrl + '/v1/reports', { method: 'OPTIONS', headers: {
    Origin: 'http://localhost:3000', 'Access-Control-Request-Method': 'GET',
    'Access-Control-Request-Headers': 'authorization',
  } });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('Access-Control-Allow-Origin'), 'http://localhost:3000');
});
