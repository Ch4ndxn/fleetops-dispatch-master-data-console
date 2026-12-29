# FleetOps Technician

Open this directory in Android Studio. Use JDK 21, SDK platform 37.0 and build tools 36.0.0. For a local build, run these commands from this directory, generating the key only once.

```sh
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
./gradlew :app:assembleDebug --no-configuration-cache
```

On feature/technician-app, pushes touching the app or workflow build a debug APK in GitHub Actions. Download FleetOps-Technician-debug from the run's artifacts. Each run uses a disposable signing key. Use a test device, as installing over a differently signed build requires uninstalling it and losing local data.

The CI APK has no credentials or fallback data. For a live build, create an untracked android/technician/.env before compiling. Use SUPABASE_URL and SUPABASE_ANON_KEY with the publishable client key. Do not publish a configured build with permissive database policies. See docs/TESTING_AND_SETUP.md.

Version 1.0.1 removes the local demo controls and clears flagged preview records on database open. The native app reads dispatch records. Ticket changes, GPS and attachments are not uploaded. The embedded console retains its own permissions.

The map uses Leaflet 1.9.4 (license in app/src/main/assets/dc/LICENSE) with OpenStreetMap street tiles. The DC list remains available without tiles. Tile requests reveal the viewport to the tile provider. Ticket and vehicle details stay outside the tile requests.
