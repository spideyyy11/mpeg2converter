# MPEG-2 Converter (Android)

Converts any video to MPEG-2 (360p, qscale 3, 24-30 fps) with FFmpeg. Output is an .mpg file.

## Build without installing anything (GitHub)
1. Create a free GitHub account and a new repository.
2. Upload every file from this folder (keep the .github folder).
3. Open the Actions tab, run "Build APK", then download "Mpeg2Converter-apk" from the finished run.
4. Unzip it and install app-debug.apk (allow "install unknown apps").

## Build in Android Studio
Open this folder, wait for Gradle sync, then Build > Build APK(s).

## If the FFmpeg dependency fails
The original FFmpegKit was retired in 2025, so the line in app/build.gradle.kts points to a
community build. If it does not resolve, replace it with another maintained fork
(for example dev.ffmpegkit-maintained:ffmpeg:6.0.3, arm64 only). The code uses the
com.arthenica.ffmpegkit API, which those forks keep.
