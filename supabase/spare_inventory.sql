-- ============================================================
-- FleetOps — Spare parts inventory (NON-DESTRUCTIVE, new objects only)
-- Run ONCE in the Supabase SQL Editor.  Rollback: spare_inventory_rollback.sql
--
--  spare_parts      : one row per part (stock on hand, minimum, reorder qty)
--  spare_movements  : append-only history of every stock change
--  adjust_spare_stock(): the ONLY way the UI changes stock — updates the
--                        count and logs the movement in one transaction and
--                        refuses to take stock below zero.
-- Access follows the app's current open model (anon key). TODO: scope by role.
-- ============================================================

create table if not exists public.spare_parts (
  id           text primary key,
  sku          text not null unique,
  name         text not null,
  category     text,
  oem          text,
  unit         text not null default 'pcs',
  on_hand      integer not null default 0 check (on_hand >= 0),
  min_stock    integer not null default 0 check (min_stock >= 0),
  reorder_qty  integer not null default 0 check (reorder_qty >= 0),
  location     text,
  notes        text,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now()
);

create table if not exists public.spare_movements (
  id          bigint generated always as identity primary key,
  part_id     text not null references public.spare_parts(id) on delete cascade,
  delta       integer not null check (delta <> 0),
  balance     integer not null,
  reason      text not null,          -- Received | Issued | Consumed | Returned | Adjustment
  note        text,
  ref         text,                   -- e.g. ticket id
  created_at  timestamptz not null default now()
);
create index if not exists spare_movements_part_idx on public.spare_movements (part_id, created_at desc);

create or replace function public.adjust_spare_stock(
  p_part_id text, p_delta integer, p_reason text, p_note text default null, p_ref text default null
) returns integer language plpgsql as $$
declare new_balance integer;
begin
  if p_delta = 0 then raise exception 'Quantity change cannot be zero'; end if;
  update public.spare_parts
     set on_hand = on_hand + p_delta, updated_at = now()
   where id = p_part_id and on_hand + p_delta >= 0
   returning on_hand into new_balance;
  if not found then
    raise exception 'Not enough stock (or unknown part) for this change';
  end if;
  insert into public.spare_movements (part_id, delta, balance, reason, note, ref)
  values (p_part_id, p_delta, new_balance, p_reason, p_note, p_ref);
  return new_balance;
end;
$$;

alter table public.spare_parts     enable row level security;
alter table public.spare_movements enable row level security;
drop policy if exists "Allow all" on public.spare_parts;
create policy "Allow all" on public.spare_parts     for all using (true) with check (true);
drop policy if exists "Allow all" on public.spare_movements;
create policy "Allow all" on public.spare_movements for all using (true) with check (true);
