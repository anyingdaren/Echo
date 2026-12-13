@echo off
rem ==============================================================
rem  Echo 构建入口（不依赖 Android Studio，也不需要全局装 Gradle）
rem  用法：
rem     build.cmd                   -> 打 debug APK
rem     build.cmd assembleRelease   -> 打 release APK
rem     build.cmd clean             -> 清理
rem     build.cmd installDebug      -> 直接装到连着的手机
rem ==============================================================
setlocal

set "ROOT=%~dp0"
set "JAVA_HOME=D:\develop\JAVA17"
set "ANDROID_HOME=%ROOT%sdk"
set "ANDROID_SDK_ROOT=%ROOT%sdk"
rem 所有 Gradle 缓存、依赖、发行版都留在 D 盘，不污染 C:\Users\...
set "GRADLE_USER_HOME=%ROOT%gradle-home"
set "PATH=%JAVA_HOME%\bin;%ROOT%sdk\build-tools\35.0.0;%ROOT%sdk\platform-tools;%PATH%"

if not exist "%ANDROID_HOME%\platforms\android-35\android.jar" (
  echo [X] 找不到 Android SDK：%ANDROID_HOME%\platforms\android-35\android.jar
  echo     先跑一次  setup-sdk.cmd
  exit /b 1
)

cd /d "%ROOT%EchoApp"

if "%~1"=="" (set "TASK=assembleDebug") else (set "TASK=%*")

rem 优先用 tools 里已解压的 Gradle 8.9（省掉 wrapper 再下一次 130 MB）
if exist "%ROOT%tools\gradle-8.9\bin\gradle.bat" (
  call "%ROOT%tools\gradle-8.9\bin\gradle.bat" %TASK%
) else (
  call gradlew.bat %TASK%
)

if errorlevel 1 (
  echo.
  echo [X] 构建失败，日志见上。
  exit /b 1
)

echo.
echo [OK] APK:
echo      %ROOT%EchoApp\app\build\outputs\apk\debug\app-debug.apk

