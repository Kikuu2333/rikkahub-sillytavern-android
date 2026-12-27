#!/usr/bin/env bash
# Only for the standalone tests. Use an isolated directory outside the checkout.
set -eu
mkdir -p "${F05_LIB:?Set F05_LIB to a dedicated jar directory}"
cd "$F05_LIB"
download() {
    local name=$2-$3.jar
    test -s "$name" || curl -fsSL --retry 2 "https://repo.maven.apache.org/maven2/$1/$2/$3/$name" -o "$name"
}
for k in compiler-embeddable serialization-compiler-plugin-embeddable stdlib script-runtime daemon-embeddable; do download org/jetbrains/kotlin kotlin-$k 2.4.21; done
download org/jetbrains/kotlin kotlin-reflect 2.4.21
download io/github/dokar3 quickjs-kt-jvm 1.0.15
download org/jetbrains annotations 26.0.2
download org/jetbrains/kotlinx kotlinx-coroutines-core-jvm 1.11.0
download org/jetbrains/kotlinx kotlinx-datetime-jvm 0.8.0
for k in json core; do download org/jetbrains/kotlinx kotlinx-serialization-$k-jvm 1.11.0; done
download junit junit 4.13.2
download org/hamcrest hamcrest-core 1.3
download org/json json 20250517
download com/squareup/okhttp3 okhttp-jvm 5.5.0
download com/squareup/okhttp3 okhttp-sse 5.5.0
download com/squareup/okio okio-jvm 3.17.0
download org/apache/commons commons-text 1.13.1
download org/apache/commons commons-lang3 3.17.0
download org/xerial sqlite-jdbc 3.49.1.0
download org/jetbrains/kotlinx kotlinx-coroutines-test-jvm 1.11.0
