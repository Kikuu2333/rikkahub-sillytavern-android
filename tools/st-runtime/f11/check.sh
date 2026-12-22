#!/usr/bin/env bash
# Standalone Compose compilation. Use an isolated cache, never an app build directory.
set -eu
: "${F05_LIB:?}" "${F05_OUT:?}" "${F11_LIB:?}"
mkdir -p "$F11_LIB"
(
    cd "$F11_LIB"
    for a in runtime/runtime runtime/runtime-saveable ui/ui ui/ui-unit ui/ui-graphics ui/ui-text ui/ui-geometry \
             foundation/foundation foundation/foundation-layout animation/animation animation/animation-core material3/material3; do
        v=1.12.1
        if [[ $a == material3* ]]; then v=1.5.0-beta01; fi
        name=${a##*/}-android
        if ! test -s "$name.jar"; then
            curl -fsSL --retry 2 "https://dl.google.com/dl/android/maven2/androidx/compose/$a-android/$v/$name-$v.aar" -o "$name.aar"
            unzip -p "$name.aar" classes.jar >"$name.jar"
        fi
    done
    maven=https://repo.maven.apache.org/maven2
    plugin=kotlin-compose-compiler-plugin-embeddable
    test -s compiler.jar || curl -fsSL "$maven/org/jetbrains/kotlin/$plugin/2.4.21/$plugin-2.4.21.jar" -o compiler.jar
    test -s android.jar || curl -fsSL "$maven/com/google/android/android/4.1.1.4/android-4.1.1.4.jar" -o android.jar
)
out=$(mktemp -d)
a=app/src/main/java/me/rerere/rikkahub
cp=$(echo "$F11_LIB"/*.jar "$F05_LIB"/*.jar "$F05_OUT" | tr ' ' :)
java -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -jvm-target 17 -no-stdlib -no-reflect \
    -cp "$cp" -Xfriend-paths="$F05_OUT" -Xplugin="$F11_LIB/compiler.jar" -d "$out/viewer.jar" \
    "$a"/ui/pages/chat/Variable{Viewer,Snapshot}.kt "$a/utils/LocalizedText.kt" tools/st-runtime/f11/Probe.kt
for phase in save restart; do
    java -cp "$out/viewer.jar:$cp" me.rerere.rikkahub.ui.pages.chat.ProbeKt "$out" "$phase"
done
