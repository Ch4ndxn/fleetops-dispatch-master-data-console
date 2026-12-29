# Dispatch integration

Use the same Supabase project as the web console. Create a local .env in android/technician with SUPABASE_URL and SUPABASE_ANON_KEY. Use the public publishable key only. Never use a service role or secret key. The public workflow deliberately builds without these settings.

The native app reads active technicians, active centers, assigned tickets and city-matched unassigned tickets. Assignment uses technicians.id, not employee_id. Both In Progess and In Progress map to IN_PROGRESS. Paused jobs appear under Assigned. The app makes no native server writes. Shift GPS stays on the phone. Job cards and their attachments remain local. The embedded web console retains its own permissions and can change live data.

1. Compare the online city and technician dropdowns with the dispatch console.
2. Select a test technician. Verify assignments against the console, then open Nearby and check city and map coordinates. Centers without a coordinate match cannot be used for navigation.
3. Refresh and sign out. Change technicians and check that the ticket list refreshes.
4. Verify a legacy installation drops sample records and preserves real local drafts. In Map, test All DCs, a pin, the DC list and a DC without coordinates. The list is limited to assigned jobs and city-matched unassigned cases.

Use only on a trusted test device. The dropdown does not verify identity. A publishable key can be extracted from a client and has the permissions allowed by database policies. Before rollout, restrict anonymous grants and policies, bind approved devices to technician identities, and provide authenticated endpoints for ticket writes, GPS history, visit logs and private job card storage. Do not publish a configured APK with open policies.
