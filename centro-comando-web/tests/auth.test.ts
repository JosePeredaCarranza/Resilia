import assert from 'node:assert/strict';
import test from 'node:test';
import { createServices } from '../src/services/create-services.ts';
import { canReadReports } from '../src/services/auth/models.ts';
import { MemoryStorage, deferred, json, session } from './helpers.ts';

const baseUrl = 'http://localhost:8000';

test('login guarda solo los datos de sesión y restaura offline al recrear servicios', async () => {
  const storage = new MemoryStorage();
  const calls: RequestInit[] = [];
  const services = createServices({ baseUrl, storage, fetcher: async (_, init) => {
    calls.push(init!);
    return json({ ...session(), password: 'no-guardar', user: { ...session().user, extra: 'no-guardar' } });
  } });
  assert.equal(services.auth.restore(), null);
  await services.auth.login(' operador ', 'clave-de-prueba');
  assert.equal(calls.length, 1);
  assert.equal(new Headers(calls[0]!.headers).has('Authorization'), false);
  assert.deepEqual(JSON.parse(String(calls[0]!.body)), { username: 'operador', password: 'clave-de-prueba' });
  const saved = [...storage.entries.values()].join();
  assert.equal(saved.includes('clave-de-prueba'), false);
  assert.equal(saved.includes('no-guardar'), false);
  const restarted = createServices({ baseUrl, storage, fetcher: async () => { throw new Error('No debe usar red'); } });
  assert.deepEqual(restarted.auth.restore(), session());
});

test('un cambio de nodo no reutiliza el token y una barra final conserva la misma sesión', async () => {
  const storage = new MemoryStorage();
  await createServices({ baseUrl, storage, fetcher: async () => json(session()) }).auth.login('operador', 'clave');
  assert.equal(createServices({ baseUrl: 'http://otro-nodo:8000', storage }).auth.restore(), null);
  assert.deepEqual(createServices({ baseUrl: baseUrl + '/', storage }).auth.restore(), session());
});

test('errores de login no sustituyen una sesión guardada y 401 se distingue de falta de red', async () => {
  const storage = new MemoryStorage();
  const good = createServices({ baseUrl, storage, fetcher: async () => json(session()) });
  await good.auth.login('operador', 'clave');
  for (const [status, code] of [[401, 'credentials'], [403, 'forbidden'], [429, 'rate_limit'], [503, 'server']] as const) {
    const next = createServices({ baseUrl, storage, fetcher: async () => json({}, status) });
    await assert.rejects(next.auth.login('operador', 'otra-clave'), { code, status });
    assert.deepEqual(next.auth.restore(), session());
  }
  const offline = createServices({ baseUrl, storage, fetcher: async () => { throw new TypeError('Offline'); } });
  await assert.rejects(offline.auth.login('operador', 'clave'), { code: 'network' });
  assert.deepEqual(offline.auth.restore(), session());
});

test('rechaza respuestas de login vacías, tokens inválidos y sesiones incompletas', async () => {
  for (const body of [{}, { ...session(), expires_in: -1 }, { ...session(), access_token: 'token\ninválido' },
    { ...session(), user: { ...session().user, id: 'no-uuid' } }]) {
    const auth = createServices({ baseUrl, storage: new MemoryStorage(), fetcher: async () => json(body) }).auth;
    await assert.rejects(auth.login('operador', 'clave'), { code: 'invalid_response' });
    assert.equal(auth.restore(), null);
  }
});

test('consulta de cuenta actualiza datos reales y el fallo de red no borra la sesión', async () => {
  const storage = new MemoryStorage();
  const services = createServices({ baseUrl, storage, fetcher: async input => String(input).endsWith('/login')
    ? json(session()) : json({ ...session().user, username: 'nombre-actual', role: 'UNIVERSITY_USER' }) });
  await services.auth.login('operador', 'clave');
  const updated = await services.auth.refreshAccount();
  assert.equal(updated.user.username, 'nombre-actual');
  assert.equal(canReadReports(updated.user), false);
  const offline = createServices({ baseUrl, storage, fetcher: async () => { throw new TypeError(); } });
  await assert.rejects(offline.auth.refreshAccount(), { code: 'network' });
  assert.deepEqual(offline.auth.restore(), updated);
});

test('no acepta un login cuya sesión no pudo persistirse', async () => {
  const storage = new MemoryStorage();
  storage.failWrite = true;
  const auth = createServices({ baseUrl, storage, fetcher: async input => String(input).endsWith('/login')
    ? json(session()) : new Response(null, { status: 204 }) }).auth;
  await assert.rejects(auth.login('operador', 'clave'), { code: 'storage' });
  assert.equal(auth.restore(), null);
});

test('almacenamiento corrupto o bloqueado informa el error y conserva el contenido', async () => {
  const storage = new MemoryStorage();
  await createServices({ baseUrl, storage, fetcher: async () => json(session()) }).auth.login('operador', 'clave');
  const key = [...storage.entries.keys()][0]!;
  storage.entries.set(key, '{corrupto');
  const auth = createServices({ baseUrl, storage }).auth;
  assert.throws(() => auth.restore(), { code: 'storage' });
  assert.equal(storage.entries.get(key), '{corrupto');
  storage.failRead = true;
  assert.throws(() => auth.restore(), { code: 'storage' });
});

test('el cierre durante un login impide que su respuesta vuelva a abrir la sesión', async () => {
  const response = deferred<Response>();
  const storage = new MemoryStorage();
  const auth = createServices({ baseUrl, storage, fetcher: async input => String(input).endsWith('/login')
    ? response.promise : new Response(null, { status: 204 }) }).auth;
  const login = auth.login('operador', 'clave');
  const rejected = assert.rejects(login, { name: 'AbortError' });
  await assert.rejects(auth.login('operador', 'clave'), { code: 'busy' });
  auth.logout();
  response.resolve(json(session()));
  await rejected;
  await auth.flushPendingRevocations();
  assert.equal(auth.restore(), null);
});

test('una respuesta de cuenta antigua no sobrescribe un login posterior', async () => {
  const response = deferred<Response>();
  let nextToken = 'primero';
  const services = createServices({ baseUrl, storage: new MemoryStorage(), fetcher: async input => {
    if (String(input).endsWith('/login')) return json(session(nextToken));
    if (String(input).endsWith('/me')) return response.promise;
    return new Response(null, { status: 204 });
  } });
  await services.auth.login('operador', 'clave');
  const refresh = services.auth.refreshAccount();
  const rejected = assert.rejects(refresh, { name: 'AbortError' });
  nextToken = 'segundo';
  await services.auth.login('operador', 'clave');
  response.resolve(json(session().user));
  await rejected;
  assert.equal(services.auth.restore()?.access_token, 'segundo');
});
