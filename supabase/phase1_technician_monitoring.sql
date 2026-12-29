-- ============================================================
-- FleetOps Phase 1 — Technician monitoring (NON-DESTRUCTIVE)
-- Review, then run ONCE in the Supabase SQL Editor.
-- Rollback: supabase/phase1_technician_monitoring_rollback.sql
--
-- What this does
--   1. tech_location_history : append-only breadcrumb trail (route history)
--   2. Trigger on tech_locations:
--        a. BEFORE UPDATE  – drops delayed/out-of-order writes so an older
--           fix can never overwrite a newer "last known location".
--        b. AFTER INSERT/UPDATE – appends every accepted fix to history.
--
-- What this does NOT do
--   - No existing table/column/row is altered, dropped or deleted.
--   - No existing RLS policy is changed (policy hardening needs approval
--     and is scheduled for the roles/security phase).
--   - Battery / speed / device telemetry columns are NOT added: the current
--     tracker does not send them, and the UI shows "Data Unavailable".
-- ============================================================

-- 1. History table ------------------------------------------------
create table if not exists public.tech_location_history (
  id           bigint generated always as identity primary key,
  employee_id  text             not null,
  lat          double precision not null,
  lng          double precision not null,
  accuracy     real,
  recorded_at  timestamptz      not null,
  created_at   timestamptz      not null default now(),
  -- duplicate prevention: one fix per employee per timestamp
  constraint tech_location_history_uniq unique (employee_id, recorded_at),
  constraint tech_location_history_lat_chk check (lat between -90 and 90),
  constraint tech_location_history_lng_chk check (lng between -180 and 180)
);

create index if not exists tech_location_history_emp_time_idx
  on public.tech_location_history (employee_id, recorded_at desc);

-- 2. Newer-wins guard on the latest-location row ------------------
create or replace function public.tech_locations_newer_wins()
returns trigger language plpgsql as $$
begin
  -- Skip the write entirely when the incoming fix is older than the stored one.
  if new.updated_at < old.updated_at then
    return null;
  end if;
  return new;
end;
$$;

drop trigger if exists tech_locations_newer_wins_trg on public.tech_locations;
create trigger tech_locations_newer_wins_trg
  before update on public.tech_locations
  for each row execute function public.tech_locations_newer_wins();

-- 3. Append accepted fixes to history -----------------------------------
create or replace function public.tech_locations_to_history()
returns trigger language plpgsql as $$
begin
  insert into public.tech_location_history (employee_id, lat, lng, accuracy, recorded_at)
  values (new.employee_id, new.lat, new.lng, new.accuracy, new.updated_at)
  on conflict (employee_id, recorded_at) do nothing;
  return null;
end;
$$;

drop trigger if exists tech_locations_to_history_trg on public.tech_locations;
create trigger tech_locations_to_history_trg
  after insert or update on public.tech_locations
  for each row execute function public.tech_locations_to_history();

-- 4. Access (same open model as tech_locations today) -------------------
alter table public.tech_location_history enable row level security;

drop policy if exists "Read location history" on public.tech_location_history;
create policy "Read location history"
  on public.tech_location_history for select using (true);

-- Trigger functions run as the invoking role, so inserts need a policy.
-- TODO(security phase): scope to authenticated dispatcher roles.
drop policy if exists "Insert location history" on public.tech_location_history;
create policy "Insert location history"
  on public.tech_location_history for insert with check (true);

-- 5. Retention ------------------------------------------------------------
-- History grows ~1 row / technician / 30 s while tracking. Decide a retention
-- window (e.g. 90 days) and schedule a cleanup; none is applied automatically.
