-- Apply once, then provision an approved, verified email in fleet_ota_admins via SQL.
create table public.fleet_ota_admins(email text primary key);
create table public.fleet_ota_policy(
 singleton boolean primary key default true check(singleton),
 code int not null check(code >= 11),
 version text not null check(version ~ '^[0-9]+[.][0-9]+[.][0-9]+$'),
 minimum_code int not null check(minimum_code between 1 and code),
 sha256 text not null check(sha256 ~ '^[a-f0-9]{64}$'),
 notes text not null default '' check(length(notes)<=600)
);
create table public.fleet_ota_devices(
 installation uuid primary key,
 employee text not null check(length(employee) between 1 and 80),
 build_code int not null check(build_code between 11 and 9999999),
 build_name text not null check(build_name ~ '^[0-9]+[.][0-9]+[.][0-9]+$' and length(build_name)<=32),
 seen_at timestamptz not null default now()
);
alter table public.fleet_ota_admins enable row level security;
alter table public.fleet_ota_policy enable row level security;
alter table public.fleet_ota_devices enable row level security;
revoke all on public.fleet_ota_admins, public.fleet_ota_policy, public.fleet_ota_devices from public, anon, authenticated;
grant select on public.fleet_ota_policy to anon,authenticated;
grant select on public.fleet_ota_devices to authenticated;
grant insert,update,delete on public.fleet_ota_policy to authenticated;

create function public.fleet_ota_admin() returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from auth.users u join public.fleet_ota_admins a on lower(u.email)=a.email
 where u.id=auth.uid() and u.email_confirmed_at is not null)
$$;
revoke all on function public.fleet_ota_admin() from public,anon;
grant execute on function public.fleet_ota_admin() to authenticated;
create policy ota_read on public.fleet_ota_policy for select to anon,authenticated using(true);
create policy ota_manage on public.fleet_ota_policy for all to authenticated
 using ((select public.fleet_ota_admin())) with check ((select public.fleet_ota_admin()));
create policy ota_view on public.fleet_ota_devices for select to authenticated using ((select public.fleet_ota_admin()));

-- Self-reported versions are diagnostic only. Never use them for authorization.
create function public.fleet_ota_report(installation uuid, employee text, build_code int, build_name text)
returns void language plpgsql security definer set search_path='' as $$
begin
 insert into public.fleet_ota_devices(installation,employee,build_code,build_name)
 values ($1,btrim($2),$3,$4)
 on conflict on constraint fleet_ota_devices_pkey do update set
 employee=excluded.employee,build_code=excluded.build_code,build_name=excluded.build_name,seen_at=now()
 where fleet_ota_devices.seen_at < now()-interval '1 minute'
 or fleet_ota_devices.employee<>excluded.employee or fleet_ota_devices.build_code<>excluded.build_code;
end
$$;
revoke all on function public.fleet_ota_report(uuid,text,int,text) from public;
grant execute on function public.fleet_ota_report(uuid,text,int,text) to anon,authenticated;
