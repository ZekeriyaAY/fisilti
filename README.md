# Fısıltı

A voice-only Android keyboard. Tap or hold the mic, speak, and the text is typed into the current field. Transcription runs on [Groq](https://groq.com) with `whisper-large-v3-turbo`.

## Features

- **Tap to talk:** tap to start, tap again to send.
- **Push to talk:** hold to record, release to send.
- **Keys:** cancel, delete, switch back to the previous keyboard and open settings.
- **Delete by word**, like Google voice typing. It can be switched off.
- **Auto-start:** recording can start when the keyboard opens. Optional.
- **Haptic feedback** on buttons and at the start and end of a recording.
- **Raw transcripts:** Whisper's output is written as is. There is no LLM post-processing and no filler-word removal.
- **Custom words:** names and terms you add are sent to Whisper as the prompt.
- **Language:** Turkish, English, German or auto-detect.
- **Silence guard:** skips recordings that are too short or have too little sound above a level threshold. Optional.
- **History:** stores the last N recordings with their transcripts.
  - Tap a transcript to type it again.
  - Tap a failed one to retry.
  - Off by default.
- **Recording limit:** 5 minutes, then the recording stops and is sent automatically.

## Requirements

- Android 12 (API 31) or newer
- A Groq API key: get one at [console.groq.com/keys](https://console.groq.com/keys)

## Build

Requires JDK 21+ and the Android SDK (platform 37.2).

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Setup

1. Open **Fısıltı** and grant microphone access.
2. Paste your Groq API key and tap **Save**.
3. Tap **Keyboard settings**, enable Fısıltı, then switch to it with **Choose keyboard**.
4. Use the **Try it** field to test.

## Privacy

- **API key:** encrypted with an Android Keystore key (AES-GCM) and stored only on the device.
- **Where audio goes:** sent only to Groq's transcription API.
- **History off (default):** the audio file is deleted after every request, whether it succeeds or fails.
- **History on:** audio and transcripts stay in the app's private storage until they are removed by the limit or deleted from settings.
- **Logging:** the app writes no logs.

## License

[MIT](LICENSE)
