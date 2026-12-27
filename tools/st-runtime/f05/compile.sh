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
java -Xmx3g -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -jvm-target 11 -no-stdlib -no-reflect -nowarn \
 -Xplugin="$F05_LIB/kotlin-serialization-compiler-plugin-embeddable-2.4.21.jar" -cp "$cp" -d "$F05_OUT" \
 $a/data/ai/transformers/ThinkTagTransformer.kt $a/ui/components/message/ChatMessageCot.kt $a/utils/Json.kt $a/data/repository/NodeIntegrity.kt app/src/test/java/me/rerere/rikkahub/data/ai/CustomThoughtTest.kt \
 common/src/{main,test}/java/me/rerere/common/novelai/*.kt ai/src/test/java/me/rerere/ai/provider/providers/{novelai,claude,google,openai,chatgpt}/*Test.kt \
 $a/data/ai/CustomThought{Parser,Request}.kt $a/data/model/CustomThoughtSettings.kt $a/utils/SurrogateUtils.kt \
 "$s"/*.kt $d/*.kt $i/core/{Usage,MessageRole,Reasoning,Tool}.kt $i/ui/*.kt \
 $i/provider/{ProviderSetting,Provider,ProviderQuota,Model,QuotaQueryRunner,AccountCredentialProvider}.kt $i/provider/stream/*.kt $i/registry/*.kt \
 $i/provider/providers/{AccountAuth,ProviderMessageUtils,openai/*,novelai/NovelAIProvider,claude/*,google/*,google/vertex/*,chatgpt/*}.kt \
 $i/util/{RequestLog,KeyRoulette,Json,Request,Serializer,ErrorParser}.kt $http/{Request,Json,sse/*}.kt \
 $a/data/sync/PendingRestore.kt app/src/test/java/me/rerere/rikkahub/{data/sync/PendingRestoreTest,service/ConversationSessionTest,service/ConversationSessionDraftTest}.kt \
 app/src/test/java/me/rerere/rikkahub/capability/DataLossPreventionTest.kt $a/service/{ConversationSession,ConversationSessionManager,MessageQueue}.kt $a/data/model/{GenerationType,Conversation,Persona}.kt \
 $a/data/ai/{GenerationLoop,ToolApprovalPolicy,PromptDebugCache,transformers/Transformer,prompts/SystemPromptAssembler}.kt \
 $a/data/st/preset/SpresetJsRuntime.kt $r/PromptEjs.kt $a/data/st/macro/*.kt $r/{TavernVariableStore,LegacyMessageData,RuntimeBinding,ScriptButtons,TavernChatJson,TavernMessageVisibility,MessageFlush,TavernMessageData,TavernEvents,InjectedPromptStore,InjectionDocument,DynamicPrompts,GenerationHook*}.kt $t/*.kt
