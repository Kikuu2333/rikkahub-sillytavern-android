#!/bin/bash
# Run from repository root with the F05 standalone classpath.
set -eu
out=$(mktemp -d)
app=app/src/main/java/me/rerere/rikkahub
d=tools/st-runtime
sed '/^\/\/ Synchronous bridge/,$d' "$d/f05/ProviderProbe.kt" > "$out/Messages.kt"
cat "$d/hd4f2/messages.kt.in" >> "$out/Messages.kt"
java -cp "$MVU_TEST_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn \
  -Xfriend-paths="$F05_OUT" -cp "$MVU_TEST_CP" -d "$out" "$out/Messages.kt" \
  "$app/data/ai/transformers/Transformer.kt" "$app/data/st/runtime/PanelDraft.kt" "$d/hd4f2/DraftTest.kt" \
  "$app/data/ai/GenerationLoop.kt" "$app/service/ConversationSession.kt" "$app/data/st/runtime/TavernEvents.kt"
java -cp "$out:$MVU_TEST_CP" me.rerere.rikkahub.data.st.runtime.DraftTestKt
java -cp "$out:$MVU_TEST_CP" fixture.MessagesKt
