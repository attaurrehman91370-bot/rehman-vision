# Vision Craft Studio

A fresh, standalone Android application project.

## Project configuration

- Application ID: `com.personal.aivideostudio`
- Language: Kotlin
- Build system: Gradle with Android Gradle Plugin
- Minimum SDK: 26
- Compile SDK: 35
- Target SDK: 35
- UI foundation: AMOLED black, portrait orientation, edge-to-edge safe insets
- Accessibility foundation: 48dp minimum touch target, TalkBack announcements, and optional haptic feedback

## Build

Use JDK 17 and Gradle 8.9 or a compatible Gradle 8.x release:

```bash
gradle --no-daemon :app:assembleDebug :app:testDebugUnitTest
```

The GitHub Actions workflow builds the debug APK on pushes and pull requests.

This repository is the independent source for Vision Craft Studio. It does not depend on another application repository.
