import { spawn } from 'node:child_process';
import { mkdtemp, readFile, realpath, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { basename, dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { setTimeout as delay } from 'node:timers/promises';

export async function startBackend() {
  const temporaryRoot = await realpath(tmpdir());
  const directory = await mkdtemp(join(temporaryRoot, 'resilia-web-test-'));
  const here = dirname(fileURLToPath(import.meta.url));
  const readyFile = join(directory, 'ready.json');
  const python = process.env.RESILIA_PYTHON || 'python';
  const nodePath = resolve(process.env.RESILIA_NODE_PATH || join(here, '../../../nodo-unmsm'));
  const child = spawn(python, [join(here, 'node_fixture.py'), '--node-path', nodePath, '--ready-file', readyFile], {
    windowsHide: true,
    env: { ...process.env, PYTHONDONTWRITEBYTECODE: '1', RESILIA_DATABASE_URL: `sqlite:///${join(directory, 'node.db').replaceAll('\\', '/')}`,
      RESILIA_CORS_ORIGINS: 'http://localhost:3000' },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  let output = '';
  let spawnError: Error | undefined;
  child.stdout.on('data', chunk => { output = (output + String(chunk)).slice(-3000); });
  child.stderr.on('data', chunk => { output = (output + String(chunk)).slice(-3000); });
  child.on('error', error => { spawnError = error; });

  async function stop() {
    if (child.pid && child.exitCode === null) {
      if (process.platform === 'win32') {
        await new Promise<void>(done => {
          const killer = spawn('taskkill', ['/PID', String(child.pid), '/T', '/F'], { windowsHide: true, stdio: 'ignore' });
          killer.on('exit', () => done());
          killer.on('error', () => { child.kill(); done(); });
        });
      } else { child.kill(); }
      for (let attempt = 0; attempt < 30 && child.exitCode === null && child.signalCode === null; attempt++) await delay(50);
    }
    const actual = await realpath(directory);
    if (dirname(actual) !== temporaryRoot || !basename(actual).startsWith('resilia-web-test-')) {
      throw new Error('La limpieza debe limitarse al directorio temporal creado para esta prueba');
    }
    await rm(actual, { recursive: true, force: true });
  }

  try {
    const deadline = Date.now() + 30_000;
    while (Date.now() < deadline) {
      if (spawnError || child.exitCode !== null) throw new Error(`No se pudo iniciar el nodo de pruebas: ${spawnError?.message ?? output}`);
      try {
        const ready = JSON.parse(await readFile(readyFile, 'utf8')) as { baseUrl: string };
        const health = await fetch(ready.baseUrl + '/salud', { signal: AbortSignal.timeout(1000) });
        if (health.ok) return { baseUrl: ready.baseUrl, stop };
      } catch { /* Esperar únicamente a este proceso temporal. */ }
      await delay(100);
    }
    throw new Error(`El nodo de pruebas no inició a tiempo: ${output}`);
  } catch (error) { await stop(); throw error; }
}
