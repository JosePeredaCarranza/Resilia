import assert from 'node:assert/strict';
import test from 'node:test';
import { createServices } from '../src/services/create-services.ts';
import { MemoryStorage, json, report, session, summary } from './helpers.ts';

test('las cuatro consultas usan Bearer y conservan los DTO administrativos de J2', async () => {
  const calls: URL[] = [];
  const item = report();
  const services = createServices({ baseUrl: 'http://localhost:8000', storage: new MemoryStorage(), fetcher: async (input, init) => {
    const url = new URL(String(input));
    if (url.pathname.endsWith('/login')) return json(session());
    assert.equal(new Headers(init!.headers).get('Authorization'), 'Bearer token-de-prueba');
    calls.push(url);
    if (url.pathname.endsWith('/summary')) return json(summary());
    if (url.pathname.endsWith('/receptions')) return json({ items: [], next_cursor: null });
    if (url.pathname.endsWith(item.message.id)) return json(item);
    return json({ items: [item], next_cursor: 'cursor-opaco' });
  } });
  await services.auth.login('operador', 'clave');
  const page = await services.reports.list({ type: 'SOS', priority: 'P1', origin_id: 'á & b', cursor: 'cursor/+?', limit: 20 });
  assert.deepEqual(page, { items: [item], next_cursor: 'cursor-opaco' });
  assert.deepEqual(await services.reports.summary({ type: 'SOS' }), summary());
  assert.deepEqual(await services.reports.detail(item.message.id), item);
  assert.deepEqual(await services.reports.receptions(item.message.id), { items: [], next_cursor: null });
  assert.equal(calls[0]!.searchParams.get('origin_id'), 'á & b');
  assert.equal(calls[0]!.searchParams.get('cursor'), 'cursor/+?');
  assert.equal(calls[0]!.searchParams.get('limit'), '20');
  assert.equal(calls[1]!.searchParams.get('type'), 'SOS');
  assert.equal('attention_status' in page.items[0]!, false);
  assert.equal('ack_central' in page.items[0]!, false);
});

test('un 401 de consulta no elimina la sesión local y un 403 conserva su causa', async () => {
  const storage = new MemoryStorage();
  const good = createServices({ baseUrl: 'http://localhost:8000', storage, fetcher: async () => json(session()) });
  await good.auth.login('operador', 'clave');
  for (const [status, code] of [[401, 'unauthenticated'], [403, 'forbidden']] as const) {
    const services = createServices({ baseUrl: 'http://localhost:8000', storage, fetcher: async () => json({}, status) });
    await assert.rejects(services.reports.list(), { code, status });
    assert.deepEqual(services.auth.restore(), session());
  }
});

test('rechaza páginas y mensajes incompletos sin fabricar datos de ubicación o acuses', async () => {
  const item = report();
  for (const value of [{ items: [] }, { items: [null], next_cursor: null },
    { items: [{ ...item, message: { ...item.message, payload: null } }], next_cursor: null },
    { items: [{ ...item, ack_node: false }], next_cursor: null },
    { items: [{ ...item, first_received_at: '2026-02-30T00:00:00Z' }], next_cursor: null }]) {
    const services = createServices({ baseUrl: 'http://localhost:8000', storage: new MemoryStorage(), fetcher: async input =>
      String(input).endsWith('/login') ? json(session()) : json(value) });
    await services.auth.login('operador', 'clave');
    await assert.rejects(services.reports.list(), { code: 'invalid_response' });
  }
});

test('valida resumen y recepciones; una clave desconocida sigue sin verificarse', async () => {
  let body: unknown = { ...summary(), by_type: {} };
  const services = createServices({ baseUrl: 'http://localhost:8000', storage: new MemoryStorage(), fetcher: async input =>
    String(input).endsWith('/login') ? json(session()) : json(body) });
  await services.auth.login('operador', 'clave');
  await assert.rejects(services.reports.summary(), { code: 'invalid_response' });
  body = { items: [{ receipt_id: 'inválido' }], next_cursor: null };
  await assert.rejects(services.reports.receptions(report().message.id), { code: 'invalid_response' });
  await assert.rejects(services.reports.detail('../../otro-recurso'), { code: 'validation' });
  const item = report();
  item.authenticity = 'UNVERIFIED_KEY';
  item.message.signature = { algorithm: 'Ed25519', key_id: 'desconocida', value: 'firma-de-prueba' };
  body = item;
  assert.equal((await services.reports.detail(item.message.id)).authenticity, 'UNVERIFIED_KEY');
});
