import { MESSAGE_TYPES, MESSAGE_PRIORITIES } from '../../types/resilia.ts';
import { invalidResponse } from '../http/errors.ts';
import { isCount, isRecord, isText, isUtc, isUuid } from '../http/validation.ts';
import type { Page, ReceptionItem, ReportItem, ReportMessage, ReportSummary } from './models.ts';

const TYPES: readonly string[] = MESSAGE_TYPES;
const PRIORITIES: readonly string[] = MESSAGE_PRIORITIES;

function parseMessage(value: unknown): ReportMessage {
  if (!isRecord(value) || value.protocol_version !== 1 || !isUuid(value.id) || !isText(value.origin_id)
    || !TYPES.includes(String(value.type)) || !PRIORITIES.includes(String(value.priority))
    || !isUtc(value.created_at) || !isUtc(value.expires_at) || value.expires_at <= value.created_at
    || !isCount(value.max_hops) || value.max_hops < 1 || value.max_hops > 64 || !isRecord(value.payload)) invalidResponse();
  const signature = value.signature;
  if (signature !== null && (!isRecord(signature) || signature.algorithm !== 'Ed25519'
    || !isText(signature.key_id) || !isText(signature.value))) invalidResponse();
  return value as unknown as ReportMessage;
}

export function parseReport(value: unknown): ReportItem {
  if (!isRecord(value) || !isText(value.authenticity) || typeof value.ack_node !== 'boolean'
    || !isCount(value.reception_count) || value.ack_node !== (value.reception_count > 0)) invalidResponse();
  if (value.reception_count === 0) {
    if (value.first_received_at !== null || value.last_received_at !== null || value.min_hop_count !== null) invalidResponse();
  } else if (!isUtc(value.first_received_at) || !isUtc(value.last_received_at)
    || value.first_received_at > value.last_received_at || !isCount(value.min_hop_count) || value.min_hop_count > 64) invalidResponse();
  return { ...value, message: parseMessage(value.message) } as unknown as ReportItem;
}

export function parseReception(value: unknown): ReceptionItem {
  if (!isRecord(value) || !isUuid(value.receipt_id) || !isUuid(value.message_id) || !isUuid(value.batch_id)
    || !isText(value.sender_id) || !isCount(value.hop_count) || value.hop_count > 64
    || !isUtc(value.accepted_at) || value.ack_scope !== 'ACK_NODE') invalidResponse();
  return value as unknown as ReceptionItem;
}

export function parsePage<T>(value: unknown, parseItem: (item: unknown) => T): Page<T> {
  if (!isRecord(value) || !Array.isArray(value.items)
    || !(value.next_cursor === null || isText(value.next_cursor))) invalidResponse();
  return { items: value.items.map(parseItem), next_cursor: value.next_cursor };
}

function counts(value: unknown, keys: readonly string[] = []): Record<string, number> {
  if (!isRecord(value) || !Object.values(value).every(isCount) || !keys.every(key => isCount(value[key]))) invalidResponse();
  return value as Record<string, number>;
}

export function parseSummary(value: unknown): ReportSummary {
  if (!isRecord(value) || !isCount(value.total_reports) || !isCount(value.total_receptions)) invalidResponse();
  return {
    total_reports: value.total_reports, total_receptions: value.total_receptions,
    by_type: counts(value.by_type, TYPES) as ReportSummary['by_type'],
    by_priority: counts(value.by_priority, PRIORITIES) as ReportSummary['by_priority'],
    by_authenticity: counts(value.by_authenticity),
  };
}
