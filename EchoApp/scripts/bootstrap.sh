#!/usr/bin/env bash
# Echo 一键引导脚本（macOS / Linux / Git Bash）
# 用法：在 EchoApp 目录下执行  bash scripts/bootstrap.sh
set -euo pipefail

SHERPA_VER="v1.13.4"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
KT="$ROOT/app/src/main/java/com/k2fsa/sherpa/onnx"
MDL="$ROOT/app/src/main/assets/models"
TMP="${TMPDIR:-/tmp}/echo-bootstrap"

mkdir -p "$JNI" "$KT" "$MDL" "$TMP"

fetch() { # url dest
  [ -f "$2" ] && { echo "    已存在：$(basename "$2")"; return; }
  curl -L --fail --retry 3 -# -o "$2" "$1"
}

# ---------- 1. 引擎 .so ----------
echo "[1/3] sherpa-onnx 引擎（arm64-v8a）"
if [ ! -f "$JNI/libsherpa-onnx-jni.so" ]; then
  fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/$SHERPA_VER/sherpa-onnx-$SHERPA_VER-android.tar.bz2" "$TMP/sherpa.tar.bz2"
  rm -rf "$TMP/sherpa" && mkdir -p "$TMP/sherpa"
  tar -xjf "$TMP/sherpa.tar.bz2" -C "$TMP/sherpa"
  cp "$TMP/sherpa/jniLibs/arm64-v8a/"*.so "$JNI/"
  echo "    已放入 4 个 .so"
else
  echo "    已存在，跳过"
fi

# ---------- 2. Kotlin API ----------
echo "[2/3] sherpa-onnx Kotlin API"
KT_FILES="AudioTagging.kt DenoisedAudio.kt FeatureConfig.kt HomophoneReplacerConfig.kt \
KeywordSpotter.kt OfflinePunctuation.kt OfflineRecognizer.kt OfflineSpeakerDiarization.kt \
OfflineSpeechDenoiser.kt OfflineStream.kt OnlinePunctuation.kt OnlineRecognizer.kt \
OnlineSpeechDenoiser.kt OnlineStream.kt QnnConfig.kt Speaker.kt \
SpeakerEmbeddingExtractorConfig.kt SpokenLanguageIdentification.kt Tts.kt Vad.kt \
VersionInfo.kt WaveReader.kt"
BASE_KT="https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/$SHERPA_VER/sherpa-onnx/kotlin-api"
for f in $KT_FILES; do
  [ -f "$KT/$f" ] || curl -sL --fail --retry 2 -o "$KT/$f" "$BASE_KT/$f"
done
echo "    $(ls "$KT"/*.kt | wc -l | tr -d ' ') 个 .kt"

# ---------- 3. 模型 ----------
echo "[3/3] 语音模型"

ASR="$MDL/sensevoice"
if [ ! -f "$ASR/model.int8.onnx" ]; then
  echo "  - SenseVoice int8（228 MB，压缩包约 1 GB）"
  fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17.tar.bz2" "$TMP/sensevoice.tar.bz2"
  rm -rf "$TMP/asr" && mkdir -p "$TMP/asr" "$ASR"
  tar -xjf "$TMP/sensevoice.tar.bz2" -C "$TMP/asr"
  SRC="$(find "$TMP/asr" -maxdepth 1 -type d ! -path "$TMP/asr" | head -1)"
  cp "$SRC/model.int8.onnx" "$SRC/tokens.txt" "$ASR/"
  rm -rf "$TMP/asr" "$TMP/sensevoice.tar.bz2"
else
  echo "  - SenseVoice 已存在，跳过"
fi

TTS="$MDL/piper"
if [ ! -f "$TTS/model.onnx" ]; then
  echo "  - Piper en_US-lessac-medium（63 MB）"
  fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2" "$TMP/piper.tar.bz2"
  rm -rf "$TMP/tts" && mkdir -p "$TMP/tts" "$TTS"
  tar -xjf "$TMP/piper.tar.bz2" -C "$TMP/tts"
  SRC="$(find "$TMP/tts" -maxdepth 1 -type d ! -path "$TMP/tts" | head -1)"
  cp "$(find "$SRC" -maxdepth 1 -name '*.onnx' | head -1)" "$TTS/model.onnx"
  cp "$SRC/tokens.txt" "$TTS/"
  cp -r "$SRC/espeak-ng-data" "$TTS/"
  rm -rf "$TMP/tts" "$TMP/piper.tar.bz2"
else
  echo "  - Piper 已存在，跳过"
fi

echo ""
echo "全部就绪。"
echo "  引擎 $(du -sm "$JNI" | cut -f1) MB / 模型 $(du -sm "$MDL" | cut -f1) MB"
echo "下一步：Android Studio 打开 EchoApp -> Sync -> Run。"
