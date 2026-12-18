#!/usr/bin/env bash
# Standalone JVM, no Android or Gradle. Run from repo root, provide jars via F05_LIB.
set -eu
d=tools/st-runtime/f05
s=$d/stubs
a=app/src/main/java/me/rerere/rikkahub
r=$a/data/st/runtime
t=app/src/test/java/me/rerere/rikkahub/data/st/runtime
i=ai/src/main/java/me/rerere/ai
http=common/src/main/java/me/rerere/common/http
cp=$(echo "$F05_LIB"/*.jar | tr ' ' :)
shopt -s nullglob
java -Xmx3g -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn \
 -Xplugin="$F05_LIB/kotlin-serialization-compiler-plugin-embeddable-2.4.21.jar" -cp "$cp" -d "$F05_OUT" \
 "$s"/*.kt $d/*.kt $i/core/{Usage,MessageRole,Reasoning,Tool}.kt $i/ui/*.kt \
 $i/provider/{ProviderSetting,Provider,ProviderQuota,Model}.kt $i/provider/stream/*.kt $i/registry/*.kt \
 $i/provider/providers/{ProviderMessageUtils,openai/{ChatCompletions*,OpenAIImpl}}.kt \
 $i/util/{KeyRoulette,Json,Request,Serializer,ErrorParser}.kt $http/{Request,Json,sse/*}.kt \
 $a/service/{ConversationSession,MessageQueue}.kt $a/data/model/{GenerationType,Conversation,Persona}.kt \
 $a/data/ai/{GenerationLoop,ToolApprovalPolicy,PromptDebugCache,transformers/Transformer,prompts/SystemPromptAssembler}.kt \
 $r/{LegacyMessageData,RuntimeBinding,TavernChatJson,TavernMessageVisibility,MessageFlush,TavernMessageData,TavernEvents,GenerationHook*}.kt $t/*.kt
