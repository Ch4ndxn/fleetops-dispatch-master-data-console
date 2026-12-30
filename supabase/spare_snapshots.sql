-- ============================================================
-- FleetOps — Vendor spare inventory snapshots (NON-DESTRUCTIVE, new table only)
-- Run ONCE in the Supabase SQL Editor.  Rollback: spare_snapshots_rollback.sql
--
-- Each upload of the vendor's Excel workbook is stored as one immutable row so
-- everyone sees the same latest figures and older uploads are kept for history.
-- Access follows the app's current open model (anon key). TODO: scope by role.
-- ============================================================
create table if not exists public.spare_snapshots (
  id           uuid primary key default gen_random_uuid(),
  uploaded_at  timestamptz not null default now(),
  file_name    text,
  data         jsonb not null
);
create index if not exists spare_snapshots_uploaded_idx on public.spare_snapshots (uploaded_at desc);

alter table public.spare_snapshots enable row level security;
drop policy if exists "Allow all" on public.spare_snapshots;
create policy "Allow all" on public.spare_snapshots for all using (true) with check (true);
