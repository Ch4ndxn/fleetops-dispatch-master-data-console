# FleetOps vendor inventory

Use this branch for preview. The vendor feed is independent of the manual stock ledger and never places orders. Keep the sheet ID and credentials out of Git.

## One-time setup

1. In the Supabase project used by FleetOps, open SQL Editor and run inventory/setup.sql once. Save the two output tokens securely. Only the read token belongs in the inventory screen. The write token belongs only in the private sync project. The manual ledger has its own separate migration and is optional for the vendor view.
2. Create a private standalone project at https://script.google.com/home/start with a Google account that can view the sheet. Replace Code.gs with inventory/Code.gs. Do not use a project shared with vendor editors.
3. In Project Settings → Script properties, add these four properties.

| Name | Value |
| --- | --- |
| SHEET_ID | The characters between /d/ and /edit in the vendor Sheet URL |
| PROJECT_REF | The project reference from the FleetOps Supabase project URL |
| PUBLISHABLE_KEY | That project's publishable API key |
| WRITE_TOKEN | The write token returned by step 1 |

4. Save, select startInventory and run once. Authorize Google access. Check Executions for the synced row count and Triggers for one five-minute trigger. To pause, remove the syncInventory trigger. The script only reads sheet values. The account running it needs continuing read access.
5. Deploy a branch preview with the same VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY as FleetOps. Open Spare Inventory → Vendor sheet, enter the read token and compare a city against City_Inventory and Refill_Plan. Clear the date input to return to latest. Refresh reads Supabase. Run syncInventory in Apps Script to force a source refresh.

## Checks

The latest successful snapshot per IST day is retained for 90 days. A failed import leaves the previous snapshot intact. The app checks the database every minute. A stale snapshot over 15 minutes old or a dated snapshot cannot export. Confirm the source usage dates separately, since last sync reflects import time.

The adapter expects the 14 city columns D–Q, header row 5 for City_Inventory, Calc_Usage, Calc_Transit and Refill_Plan, row 8 for Part_Wise_Order_Plan, row 4 for Part_Master and Settings E13 for usage days. Check these mappings before changing the workbook layout. Verify missing, duplicate and negative entries with the vendor. Export includes only eligible immediate refill rows for the current city and search. Planned amounts are never added.

If a key is lost, rotate the affected token by running the following in the SQL editor. Change read to write for the sync key and update the private script property afterwards.

```sql
with s as materialized (select gen_random_uuid()::text || gen_random_uuid()::text as token)
update fleet_feed.keys set digest=sha256(convert_to(s.token,'UTF8')) from s
where kind='read' returning s.token;
```
