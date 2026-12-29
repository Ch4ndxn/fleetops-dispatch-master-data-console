-- Rollback for phase1_technician_monitoring.sql
-- Removes only objects created by that migration. tech_locations data is untouched.
-- NOTE: dropping tech_location_history deletes the recorded breadcrumb trail.
--       Export it first if you want to keep it.

drop trigger if exists tech_locations_to_history_trg on public.tech_locations;
drop trigger if exists tech_locations_newer_wins_trg on public.tech_locations;
drop function if exists public.tech_locations_to_history();
drop function if exists public.tech_locations_newer_wins();
drop table if exists public.tech_location_history;
