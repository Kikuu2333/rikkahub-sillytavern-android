#!/usr/bin/env bash
set -euo pipefail
./gradlew "$@" -PhdU3aEmulator=true -Prikkahub.enableFirebase=false -x :web:buildWebUi \
  --max-workers=2 --console=plain --stacktrace --build-cache \
  -Pkotlin.compiler.execution.strategy=in-process \
  '-Dorg.gradle.jvmargs=-Xmx8g -XX:MaxMetaspaceSize=1536m'
