-- Apply after carry.sql. No codes are provisioned by this migration.
create table fleet_bag.approval_codes(
  id uuid primary key default gen_random_uuid(),
  supervisor text not null check(length(btrim(supervisor))>0),
  digest bytea unique not null check(octet_length(digest)=32),
  expires_at timestamptz not null default (now()+interval '90 days'),
  revoked_at timestamptz
);
create table fleet_bag.approval_log(
  phone_id uuid primary key,
  code_id uuid not null references fleet_bag.approval_codes(id),
  employee text not null,
  approved_at timestamptz not null default now()
);
alter table fleet_bag.approval_codes enable row level security;
alter table fleet_bag.approval_log enable row level security;
revoke all on fleet_bag.approval_codes,fleet_bag.approval_log from public,anon,authenticated;

-- A code authorizes only lookup of a single pending reference and its confirmation.
create function fleet_bag.approve_reference(ref text, secret text, confirm_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
  supervisor_id uuid;
  phone fleet_bag.phones%rowtype;
  matches uuid[];
  technician_name text;
  technician_city text;
  denied constant jsonb := '{"error":"Check the supervisor code and pending phone reference."}';
begin
  ref:=lower(btrim(ref));
  secret:=lower(replace(btrim(secret),'-',''));
  if ref is null or ref !~ '^[0-9a-f]{8}$' or secret is null or secret !~ '^[0-9a-f]{32}$' then return denied; end if;
  select id into supervisor_id from fleet_bag.approval_codes
    where digest=sha256(convert_to(secret,'UTF8')) and revoked_at is null and expires_at>clock_timestamp() for share;
  if not found then return denied; end if;
  select array_agg(id) into matches from fleet_bag.phones
    where left(id::text,8)=ref and approved_at is null;
  if cardinality(matches) is distinct from 1 then return denied; end if;
  select * into phone from fleet_bag.phones where id=matches[1] and approved_at is null for update;
  if not found then return denied; end if;
  select name,city into technician_name,technician_city from public.technicians
    where id=phone.tech_id and employee_id=phone.employee and status='Active' for share;
  if not found then return denied; end if;
  if confirm_id is null then
    return jsonb_build_object('id',phone.id,'name',technician_name,'employee',phone.employee,'city',technician_city);
  end if;
  if confirm_id<>phone.id then return denied; end if;
  update fleet_bag.phones set approved_at=now() where id=phone.id and approved_at is null;
  if not found then return denied; end if;
  insert into fleet_bag.approval_log(phone_id,code_id,employee) values(phone.id,supervisor_id,phone.employee);
  return jsonb_build_object('approved',true);
end $$;

create function public.fleet_approve_reference(ref text,secret text,confirm_id uuid default null)
returns jsonb language sql security invoker set search_path='' as $$
  select fleet_bag.approve_reference($1,$2,$3)
$$;
revoke all on function fleet_bag.approve_reference(text,text,uuid),public.fleet_approve_reference(text,text,uuid) from public;
grant execute on function fleet_bag.approve_reference(text,text,uuid),public.fleet_approve_reference(text,text,uuid) to anon,authenticated;
