// tests/merge-reports.test.ts
import assert from 'node:assert/strict';
import test from 'node:test';
import { isUtc } from '../src/services/http/validation.ts';
import {
  describeAuthenticity,
  extractReportLocation,
  formatUtcSeconds,
  mergeReportPages,
  resolveSelectedReport,
} from '../src/services/reports/merge-reports.ts';
import { report } from './helpers.ts';

test('ROM-01: actualiza metadatos de un UUID existente sin duplicar ni mutar el mensaje original', () => {
  const inicial = report();
  inicial.authenticity = 'UNVERIFIED';
  inicial.reception_count = 1;
  inicial.min_hop_count = 3;

  const actualizado = report();
  actualizado.authenticity = 'VERIFIED';
  actualizado.reception_count = 4;
  actualizado.min_hop_count = 1;
  actualizado.last_received_at = '2026-11-16T10:15:00Z';

  const result = mergeReportPages([inicial], [actualizado]);

  assert.equal(result.conflicts.length, 0);
  assert.equal(result.items.length, 1);
  assert.equal(result.items[0]!.authenticity, 'VERIFIED');
  assert.equal(result.items[0]!.reception_count, 4);
  assert.equal(result.items[0]!.min_hop_count, 1);
  assert.equal(result.items[0]!.last_received_at, '2026-11-16T10:15:00Z');
  assert.strictEqual(result.items[0]!.message, inicial.message);

  const selected = resolveSelectedReport(result.items, inicial.message.id);
  assert.equal(selected?.reception_count, 4);
  assert.equal(selected?.authenticity, 'VERIFIED');
});

test('ROM-02: deduplica copias del mismo UUID que llegan dentro de la misma página', () => {
  const copia1 = report();
  copia1.reception_count = 1;
  const copia2 = report();
  copia2.reception_count = 2;
  copia2.last_received_at = '2026-11-16T10:05:00Z';

  const otro = report();
  otro.message.id = '00000000-0000-4000-8000-000000000099';

  const result = mergeReportPages([], [copia1, copia2, otro]);

  assert.equal(result.conflicts.length, 0);
  assert.equal(result.items.length, 2);
  assert.equal(result.items[0]!.reception_count, 2);
  assert.equal(result.items[1]!.message.id, otro.message.id);
});

test('ROM-01/ROM-02: detecta conflicto si el mismo UUID llega con contenido inmutable distinto', () => {
  const original = report();
  const alterado = report();
  alterado.message.payload = { description: 'Contenido alterado con el mismo UUID' };

  const result = mergeReportPages([original], [alterado]);

  assert.equal(result.items.length, 1);
  assert.deepEqual(result.items[0]!.message.payload, original.message.payload);
  assert.deepEqual(result.conflicts, [
    { id: original.message.id, reason: 'IMMUTABLE_CONTENT_CONFLICT' },
  ]);
});

test('ROM-03: una firma presente con UNVERIFIED_KEY o UNVERIFIED nunca se marca como verificada', () => {
  const unverifiedKey = describeAuthenticity('UNVERIFIED_KEY', true);
  assert.equal(unverifiedKey.isVerified, false);
  assert.equal(unverifiedKey.tone, 'warning');

  const unverifiedSigned = describeAuthenticity('UNVERIFIED', true);
  assert.equal(unverifiedSigned.isVerified, false);

  const verified = describeAuthenticity('VERIFIED', true);
  assert.equal(verified.isVerified, true);
  assert.equal(verified.tone, 'verified');
});

test('ROM-06: preserva ausencia de precisión y no inventa coordenadas cuando falta GPS', () => {
  assert.equal(extractReportLocation({ description: 'Sin GPS' }), null);

  const sinPrecision = extractReportLocation({
    location: { lat: -12.0553, lon: -77.0805 },
  });
  assert.deepEqual(sinPrecision, { lat: -12.0553, lon: -77.0805, accuracy_m: null });

  const conPrecision = extractReportLocation({
    location: { lat: -12.0553, lon: -77.0805, accuracy_m: 12 },
  });
  assert.deepEqual(conPrecision, { lat: -12.0553, lon: -77.0805, accuracy_m: 12 });
});

test('ROM-05: las fechas generadas cumplen UTC en segundos sin milisegundos', () => {
  const formatted = formatUtcSeconds(new Date('2026-11-21T17:30:45.987Z'));
  assert.equal(formatted, '2026-11-21T17:30:45Z');
  assert.equal(isUtc(formatted), true);
});