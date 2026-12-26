# Antigravity Native Android Workflow Demo (`de.cekay.workflowdemo`)

Minimalistisches **Kotlin + Jetpack Compose (Material 3)** Starter-Projekt für die Entwicklung und das Testen nativer Android-Apps direkt vom eigenen Smartphone aus mit **Google Antigravity**.

## Direkt-Download (Smartphone)

- **Immer aktuellste Test-APK (`ota`-Branch):**  
  [`https://github.com/cekay79/android-workflow-demo/raw/ota/agy-workflow-demo.apk`](https://github.com/cekay79/android-workflow-demo/raw/ota/agy-workflow-demo.apk)
- **Live OTA-Manifest (`ota-manifest.json`):**  
  `https://api.github.com/repos/cekay79/android-workflow-demo/contents/ota-manifest.json?ref=ota`

## Enthaltene Workflow-Bausteine

1. **Persistente APK-Signierung (`keystore/cekay-dev.jks`, nicht im öffentlichen Git):**  
   Jeder Build auf der Cloud-VM nutzt denselben Signing-Key (SHA-1/SHA-256 in Firebase registriert). Dadurch können neue Builds **direkt über die bestehende App installiert** werden — ohne Datenverlust und mit funktionierendem Google Sign-In.
2. **Zero-Lag 1-Tap In-App OTA-Updater (`OtaUpdateManager` + Orphan-Branch `ota`):**  
   - `python3 scripts/publish-ota.py "<Release Notes>"` erzeugt per `git commit-tree` einen **einzelnen Orphan-Commit** auf dem Branch `ota` (0 Binärdateien auf `main`, 0 Git-History-Bloat).
   - Die App prüft `ota-manifest.json` in Echtzeit über die GitHub Contents API (0 Sek. Cache-Verzögerung), lädt die R8-komprimierte APK mit Fortschrittsanzeige herunter und startet per `FileProvider` direkt den Android Package-Installer.
3. **In-App Log-Konsole & Cloud-Rückkanal (`RemoteDebugLogger`):**  
   - Globaler Crash-Handler sichert unbehandelte Exceptions vor dem Prozessende und stellt sie beim nächsten Start wieder her.
   - Nach 1-Tap Google Sign-In (Android Credential Manager + Custom-Tab-Fallback) synchronisiert die App Logs & Stacktraces live in die isolierte Firestore-Enterprise-Datenbank `android-workflow-demo-db` (`cekay-322611`, `europe-west1`).
   - Antigravity liest die Smartphone-Logs auf der VM direkt mit `python3 scripts/read-cloud-logs.py` aus.

## Build & OTA-Publish auf der Antigravity-VM

```bash
./gradlew testDebugUnitTest assembleRelease
python3 scripts/publish-ota.py "Beschreibung der Änderung"
```
