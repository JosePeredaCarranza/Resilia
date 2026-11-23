// src/types/resilia.ts

export const MESSAGE_TYPES = [
  'SOS', 'INCIDENT', 'NOTICE', 'REPORT_CONFIRMATION', 'DELIVERY_RECEIPT', 'CHECK_IN',
] as const;
export type MessageType = (typeof MESSAGE_TYPES)[number];

export const MESSAGE_PRIORITIES = ['P1', 'P2', 'P3', 'P4', 'P5'] as const;
export type Priority = (typeof MESSAGE_PRIORITIES)[number];

export type AttentionStatus = 'NEW' | 'IN_REVIEW' | 'ASSIGNED' | 'RESOLVED';

export type AuthStatus = 'VERIFIED' | 'UNVERIFIED' | 'UNVERIFIED_KEY';

export interface Location {
  lat: number;
  lon: number; 
  accuracy_m?: number | null;
}

export interface Signature {
  algorithm: 'Ed25519';
  key_id: string;
  value: string;
}

export interface MessagePayload {
  description?: string;
  building?: string | null;
  floor?: number | null;
  location?: Location | null;
  title?: string;
  condition?: string;
  report_id?: string;
  assessment?: 'CONFIRM' | 'DISPUTE';
  comment?: string;
}


export interface ResiliaPacket {
  message: {
    protocol_version: 1;
    id: string; // UUID v4
    origin_id: string;
    type: MessageType;
    priority: Priority;
    created_at: string;
    expires_at: string;
    max_hops: number;
    payload: MessagePayload;
    signature: Signature | null;
  };
  transit: {
    hop_count: number;
  };
  
  local_state?: {
    attention_status: AttentionStatus;
    auth_status: AuthStatus;
    received_at: string;
    ack_node: boolean;
    ack_central: boolean;
  };
}