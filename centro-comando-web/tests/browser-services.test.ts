import assert from 'node:assert/strict';
import test from 'node:test';
import { createBrowserServices } from '../src/services/browser-services.ts';
import { MemoryStorage } from './helpers.ts';

test('registro explícito de reintentos al iniciar y recuperar conexión, con limpieza del listener', async t => {
  const previous = Object.getOwnPropertyDescriptor(globalThis, 'window');
  const browser = Object.assign(new EventTarget(), { localStorage: new MemoryStorage() });
  Object.defineProperty(globalThis, 'window', { value: browser, configurable: true });
  t.after(() => {
    if (previous) Object.defineProperty(globalThis, 'window', previous);
    else Reflect.deleteProperty(globalThis, 'window');
  });
  const services = createBrowserServices('http://localhost:8000');
  let retries = 0;
  t.mock.method(services.auth, 'flushPendingRevocations', async () => { retries++; return true; });
  const stop = services.startRevocationRetries();
  assert.equal(retries, 1);
  browser.dispatchEvent(new Event('online'));
  assert.equal(retries, 2);
  stop();
  browser.dispatchEvent(new Event('online'));
  assert.equal(retries, 2);
});

test('navegador con almacenamiento bloqueado devuelve un error identificable', t => {
  const previous = Object.getOwnPropertyDescriptor(globalThis, 'window');
  const browser = Object.defineProperty({}, 'localStorage', { get() { throw new Error('Bloqueado'); } });
  Object.defineProperty(globalThis, 'window', { value: browser, configurable: true });
  t.after(() => {
    if (previous) Object.defineProperty(globalThis, 'window', previous);
    else Reflect.deleteProperty(globalThis, 'window');
  });
  assert.throws(() => createBrowserServices('http://localhost:8000'), { code: 'storage' });
});
