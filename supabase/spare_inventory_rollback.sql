-- Removes only the objects created by spare_inventory.sql. Deletes inventory data — export first.
drop function if exists public.adjust_spare_stock(text, integer, text, text, text);
drop table if exists public.spare_movements;
drop table if exists public.spare_parts;
