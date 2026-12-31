# FleetOps Technician

Open this directory in Android Studio. Use JDK 21, SDK platform 37.0 and build tools 36.0.0. For a local build, run these commands from this directory, generating the key only once.

```sh
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
./gradlew :app:assembleDebug --no-configuration-cache
```

On feature/technician-app, pushes touching the app or workflow build a debug APK in GitHub Actions. Download FleetOps-Technician-debug from the run's artifacts. Each run uses a disposable signing key. Use a test device, as installing over a differently signed build requires uninstalling it and losing local data.

The CI APK has no credentials or fallback data. For a live build, create an untracked android/technician/.env before compiling. Use SUPABASE_URL and SUPABASE_ANON_KEY with the publishable client key. Do not publish a configured build with permissive database policies. See docs/TESTING_AND_SETUP.md.

Version 1.0.1 removes the local demo controls and clears flagged preview records on database open. The native app reads dispatch records. Ticket changes and attachments stay local. GPS sharing requires opt-in. The embedded console retains its own permissions.

The map uses Leaflet 1.9.4 (license in app/src/main/assets/dc/LICENSE) with OpenStreetMap street tiles. The DC list remains available without tiles. Tile requests reveal the viewport to the tile provider. Ticket and vehicle details stay outside the tile requests.

## 1.0.3 · Shift sharing

Review the notice on Home. Start Shift enables automatic GPS and battery sharing. Allow Android location access if prompted and send the private viewer code directly to the authorized dispatcher. The dispatcher can paste the code in Technician Tracking. Each share uses fresh, separate reader and writer keys stored encrypted for that shift. Confirm the sender independently because selecting an employee name does not verify identity. Moving phones request GPS every 5 seconds and stationary phones every 10 seconds. A new fix triggers an upload. A 15-second heartbeat can update phone status without a GPS fix. GPS has its own timestamp. Stop sharing or end the shift to revoke the code. A lost connection leaves at most five minutes of access after the last successful upload. The next new shift clears rows older than 24 hours.

The optional private feed uses the two RPCs defined in supabase/shift_sharing.sql at repository root, already applied to ZenMo. No location is uploaded by the Android app before opt-in. Existing browser GPS sharing uses its original permissions independently. Do not put either private code in a URL, repository or log. The manual one-time share remains available if offline.
