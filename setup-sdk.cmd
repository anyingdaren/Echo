@echo off
rem ==============================================================
rem  Echo 环境搭建（不装 Android Studio，只要 ~250 MB）
rem  做的事：
rem    1. 下 Android build-tools 35 + platform-35（dl.google.com，约 124 MB）
rem    2. 展开成标准 SDK 目录 D:\SpeekEnglish\sdk
rem    3. 下 Gradle 8.9（腾讯镜像，约 130 MB）并解压到 tools\gradle-8.9
rem    4. 补 licenses 文件，避免 AGP 反复要授权
rem  跑完就可以用 build.cmd 了。
rem ==============================================================
setlocal

set "ROOT=%~dp0"
set "SDK=%ROOT%sdk"
set "DL=%ROOT%dl"

if not exist "%DL%" mkdir "%DL%"

echo [1/4] 下载 SDK 组件
if not exist "%DL%\build-tools_r35.zip" (
  curl -L --fail --retry 3 --http1.1 -o "%DL%\build-tools_r35.zip" https://dl.google.com/android/repository/build-tools_r35_windows.zip
)
if not exist "%DL%\platform-35.zip" (
  curl -L --fail --retry 3 --http1.1 -o "%DL%\platform-35.zip" https://dl.google.com/android/repository/platform-35_r02.zip
)

echo [2/4] 展开到 %SDK%
if not exist "%SDK%\platforms\android-35\android.jar" (
  powershell -NoProfile -Command "Expand-Archive -Force '%DL%\platform-35.zip' '%SDK%\platforms'"
)
if not exist "%SDK%\build-tools\35.0.0\aapt2.exe" (
  powershell -NoProfile -Command "Expand-Archive -Force '%DL%\build-tools_r35.zip' '%TEMP%\bt'"
  if not exist "%SDK%\build-tools\35.0.0" mkdir "%SDK%\build-tools\35.0.0"
  xcopy /E /I /Y "%TEMP%\bt\android-15\*" "%SDK%\build-tools\35.0.0\" >nul
  rmdir /S /Q "%TEMP%\bt"
)

echo [3/4] 下载并解压 Gradle 8.9（官方源国内常不可达，用腾讯镜像）
if not exist "%ROOT%tools\gradle-8.9\bin\gradle.bat" (
  if not exist "%DL%\gradle-8.9-bin.zip" (
    curl -L --fail --retry 3 --http1.1 -o "%DL%\gradle-8.9-bin.zip" https://mirrors.cloud.tencent.com/gradle/gradle-8.9-bin.zip
  )
  powershell -NoProfile -Command "Expand-Archive -Force '%DL%\gradle-8.9-bin.zip' '%ROOT%tools'"
)

echo [4/4] 写 licenses（避免 AGP 要求交互式授权）
if not exist "%SDK%\licenses" mkdir "%SDK%\licenses"
> "%SDK%\licenses\android-sdk-license" echo 24333f8a63b6825ea9c5514f83c2829b004d1fee
>> "%SDK%\licenses\android-sdk-license" echo d56f5187479451eabf01fb78af6dfcb131a6481e
> "%SDK%\licenses\android-sdk-preview-license" echo 84831b9409646a918e30573bab4c9c91346d8abd

echo.
echo 完成。现在可以跑：  build.cmd
echo 注：adb 需要单独放；若本机已有 platform-tools，把路径加到 PATH 或用 build.cmd installDebug。
