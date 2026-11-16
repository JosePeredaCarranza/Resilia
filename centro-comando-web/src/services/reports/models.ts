import type { MessageType, Priority, ResiliaPacket } from '../../types/resilia.ts';

export interface ReportFilters {
  type?: MessageType;
  priority?: Priority;
  origin_id?: string;
  created_from?: string;
  created_to?: string;
}
export interface PageQuery { limit?: number; cursor?: string }
export interface Page<T> { items: T[]; next_cursor: string | null }
export type ReportMessage = Omit<ResiliaPacket['message'], 'payload'> & { payload: Record<string, unknown> };

export interface ReportItem {
  message: ReportMessage;
  authenticity: string;
  ack_node: boolean;
  reception_count: number;
  first_received_at: string | null;
  last_received_at: string | null;
  min_hop_count: number | null;
}
export interface ReceptionItem {
  receipt_id: string;
  message_id: string;
  batch_id: string;
  sender_id: string;
  hop_count: number;
  accepted_at: string;
  ack_scope: 'ACK_NODE';
}
export interface ReportSummary {
  total_reports: number;
  total_receptions: number;
  by_type: Record<MessageType, number>;
  by_priority: Record<Priority, number>;
  by_authenticity: Record<string, number>;
}
