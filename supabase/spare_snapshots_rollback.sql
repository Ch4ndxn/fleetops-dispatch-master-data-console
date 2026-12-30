-- Removes only the table created by spare_snapshots.sql (deletes stored uploads).
drop table if exists public.spare_snapshots;
