// src/services/api.ts
import type { ResiliaPacket } from '../types/resilia';


const API_BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8000';

export interface SyncUpdatesResponse {
  protocol_version: 1;
  items: ResiliaPacket[];
  next_cursor: string;
}


export async function fetchNodePackages(cursor?: string): Promise<{
  packets: ResiliaPacket[] | null;
  nextCursor: string | null;
  isOnline: boolean;
}> {
  try {
    const url = new URL(`${API_BASE_URL}/v1/sync/updates`);
    if (cursor) url.searchParams.set('cursor', cursor);

    const response = await fetch(url.toString(), {
      method: 'GET',
      headers: { 'Accept': 'application/json' },
      signal: AbortSignal.timeout(2500)
    });

    if (!response.ok) throw new Error(`HTTP ${response.status}`);

    const data: SyncUpdatesResponse = await response.json();
    return {
      packets: data.items,
      nextCursor: data.next_cursor,
      isOnline: true
    };
  } catch {
    return { packets: null, nextCursor: null, isOnline: false };
  }
}