# Happy Wife, Happy Life (Android)

An Android Jetpack Compose app that helps you keep track of your significant other's profile, match photo memories from Google Photos/device EXIF metadata, collect Facebook & LinkedIn highlights, and craft or schedule unique, personalized text messages (with optional matched photos).

## Features
- **Partner Profile**: Store name, pet names, phone number, birthday, anniversary, love language, favorite things, inside jokes, and Facebook/LinkedIn/Google Photos keywords.
- **Memories & Social Context**:
  - Pick directly from **Google Photos** or scan device albums for EXIF dates, GPS locations, and name-matched metadata.
  - Read public Facebook/LinkedIn profile highlights, configure optional API tokens, paste updates, or use Android's **Share → Happy Wife, Happy Life** directly from the Facebook, LinkedIn, or Google Photos apps.
- **Contextual Message Composer**: Crafts unique, non-repeating messages tailored to tone, love language, special dates, and recent highlights (offline by default, with optional Gemini API key support).
- **Scheduled Routines**: Background `WorkManager` schedules with Review Notification (one-tap open in Messages with text + photo) or optional Auto-Send SMS.

## Installing on Your Android Device
1. Open the **Releases** section of this GitHub repository on your Android phone.
2. Download `app-debug.apk` from the latest release.
3. Tap the downloaded APK (enable **Install unknown apps** for your browser if prompted) and tap **Install**.

> Alternatively, build locally in Android Studio (`./gradlew :app:assembleDebug`) and install `app/build/outputs/apk/debug/app-debug.apk`.
