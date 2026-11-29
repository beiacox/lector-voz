#!/bin/bash
# Ejecuta Gradle para Lector Voz.
#   ./gw.sh assembleRelease        → APK firmado en dist/
#   ./gw.sh instalar               → compila e instala en el teléfono conectado por ADB
# Usa JAVA_HOME / GRADLE_USER_HOME si están definidos; si no, el JDK 21 y la caché de Gradle que ya
# hay en apps/ffmpeg-android/.tools (así no hace falta descargar nada).
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"
FF="$ROOT/../../ffmpeg-android/.tools"
export JAVA_HOME="${JAVA_HOME:-$(ls -d "$FF"/jdk-21* 2>/dev/null | head -1)}"
[ -d "$FF/gradle-home" ] && export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$FF/gradle-home}"
[ -n "$JAVA_HOME" ] || unset JAVA_HOME
[ -f "$ROOT/local.properties" ] || echo "sdk.dir=${ANDROID_HOME:-$HOME/Android/Sdk}" > "$ROOT/local.properties"
# El AAR de sherpa-onnx (52 MB) no se versiona: se descarga de GitHub la primera vez.
AAR="$ROOT/app/libs/sherpa-onnx-2.0.3.aar"
if [ ! -s "$AAR" ]; then
  mkdir -p "$ROOT/app/libs"
  echo "Descargando sherpa-onnx 2.0.3…"
  curl -fL -o "$AAR.part" https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar && mv "$AAR.part" "$AAR"
fi
T="${TMPDIR:-$ROOT/.tmp}"; mkdir -p "$T"
OPTS=(-Pkotlin.compiler.execution.strategy=in-process "-Dorg.gradle.jvmargs=-Xmx3g -Djava.io.tmpdir=$T" "-Djava.io.tmpdir=$T")
if [ -n "$HTTPS_PROXY" ]; then   # proxy del sandbox de Claude (si existe)
  P="${HTTPS_PROXY#http://}"; CRED="${P%@*}"; HP="${P#*@}"; PP="${HP##*:}"; PP="${PP%/}"
  for s in http https; do OPTS+=("-D$s.proxyHost=${HP%%:*}" "-D$s.proxyPort=$PP" "-D$s.proxyUser=${CRED%%:*}" "-D$s.proxyPassword=${CRED#*:}"); done
  OPTS+=("-Djdk.http.auth.tunneling.disabledSchemes=" "-Dhttp.nonProxyHosts=localhost|127.0.0.1")
fi
if [ "$1" = "instalar" ]; then
  shift
  "$ROOT/gradlew" -p "$ROOT" "${OPTS[@]}" assembleRelease "$@"
  adb install -r "$ROOT"/dist/lector-voz-*.apk
  exit 0
fi
exec "$ROOT/gradlew" -p "$ROOT" "${OPTS[@]}" "$@"
