# ViralCut AI — Android MVP

A personal-use Android Studio project for turning an uploaded video into a suggested YouTube Shorts clip.

## Included in this MVP

- Native Android app with a simple dark interface (Jetpack Compose).
- Pick a local video from the phone using Android's system picker.
- Upload the selected video to the Gemini Files API for analysis.
- Ask Gemini to find one strong 20–45 second moment and write an American-English voiceover script.
- Edit the generated script before generating speech.
- Generate a voiceover WAV with `gemini-3.8-flash-lite-tts` (Kore voice, American-English delivery instructions).
- Export the chosen section of the original video as MP4 using Android Media3 Transformer.
- Create a basic SRT caption file from the script.
- Ask AI for a hook/script/editing revision.

## Not included yet (next development milestone)

This is an MVP, not the finished one-tap viral editor. The exported MP4 does **not** yet have the generated narration mixed into it. The WAV and SRT are separate files. Automatic word-synced animated captions, 9:16 smart reframing, sound effects, transitions, animated text overlays, multi-clip montage assembly, in-app preview, and a final one-file render are future milestones.

## Google API setup

1. Create a Gemini API key in Google AI Studio: https://aistudio.google.com/app/apikey
2. Open the app and paste the key into the Gemini API Key field.
3. Choose a video and tap **Find best moment + write script**.
4. Tap **Generate natural AI voice** to create a WAV.
5. Tap **Export selected MP4 clip** to export the clip and SRT.

The key is held in app memory only and is not written to local preferences. The app sends the selected video to Google's Gemini API over HTTPS. Use only videos you own or have permission to process. Do not distribute this APK with your personal API key embedded in it. For a public release, move API calls behind a secure backend and add authentication, quotas, and privacy controls.

Google API free-tier availability, model access, and rate limits depend on the account and can change. The app uses `gemini-3.8-flash` for video/text analysis and `gemini-3.8-flash-lite-tts` for speech. The older `gemini-3.1-flash-tts-preview` model was retired on 17 November 2026; use the replacement model configured here.

## Build an APK

This environment did not have the Android SDK or Gradle installed, so an APK could not be compiled here. The complete Android Studio project source is provided.

1. Install the latest Android Studio (Meerkat or newer) on a computer.
2. Install Android SDK Platform 36 and Android SDK Build-Tools from SDK Manager.
3. Make sure Android Studio uses JDK 17.
4. Open this `ViralCutAI` folder in Android Studio.
5. If Android Studio asks to create or configure the Gradle wrapper, use Gradle **8.11.1**.
6. Sync the project, then choose **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
7. Android Studio will show the generated APK location. Copy it to your Android phone and install it.

## Project details

- Package: `com.viralcutaiai.app`
- Min Android: 8.0 (API 26)
- Target / compile SDK: 36
- Kotlin + Jetpack Compose
- Media3 Transformer 1.11.1
- OkHttp for Gemini API calls

## Troubleshooting

- **API key error:** confirm the key is valid and Gemini API access is enabled for the Google project.
- **Model not found / unavailable:** model access can vary by region/account; check the current Gemini API model list and update the model ID in `MainActivity.kt` if Google changes it.
- **Video upload timeout:** try a shorter MP4 under 200 MB and use a stable connection.
- **Export error:** some phone codecs/container formats are not supported by every device encoder. Try a standard H.264 MP4.
- **Voice file sounds wrong or WAV won't play:** TTS response audio formats can evolve; inspect the returned inline audio MIME type and update the WAV sample-rate/channel settings if required.
