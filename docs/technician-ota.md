# FleetOps Technician OTA

## Initial upgrade

Keep v1.0.9 in service until a test phone has upgraded successfully. Finish the shift, sync pending work and install the signed v1.0.10 APK over the existing application. Never uninstall to work around a signature mismatch. Android will ask for installation approval. Version 1.0.9 does not enforce the new minimum or send these reports.

## GitHub releases without a database change

The production workflow runs only on a new technician-vX.Y.Z tag on a commit containing the workflow. Restrict tag creation to release managers and protect the technician-production GitHub environment with required reviewers before adding credentials. Use the existing signing store only in an approved signing environment. Its certificate is the legacy Android Debug certificate. Never commit it. Keep a secure backup and plan signing-key migration with device compatibility testing.

1. Set environment variables FLEET_SUPABASE_URL and FLEET_PUBLISHABLE_KEY for the public client. Never use a service role. Configure protected secrets FLEET_SIGNING_STORE_B64, FLEET_KEY_ALIAS, FLEET_STORE_PASSWORD and FLEET_KEY_PASSWORD.
2. Increment versionName and versionCode in android/technician/app/build.gradle.kts for each release. Keep applicationId com.zenfleet.dlv. Set FLEET_RELEASE_NOTES and FLEET_MINIMUM_CODE in the environment. Default 1 allows deferral. A minimum of 12 requires build 11 to install build 12 or newer. Keep the minimum at or below the published build code.
3. Push the matching tag from reviewed code. The workflow checks the package, version and signing certificate, then publishes the APK and fleet-ota.json as the latest GitHub release. Keep this repository's latest release dedicated to Technician. Test the public assets before requiring an update.
4. When the Supabase policy endpoint returns HTTP 404, the app reads the latest GitHub manifest. To lift a requirement, replace the manifest on the same release with minimum_code set to 1 and the original digest, or publish a newer optional release. Never downgrade installed devices.

## Optional Supabase controls

Leave the database as is for GitHub-only operation. To enable reporting later, apply supabase/fleet_ota_110.sql once after approval and provision the approved lower-case verified email in fleet_ota_admins via private SQL. Deploy the web branch and ensure the Supabase Auth redirect allowlist includes the dashboard origin. Sign in from App Updates, import the latest GitHub APK and choose the minimum. An empty policy table pauses rollout and overrides GitHub. Only the approved account can see reports or change policies. Reports are self-declared by public clients, not proof of identity. Apply rate limits and retention controls before a large deployment.

## Pilot checklist

- Verify existing login, pending records, shift start/end and GPS visits after an in-place upgrade.
- Check App Updates manually or leave the app open for its 15-minute check. Later suppresses that optional build until another manual check. A required update still permits sync and ending the shift.
- Test optional, mandatory, paused, mismatched checksum and disconnected cases on pilot infrastructure. Last successful policy is cached for up to 24 hours on network errors. The app checks again on startup. Android confirms installation.
- After enabling reporting, confirm each pilot employee and version in the dashboard. Reports identify an installation by random UUID. Devices that have never reported are absent.
