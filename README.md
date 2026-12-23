# CudBox for Android

Исходники нативного Android-клиента CudBox (Kotlin, Jetpack Compose).
Подробности, возможности и инструкция по сборке — в
[`apps/android/README.md`](apps/android/README.md).

## Сборка

Нужны JDK 17/21, Android SDK Platform 35 и Build Tools 34.0.0.

```powershell
cd apps/android
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assemblePerformance :app:testDebugUnitTest :app:lintPerformance
```

APK: `apps/android/app/build/outputs/apk/performance/app-performance.apk`.
CI-сборка — `.github/workflows/android.yml`.

Сервер по умолчанию — `https://my-cudbox.cv`.

## Лицензия

Исходный код опубликован для ознакомления; лицензия не предоставлена —
все права защищены.
