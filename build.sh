#!/bin/bash
set -eu
cd "$(dirname "$0")"
if [[ -d .sdk/amazon-corretto-17.jdk/Contents/Home ]]; then
  export JAVA_HOME="$PWD/.sdk/amazon-corretto-17.jdk/Contents/Home"
fi
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
if [[ -d .sdk/android-35 && -d .sdk/android-15 ]]; then
  platform="$PWD/.sdk/android-35"
  tools="$PWD/.sdk/android-15"
else
  sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
  platform="$sdk/platforms/android-35"
  tools="$sdk/build-tools/${BUILD_TOOLS_VERSION:-35.0.0}"
fi
export PATH="$tools:$PATH"
jar="$platform/android.jar"
car="$platform/optional/android.car.jar"
if [[ ! -f "$jar" || ! -f "$car" || ! -x "$tools/aapt2" ]]; then
  echo "Configure ANDROID_HOME com a plataforma Android 35 e Build Tools (ver README)." >&2
  exit 1
fi
src=src
manifest=AndroidManifest.xml
out=build/PainelAuto.apk
if [[ ${1:-} == diag ]]; then
  [[ -d diag ]] || { echo "Diagnóstico local ausente." >&2; exit 1; }
  src=diag
  manifest=diag/AndroidManifest.xml
  out=build/NagoyaDiagnostico.apk
elif [[ ! -s offline/sp.bin || ! -s offline/cidades.tsv ]]; then
  echo "Gere o mapa primeiro. Consulte offline/README.md." >&2
  exit 1
fi
mkdir -p build
work=$(mktemp -d build/run.XXXXXX)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes" "$work/api"
# Assinaturas do firmware ficam fora do APK.
javac --release 8 -d "$work/api" compileOnly/imotor/*.java
javac --release 8 -classpath "$work/api:$jar:$car" -d "$work"/classes "$src"/*.java
if [[ ${1:-} == test ]]; then
  suite=()
  for file in tests/*Test.java; do
    if grep -q '^package br.com.painel.auto;' "$file"; then suite+=("$file"); fi
  done
  cpTests="$work/classes:$work/api:$jar:$car"
  javac --release 8 -classpath "$cpTests" -d "$work/classes" "${suite[@]}"
  for file in "${suite[@]}"; do
    name=${file##*/}
    java -ea -cp "$cpTests" "br.com.painel.auto.${name%.java}" offline/sp.bin offline/cidades.tsv
  done
  echo "${#suite[@]} testes concluídos."
  exit 0
fi
d8 --classpath "$work/api" --lib "$jar" --lib "$car" --min-api 23 --output "$work" "$work"/classes/br/com/painel/*/*.class
aapt2 compile --dir "$src/res" -o "$work/res.zip"
aapt2 link "$work/res.zip" -I "$jar" --manifest "$manifest" -o "$work"/base.apk
zip -jq "$work"/base.apk "$work"/classes.dex
if [[ $src == src ]]; then
  mkdir "$work/assets"
  mkdir "$work/assets/bootlogos"
  cp bootlogos/*.png "$work/assets/bootlogos/"
  cp src/assets/*.png "$work/assets/"
  cp offline/sp.bin offline/cidades.tsv "$work/assets/"
  (cd "$work" && zip -0q base.apk assets/sp.bin assets/cidades.tsv assets/*.png assets/bootlogos/*.png)
fi
zipalign -f 4 "$work"/base.apk "$work"/aligned.apk
if [ ! -f debug.jks ]; then
 keytool -genkeypair -keystore debug.jks -alias debug -storepass android -keypass android -keyalg RSA -validity 10000 -dname CN=Debug
fi
apksigner sign --ks debug.jks --ks-pass pass:android --out "$out" "$work"/aligned.apk
apksigner verify --verbose "$out"
