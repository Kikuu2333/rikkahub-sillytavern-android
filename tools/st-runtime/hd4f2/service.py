# Compile the service entry and its actual output handling on the F10 classpath.
# Substitute Android resources, tool/config lookup and Room only in the fixture.
for name in ['CitationMarkerTransformer.kt','ThinkTagTransformer.kt']:
    put(name,read(b/name))
service = read(root/'service/ChatService.kt')
entry = between(service, '    fun continueGeneration(', '    // ---- 生成你的发言草稿')
regen = between(service, '    fun regenerateAtMessage(', '    // ---- 处理工具调用审批')
generate = between(service, '    suspend fun generateForAssistant(', '    // ---- 压缩对话历史')
def stub(code, start, stop, body):
    return code.replace(between(code,start,stop),body+'\n')
generate = stub(generate,'        val model =','        val messages =','        val model = Model(modelId="probe")')
generate = stub(generate,'        // MCP 工具','        generationLoop.generateText(', '')
generate = stub(generate,'            conversationModeInjectionIds =','            outputTransformers = when','')
# Inject cancellation after collection, before the service attempts its append.
generate = generate.replace('        return result','        FinishProbe.atAppend()\n        return result')
entry = stub(entry,'                if (lastAssistantIndex < 0)', '                val targetNode', '                val assistant = actor')
entry = entry.replace('title = context.getString(R.string.error_title_send_message)','title = "continue"')
regen = stub(regen,'                if (message.role == MessageRole.USER)', '                    if (regenerateAssistantMsg)', '                run {')
regen = regen.replace('title = context.getString(R.string.error_title_regenerate_message)','title = "regenerate"')
put('Service.kt',read(here.parent/'hd4f2/service.kt.in')+entry+regen+generate+'}\n')
