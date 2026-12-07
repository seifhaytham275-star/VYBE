# VYBE

VYBE is a native Android music library and player starter built with Kotlin and Jetpack Compose.

## Included
- Dark, original VYBE interface.
- Local audio import using Android's document picker.
- YouTube Data API v3 search (requires your own restricted API key).
- Official YouTube IFrame embedded playback; no audio extraction or MP3 ripping.
- Local listening-session counters and a JARVIS integration configuration placeholder.
- No advertising SDKs or ad placements.
- GitHub Actions debug APK workflow.

Offline playback is for audio files you own or are authorized to store. Anghami playlist import requires a supported, authorized metadata/export route and will be implemented separately; it cannot bypass access controls or licensing.

## Build
Run the Android APK workflow in GitHub Actions. It uploads `app-debug.apk` as an artifact.

## YouTube setup
Enable YouTube Data API v3 in Google Cloud Console and add a restricted API key in VYBE Settings. Search remains unavailable until configured.

## JARVIS
The current build provides local listening insights and a placeholder for the MARK VI service endpoint. Live synchronization and voice command handling require a matching authenticated API in the JARVIS repository.


## J.A.R.V.I.S. integration
- VYBE can send its local listening summary to J.A.R.V.I.S. MARK X using the `jarvis://vybe/insights` deep link.
- The JARVIS Android application ID is `com.jarvis.markvi`.
- Playback and listening statistics are local to VYBE. No cross-app activity tracking is performed.
