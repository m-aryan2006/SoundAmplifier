# 🎧 SoundAmplifier

**A lightweight Android Sound Amplifier and Audio Recorder.**

SoundAmplifier is an Android application designed to amplify live microphone audio and record sound simultaneously. It is being developed with compatibility for older Android devices, starting from Android 5.0 (Lollipop).

## ✨ Features

- 🎙️ Live microphone audio amplification.
- 🔊 Adjustable amplification level (1x–10x).
- ⏺️ Record original microphone audio.
- 🎚️ Record amplified audio separately.
- ⏸️ Pause and resume recording.
- 💾 Save recordings in WAV format.
- 📂 View saved recordings inside the application.
- ▶️ Play saved recordings.
- ✏️ Rename recordings.
- 🗑️ Delete recordings.
- 📤 Share recordings.
- 📍 Display the recording storage location.

## 🛠️ Technologies Used

- Java
- XML
- Android SDK
- Android AudioRecord API
- Android AudioTrack API
- Android MediaPlayer API
- AndroidX Core
- Gradle

## 📱 Compatibility

| Requirement | Details |
|---|---|
| Minimum Android Version | Android 5.0 (Lollipop) |
| Minimum SDK | API 21 |
| Target SDK | API 28 |
| Programming Language | Java |
| UI Design | XML |
| Build System | Gradle |
| Java Version | JDK 17 |

**Note:** Actual audio performance and device compatibility may vary. Test on your Android device before relying on the application.

## 📁 Project Structure

```text
SoundAmplifier/
│
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── java/
│   │       │   └── com/
│   │       │       └── aryan/
│   │       │           └── soundamplifier/
│   │       │               └── MainActivity.java
│   │       │
│   │       ├── res/
│   │       │   ├── layout/
│   │       │   │   └── activity_main.xml
│   │       │   │
│   │       │   ├── values/
│   │       │   │   └── styles.xml
│   │       │   │
│   │       │   └── xml/
│   │       │       └── file_paths.xml
│   │       │
│   │       └── AndroidManifest.xml
│   │
│   └── build.gradle
│
├── gradle/
│   └── wrapper/
│
├── .gitignore
├── build.gradle
├── gradle.properties
├── gradlew
├── gradlew.bat
├── settings.gradle
└── README.md
```

## 🚀 Getting Started

### 1. Clone the Repository

```bash
git clone https://github.com/m-aryan2006/SoundAmplifier.git
```

### 2. Open the Project

```bash
cd SoundAmplifier
```

You can open this project using:

- Visual Studio Code
- GitHub Codespaces
- Android Studio

### 3. Requirements

Make sure you have:

- JDK 17
- Android SDK
- Android SDK Platform 36
- Android Build Tools
- Gradle wrapper included in the repository

### 4. Enable AndroidX

Open `gradle.properties` and make sure it contains:

```properties
android.useAndroidX=true
android.enableJetifier=true
```

### 5. Build the APK

On Linux or GitHub Codespaces:

```bash
chmod +x gradlew
./gradlew assembleDebug
```

On Windows:

```bash
gradlew.bat assembleDebug
```

### 6. Find the APK

After a successful build, the debug APK will be generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 📲 Install on Android 5.0

1. Build the APK using the instructions above.
2. Download `app-debug.apk` to your computer.
3. Transfer the APK to your Android phone.
4. Open the APK using your phone's file manager.
5. Allow installation from unknown sources if Android asks.
6. Install the application.
7. Open SoundAmplifier.
8. Grant microphone permission when requested.

**Important:** Connect headphones before enabling live amplification to reduce feedback and unwanted audio noise.

## 🎙️ How to Use

1. Open SoundAmplifier.
2. Connect your headphones.
3. Press **Start Amplifier**.
4. Adjust the gain slider to control amplification.
5. Press **Start Recording** to record both original and amplified audio.
6. Use **Pause** to temporarily pause recording.
7. Resume recording whenever required.
8. Press **Save** to finish and save the recordings.
9. Find your saved recordings in the recordings section.
10. Play, rename, share or delete recordings as needed.

## 💾 Recording Storage

Recordings are saved in WAV format.

The default external app-specific storage location is:

```text
Android/data/com.aryan.soundamplifier/files/Music/SoundAmplifier/
```

If external app-specific storage is unavailable, the application uses internal app storage:

```text
/data/data/com.aryan.soundamplifier/files/SoundAmplifier/
```

The exact active storage path is displayed inside the application.

**Note:** Android may delete app-specific files when the application is uninstalled. Share or back up important recordings before uninstalling.

## 🐛 Troubleshooting

### AndroidX Error

If you encounter:

```text
Configuration contains AndroidX dependencies,
but android.useAndroidX is not enabled.
```

Add the following to `gradle.properties`:

```properties
android.useAndroidX=true
android.enableJetifier=true
```

### XML Resource Compilation Error

If `file_paths.xml` reports an XML parsing error, make sure the XML declaration is the first line:

```xml
<?xml version="1.0" encoding="utf-8"?>
```

### Clean and Rebuild

```bash
./gradlew clean
./gradlew assembleDebug
```

### Check Gradle Version

```bash
./gradlew --version
```

## 🔒 Permissions

The application requires microphone permission to capture live audio.

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO"/>
```

## ⚠️ Limitations

- Audio amplification depends on the phone's microphone and audio hardware.
- High gain levels can introduce distortion.
- Headphones are recommended to avoid audio feedback.
- This application does not guarantee professional-grade noise cancellation.
- Compatibility should be tested on individual Android devices.

## 🤝 Contributing

Contributions, bug reports and feature suggestions are welcome.

1. Fork this repository.
2. Create a new branch.
3. Make your changes.
4. Commit your changes.
5. Open a Pull Request.

## 📄 License

This project is currently under development. A formal open-source license can be added when one is selected.

---

**Made with ❤️ by Aryan**

GitHub: [@m-aryan2006](https://github.com/m-aryan2006)