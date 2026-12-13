# Echo 一键引导脚本（Windows PowerShell）
#
# 用法：在 EchoApp 目录下执行
#   powershell -ExecutionPolicy Bypass -File scripts\bootstrap.ps1
#
# 这个脚本会做三件事（全部是"下载现成文件"，不需要 NDK、不需要编译 C++）：
#   1. sherpa-onnx 预编译 .so  -> app/src/main/jniLibs/arm64-v8a/
#   2. sherpa-onnx Kotlin API  -> app/src/main/java/com/k2fsa/sherpa/onnx/
#   3. 语音模型（SenseVoice + Piper）-> app/src/main/assets/models/
#
# 全部完成后，用 Android Studio 打开 EchoApp 直接 Run 即可。

$ErrorActionPreference = "Stop"

$SHERPA_VER = "v1.13.4"

$root    = Split-Path -Parent $PSScriptRoot
$jniOut  = Join-Path $root "app\src\main\jniLibs\arm64-v8a"
$ktOut   = Join-Path $root "app\src\main\java\com\k2fsa\sherpa\onnx"
$mdlOut  = Join-Path $root "app\src\main\assets\models"
$tmp     = Join-Path $env:TEMP "echo-bootstrap"

New-Item -ItemType Directory -Force -Path $jniOut, $ktOut, $mdlOut, $tmp | Out-Null

function Fetch($url, $dest) {
    if (Test-Path $dest) { Write-Host "    已存在，跳过：$(Split-Path -Leaf $dest)"; return }
    & curl.exe -L --fail --retry 3 --progress-bar -o $dest $url
    if ($LASTEXITCODE -ne 0) { throw "下载失败：$url" }
}

function Expand-TarBz2($archive, $into) {
    New-Item -ItemType Directory -Force -Path $into | Out-Null
    & tar.exe -xjf $archive -C $into
    if ($LASTEXITCODE -ne 0) { throw "解压失败：$archive" }
}

# ============ 1. 引擎 .so ============
Write-Host "[1/3] sherpa-onnx 引擎（arm64-v8a，约 30 MB）" -ForegroundColor Cyan
if (-not (Test-Path (Join-Path $jniOut "libsherpa-onnx-jni.so"))) {
    $tar = Join-Path $tmp "sherpa-android.tar.bz2"
    Fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/$SHERPA_VER/sherpa-onnx-$SHERPA_VER-android.tar.bz2" $tar
    $out = Join-Path $tmp "sherpa"
    Expand-TarBz2 $tar $out
    Copy-Item (Join-Path $out "jniLibs\arm64-v8a\*.so") $jniOut -Force
    Write-Host "    已放入 4 个 .so"
} else {
    Write-Host "    已存在，跳过"
}

# ============ 2. Kotlin API 源码 ============
# 官方不发 AAR，Kotlin 侧就是这 22 个文件，直接拷进工程当源码编译。
Write-Host "[2/3] sherpa-onnx Kotlin API（22 个 .kt，约 130 KB）" -ForegroundColor Cyan
$ktFiles = @(
    "AudioTagging.kt", "DenoisedAudio.kt", "FeatureConfig.kt", "HomophoneReplacerConfig.kt",
    "KeywordSpotter.kt", "OfflinePunctuation.kt", "OfflineRecognizer.kt",
    "OfflineSpeakerDiarization.kt", "OfflineSpeechDenoiser.kt", "OfflineStream.kt",
    "OnlinePunctuation.kt", "OnlineRecognizer.kt", "OnlineSpeechDenoiser.kt", "OnlineStream.kt",
    "QnnConfig.kt", "Speaker.kt", "SpeakerEmbeddingExtractorConfig.kt",
    "SpokenLanguageIdentification.kt", "Tts.kt", "Vad.kt", "VersionInfo.kt", "WaveReader.kt"
)
$baseKt = "https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/$SHERPA_VER/sherpa-onnx/kotlin-api"
$need = $ktFiles | Where-Object { -not (Test-Path (Join-Path $ktOut $_)) }
if ($need.Count -eq 0) {
    Write-Host "    已存在，跳过"
} else {
    foreach ($f in $need) {
        $dest = Join-Path $ktOut $f
        & curl.exe -sL --fail --retry 2 -o $dest "$baseKt/$f"
        if ($LASTEXITCODE -ne 0) { throw "下载失败：$f（检查网络或改用 git clone 方式，见 README）" }
    }
    Write-Host "    已放入 $($need.Count) 个 .kt"
}

# ============ 3. 模型 ============
# SenseVoice 官方包里同时有 fp32(894MB) 和 int8(228MB)，只要 int8。
Write-Host "[3/3] 语音模型" -ForegroundColor Cyan

Write-Host "  - SenseVoice int8（中英日韩粤混说，228 MB）"
$asrOut = Join-Path $mdlOut "sensevoice"
if (-not (Test-Path (Join-Path $asrOut "model.int8.onnx"))) {
    $tar = Join-Path $tmp "sensevoice.tar.bz2"
    Fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17.tar.bz2" $tar
    Write-Host "    解压（压缩包约 1 GB，解压后只取 int8，其余丢弃）…"
    $out = Join-Path $tmp "asr"
    Expand-TarBz2 $tar $out
    $src = Get-ChildItem $out -Directory | Select-Object -First 1
    New-Item -ItemType Directory -Force -Path $asrOut | Out-Null
    Copy-Item (Join-Path $src.FullName "model.int8.onnx") $asrOut -Force
    Copy-Item (Join-Path $src.FullName "tokens.txt")      $asrOut -Force
    Remove-Item $out -Recurse -Force
    Remove-Item $tar -Force
} else { Write-Host "    已存在，跳过" }

Write-Host "  - Piper en_US-lessac-medium（英文播报，63 MB）"
$ttsOut = Join-Path $mdlOut "piper"
if (-not (Test-Path (Join-Path $ttsOut "model.onnx"))) {
    $tar = Join-Path $tmp "piper.tar.bz2"
    Fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2" $tar
    $out = Join-Path $tmp "tts"
    Expand-TarBz2 $tar $out
    $src = Get-ChildItem $out -Directory | Select-Object -First 1
    New-Item -ItemType Directory -Force -Path $ttsOut | Out-Null
    # 官方文件名是 en_US-lessac-medium.onnx，工程里统一叫 model.onnx
    $onnx = Get-ChildItem $src.FullName -File -Filter "*.onnx" | Select-Object -First 1
    Copy-Item $onnx.FullName (Join-Path $ttsOut "model.onnx") -Force
    Copy-Item (Join-Path $src.FullName "tokens.txt") $ttsOut -Force
    Copy-Item (Join-Path $src.FullName "espeak-ng-data") $ttsOut -Recurse -Force
    Remove-Item $out -Recurse -Force
    Remove-Item $tar -Force
} else { Write-Host "    已存在，跳过" }

# ============ 汇总 ============
function Size($p) {
    if (-not (Test-Path $p)) { return 0 }
    return [math]::Round(((Get-ChildItem $p -Recurse -File | Measure-Object Length -Sum).Sum / 1MB), 1)
}
Write-Host ""
Write-Host "全部就绪。" -ForegroundColor Green
Write-Host ("  引擎 .so   {0,7} MB" -f (Size $jniOut))
Write-Host ("  模型       {0,7} MB" -f (Size $mdlOut))
Write-Host ("  Kotlin API {0,7} MB" -f (Size $ktOut))
Write-Host ""
Write-Host "下一步：Android Studio 打开 EchoApp -> Sync -> Run。"
