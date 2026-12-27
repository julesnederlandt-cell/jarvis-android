# Jarvis Voice Android

Application Android native en Kotlin / Jetpack Compose.

## Fonctionnalités
- Interface sombre JARVIS avec accent cyan et orb animée.
- Chat texte avec l'API Jarvis existante.
- Mode silencieux par défaut : les messages écrits ne déclenchent pas la synthèse vocale.
- Interrupteur « Réponses vocales » pour activer la lecture des réponses.
- Reconnaissance vocale en français (appui sur le micro).
- Import de plusieurs images et documents depuis le sélecteur Android. Images envoyées en parties `image_url` et documents en parties `file` ; le serveur API doit accepter le format multimodal pour les analyser.
- Limite locale de 8 Mo par fichier.

## Compilation
Le workflow GitHub Actions `.github/workflows/android.yml` compile `app-debug.apk` et publie l'artefact `Jarvis-Android-APK`.
