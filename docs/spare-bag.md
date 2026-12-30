# Technician stock

The Android Spare Bag reads a shared balance per city and SKU through public.fleet_bag. The private fleet_bag schema must stay outside the exposed REST schemas. The initial City_Inventory snapshot and device enrollment records are provisioned separately. Never commit roster, pairing codes, sync credentials or live stock exports.

The stock city comes from the active technician record. Delhi, Faridabad, Gurugram, Noida and Haryana use Delhi NCR. Verify mapping before adding another region. The dropdown allows browsing. The first successful use requires a technician-specific activation code. Subsequent uses require the same device key stored under Android encryption. An operator can revoke pairing by deleting that technician’s fleet_bag.devices row. For replacement phones provision a new random activation digest and clear device. Never reuse an old code.

Select an assigned open case, enter the full consumed quantity and warranty status and confirm once. Version checks protect the last unit. A timeout retains the same request ID for retry. Check the usage log before starting another entry for the same repair. No entry is automatically created from an assigned spare, a ticket closure or an offline preview. Negative imported stock is unavailable. Gear oil accepts fractional quantities. Other items are whole units.

## Optional vendor sheet bridge

The operator must use the private configured script in a standalone Apps Script project with edit rights to the vendor spreadsheet. Do not share the script with technicians or publish it. Review any already recorded consumption before enabling it. Run installFleetStock once and inspect the first execution. The scheduled job runs every five minutes and uses the Consumption_Log remarks marker for retry safety. Keep these markers intact. The bridge preserves existing formula columns and reads back City_Inventory after writing usage. Reconciliation stops on a changed stock version, unmatched SKU, manual duplicate, full log or missing formulas. Review errors in Executions. Disable the trigger and revoke the bridge key in fleet_bag.sync_key to disconnect.

Until enabled the app tracks shared stock in Supabase independently of further vendor sheet changes. For audits query fleet_bag.usage_log using the SQL editor. Treat the technician activation list as confidential.

## Checks

Use node tests/bag.mjs with @electric-sql/pglite installed and node tests/stock-sync.mjs to exercise the ledger and sheet bridge with synthetic data.
