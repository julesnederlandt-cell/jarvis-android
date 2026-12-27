# Jarvis Voice Android

Application Android native Kotlin + Jetpack Compose. Interface sombre/cyan, chat avec l'API Jarvis, reconnaissance vocale française (appui sur le bouton) et lecture vocale française.

## Compilation

```bash
./gradlew assembleDebug
```

APK : `app/build/outputs/apk/debug/app-debug.apk`

## Notes
- Android 8.0 minimum (API 26).
- Autoriser le microphone au premier usage.
- La reconnaissance vocale utilise le service de reconnaissance installé sur le téléphone.
- Le mot-clé permanent « Hey Jarvis », Philips Hue et Metrolist ne sont pas encore intégrés dans cette première version.
