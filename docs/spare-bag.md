# Technician stock

The Android Spare Bag reads a shared balance per city and SKU through public.fleet_bag. The private fleet_bag schema must stay outside the exposed REST schemas. The initial City_Inventory snapshot and device enrollment records are provisioned separately. Never commit roster, pairing codes, sync credentials or live stock exports.

The stock city comes from the active technician record. Delhi, Faridabad, Gurugram, Noida and Haryana use Delhi NCR. Verify mapping before adding another region. The dropdown allows browsing. The first successful use requires a technician-specific activation code. Subsequent uses require the same device key stored under Android encryption. An operator can revoke pairing by deleting that technician’s fleet_bag.devices row. For replacement phones provision a new random activation digest and clear device. Never reuse an old code.

Select an assigned open case, enter the full consumed quantity and warranty status and confirm once. Version checks protect the last unit. A timeout retains the same request ID for retry. Check the usage log before starting another entry for the same repair. No entry is automatically created from an assigned spare, a ticket closure or an offline preview. Negative imported stock is unavailable. Gear oil accepts fractional quantities. Other items are whole units.


See inventory/README.md for the database-only console. The old sheet sync is disabled.
