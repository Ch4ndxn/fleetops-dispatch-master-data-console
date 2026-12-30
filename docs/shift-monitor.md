# Active shift monitoring • review build

This branch is based on feature/technician-app. Integrate the inventory changes on main separately before releasing. No production credentials or signing keys belong in source control.

## Setup

1. Test in a staging project with the existing technicians table and shift_sharing.sql installed. Run supabase/shift_monitor_v2.sql once. Keep fleet_shift outside the API's exposed schemas.
2. Create a dedicated verified Supabase Auth account for each dispatcher. An administrator adds the verified Auth UUID to fleet_shift.dispatchers (user_id) using the SQL editor. Remove the row to revoke access on the next refresh. Access covers all reporting technicians across cities. Never add technician dropdown identities as managers.
3. Use the same project for the web VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY and Android SUPABASE_URL and SUPABASE_ANON_KEY. Never use a service role key. The CI debug APK is unconfigured. Use the existing Android signing key for an upgrade.
4. Sign in under Technician Tracking. Start a fresh shift in the updated app with a test employee and allow location. Check updates with the screen locked. Open the employee to see the map, visits and device health. Confirm that a code-only viewer gets only the latest GPS and battery. Stop sharing and confirm removal. Test an offline stop and reconnect.
5. Do not use the old route archive for these shifts. Approved managers see active readings for five minutes after the last upload. Ending online clears the route. If end delivery fails, old rows are cleaned by the existing trigger on a subsequent new shift after 24 hours. Configure scheduled cleanup if strict deletion deadlines apply.

## Limits

The technician dropdown identifies a claimed employee. It does not verify identity. Do not use these signals for payroll or disciplinary decisions. Enrol devices and authenticate technicians before relying on assignment or closure evidence. Existing legacy maps and visit logs remain independent of this feed. Stopping shift sharing revokes this feed, while ending the shift also stops the GPS service.

The app samples GPS for route estimates at most once per minute with accuracy up to 50 metres. The 720 most recent samples are available. Centre estimates use 100 m arrival and 130 m departure. GPS gaps over three minutes reset duration calculations. No repair time is inferred from dwell time. Stationary and extended visit warnings appear in the individual profile. Alerts are in-app only. An offline phone cannot report its network status in real time.

## Tests

Use Node with esbuild and @electric-sql/pglite installed for development.

```sh
node tests/monitor-db.mjs
npx esbuild tests/shift-stats.test.mts --bundle --platform=node --outfile=/tmp/shift-stats.cjs
node /tmp/shift-stats.cjs
```

To roll back, restore the previous clients and remove dispatcher grants. Keep the migration in place until all v2 clients have stopped reporting. The v1 write and read functions remain available.
