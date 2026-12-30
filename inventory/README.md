# FleetOps stock

The console and Android 1.0.5 share fleet_bag.stock. No vendor sheet, upload or trigger is required. Use the existing configured Supabase project. Do not run old sheet setup scripts. The old sheet bridge is retired.

The database owner provisions the inventory manager key outside the repository. Only a digest goes into fleet_bag.managers. Use a separate key per operator for attribution. Use Lock on shared terminals. The web app remembers a verified key in the current browser tab only. The key does not authorize technician pairing or database administration.

## Workflow

1. Open Spare Inventory. Enter the manager key. Pick a city or search by SKU.
2. Choose Update. Receive adds units directly. Set in transit records the outstanding total. Receive shipment adds the received units and subtracts the same quantity from transit. Stock count sets an absolute verified balance. Set target stores the desired quantity. Always enter a receipt ID or reason.
3. The reorder quantity is max(0, target minus on hand minus in transit). No recommendation is made for an unset target or negative opening balance. Correct negative balances using a physical count.
4. Technicians record usage in Spare Bag on an assigned ticket. Records and balances change in the same transaction. A client with an older row version must refresh. Use Movement log to reconcile the latest 500 events per selected city and export matching rows. Usage covers the trailing 30 days of FleetOps transactions.
5. The shared balance is refreshed every 30 seconds. Lock the screen after use. No subsequent vendor sheet edits affect stock.

For a deployment already running the shared bag, apply supabase/inventory_database.sql once. Keep fleet_bag outside the exposed schemas. Do not reapply initial stock. The original shared_bag.sql is a historical migration for a new empty database. Apply both in order before provisioning. Never use a service role key in the client.

Test with node tests/console.mjs and @electric-sql/pglite installed. Tests use a disposable database.
