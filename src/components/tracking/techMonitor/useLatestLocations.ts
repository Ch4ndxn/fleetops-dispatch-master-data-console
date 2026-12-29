import { useEffect, useState } from 'react';
import { supabase } from '../../../lib/supabase';

/** One row of public.tech_locations — the persisted last known location. */
export interface LatestLocation {
  employee_id: string;
  tech_name:   string;
  lat:         number;
  lng:         number;
  accuracy:    number | null;
  updated_at:  string;
}

export type RealtimeStatus = 'connecting' | 'connected' | 'error' | 'disabled';

/**
 * Loads every technician's last known location and keeps it fresh via Realtime.
 * Rows are never removed because a technician went offline, and an older record
 * can never replace a newer one that is already held in memory.
 */
export function useLatestLocations() {
  const [locations, setLocations] = useState<Map<string, LatestLocation>>(new Map());
  const [status, setStatus] = useState<RealtimeStatus>('connecting');
  const [loaded, setLoaded] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!supabase) { setStatus('disabled'); setLoaded(true); return; }
    const client = supabase;

    const merge = (rows: LatestLocation[]) =>
      setLocations(prev => {
        const next = new Map(prev);
        for (const row of rows) {
          const key = row.employee_id?.trim().toUpperCase();
          if (!key) continue;
          const existing = next.get(key);
          if (existing && new Date(existing.updated_at).getTime() > new Date(row.updated_at).getTime()) continue;
          next.set(key, { ...row, employee_id: key });
        }
        return next;
      });

    void client.from('tech_locations').select('*').then(({ data, error: err }) => {
      if (err) setError(err.message);
      else merge((data ?? []) as LatestLocation[]);
      setLoaded(true);
    });

    const channel = client
      .channel('tech_monitor_locations')
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      .on('postgres_changes' as any, { event: '*', schema: 'public', table: 'tech_locations' }, (payload: any) => {
        // DELETE events are deliberately ignored: a last known location must persist.
        if (payload.eventType === 'DELETE' || !payload.new) return;
        merge([payload.new as LatestLocation]);
      })
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      .subscribe((s: any) => {
        if (s === 'SUBSCRIBED') setStatus('connected');
        else if (s === 'CHANNEL_ERROR' || s === 'TIMED_OUT') setStatus('error');
      });

    return () => { void client.removeChannel(channel); };
  }, []);

  return { locations, status, loaded, error };
}
