# FleetOps Technician

Open this directory in Android Studio. Use JDK 21, SDK platform 37.0 and build tools 36.0.0. For a local preview, run these commands from this directory, generating the key only once.

```sh
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
./gradlew :app:assembleDebug --no-configuration-cache
```

On feature/technician-app, pushes touching the app or workflow build a debug APK in GitHub Actions. Download FleetOps-Technician-debug from the run's artifacts. Each run uses a disposable signing key. Use a test device, as installing over a differently signed build requires uninstalling it and losing local data.

Choose a city and demo technician, then enter offline mode. Live Supabase settings are excluded. For development use only the project URL and public anon key in a local .env based on .env.example. Dropdown selection alone does not verify identity. Review access controls before enabling live data.

Job card attachments remain local. This workflow does not publish releases or OTA updates.
