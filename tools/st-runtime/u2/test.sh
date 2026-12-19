#!/usr/bin/env bash
set -eu
cp="${F05_OUT:?}:${F05_LIB:?}/*"
java -cp "$cp" org.junit.runner.JUnitCore me.rerere.rikkahub.data.st.runtime.{RuntimeBindingTest,TavernMessageDataTest,TavernEventsTest,GenerationHooksTest}
java -cp "$cp" org.junit.runner.JUnitCore me.rerere.rikkahub.capability.DataLossPreventionTest
tests=(common/src/test/java/me/rerere/common/novelai/*Test.kt ai/src/test/java/me/rerere/ai/provider/providers/{novelai,claude,google,openai,chatgpt}/*Test.kt)
classes=()
for test in "${tests[@]}"; do
  name=${test#*/src/test/java/}
  name=${name%.kt}
  classes+=("${name//\//.}")
done
java -cp "$cp" org.junit.runner.JUnitCore me.rerere.rikkahub.data.ai.CustomThoughtTest "${classes[@]}"
java -cp "$cp" org.junit.runner.JUnitCore me.rerere.rikkahub.{data.sync.PendingRestoreTest,service.ConversationSessionTest,service.ConversationSessionDraftTest}
out=$(mktemp -d)
trap 'rm -f "$out/registry.jar"; rmdir "$out"' EXIT
jars=$(echo "$F05_LIB"/*.jar | tr ' ' :)
java -cp "$jars" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn \
  -cp "$F05_OUT:$jars" -Xfriend-paths="$F05_OUT" -d "$out/registry.jar" \
  tools/st-runtime/u2/CodexModelTest.kt ai/src/test/java/me/rerere/ai/registry/ModelRegistryTest.kt
java -cp "$out/registry.jar:$cp" org.junit.runner.JUnitCore fixture.CodexModelTest me.rerere.ai.registry.ModelRegistryTest
