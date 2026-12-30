# FleetOps inventory

Spare Inventory shows current city availability, parts held by technicians, in-transit stock and a timestamp for the one-way vendor feed. No key is required to browse. The dashboard refreshes every 30 seconds and the vendor feed polls once per minute. The database remains available on a failed import.

## Staff

Use Staff sign in and open the Supabase email link. Only a confirmed account on the private staff list can edit, approve phones and read detailed movement history. The production origin must be an allowed redirect URL in Supabase Auth. Configure email delivery for the approved account. Use Sign out on shared computers.

Ask the technician to select their own name and open Spare Bag → Request approval for this phone. Verify the reference with the technician on a trusted channel before choosing Approve in Phone approvals. Remove lost devices. Reinstallation or clearing app storage requires a new approval. Review Technician bags before changing a technician's city. Return unused stock before transferring a technician.

Use Update for receipts and counts. Receive shipment shifts the quantity from in transit to on hand. Stock count is the verified city shelf count excluding bags. Record each receipt in only one system. Set target controls the suggested reorder quantity based on available and incoming stock.

## Technicians

In Android 1.0.7, use City stock → Add to bag for the actual quantity carried. My bag → Consume requires an assigned open job and reduces only carried stock. Return restores unused parts to the city. Retry an interrupted request using the same entry. Older clients can browse only.

## Reconciliation

The feed applies differences in City_Inventory to city balances and imports changes in Calc_Transit. It credits matched Consumption_Log quantities for the same city, part and ticket up to the quantity used in FleetOps. Use identical ticket IDs in both systems. Manual warehouse receipts and discrepancies without a matching ticket require review. Missing codes are ignored. Fix those in the source. Invalid snapshots leave the previous balances in place.

## Setup for a new project

Use the historical shared_bag and inventory_database migrations first, then provide validated opening balances, apply vendor_pull with the correct private source ID and finally carry.sql. Provision the approved lowercase email outside Git in fleet_bag.staff. Keep fleet_bag and fleet_source private. The previous Apps Script and manager keys are retired. Do not repeat provisioning on the live project.

Use tests/carry.mjs and tests/source.mjs with PGlite for isolated regression checks.
