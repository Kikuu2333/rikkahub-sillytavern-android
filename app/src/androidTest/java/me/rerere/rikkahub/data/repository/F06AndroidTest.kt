package me.rerere.rikkahub.data.repository

import android.util.Log
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.st.runtime.*
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager as RuntimeHost
import me.rerere.rikkahub.data.st.runtime.InjectedPromptStore as Store
import me.rerere.rikkahub.service.ChatService
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.net.ServerSocket
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class F06AndroidTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(value:String) { Log.i("HD-U3A","F06 $value") }
    private suspend fun js(code:String):String {
        val result=RuntimeHost.evaluateJsProbe("(()=>{try{$code}catch(e){return 'ERROR:'+String(e)}})()")
        check(result!=null && "ERROR:" !in result) { "WebView: $result" }
        return result
    }

    private suspend fun bind(chat:String, actor:String):GenerationHooks {
        u3Emulator()
        withContext(Dispatchers.Main) {
            RuntimeHost.setActiveConversation(chat,actor)
            RuntimeHost.ensureStarted(context)
        }
        withTimeout(60000) {
            while (TavernEvents.host?.hooks==null || !RuntimeHost.isBootReady) delay(100)
        }
        val hooks=checkNotNull(TavernEvents.host?.hooks)
        check(hooks.injections.matches(chat,actor))
        js("window.probe06=()=>{};SillyTavern.getContext().eventSource.on('GENERATION_AFTER_COMMANDS',probe06)")
        withTimeout(30000) { while (!hooks.injections.listening) delay(100) }
        js("SillyTavern.getContext().eventSource.removeListener('GENERATION_AFTER_COMMANDS',probe06)")
        log("bound $chat webview="+WebView.getCurrentWebViewPackage()?.versionName)
        return hooks
    }

    @Test fun bridgeAndWindows() = runBlocking<Unit>(Dispatchers.IO) {
        val chat=Uuid.random().toString()
        val hooks=bind(chat,"actor")
        val doc=hooks.injections
        suspend fun start()=DynamicPrompts.start(chat,"actor",hooks,"normal")
        repeat(10) { check(start()==null && doc.pendingCount==0) }
        withContext(Dispatchers.Main) {
            val view=WebView(context)
            val panel=RuntimeHost.TavernJsBridge(view,true)
            check(panel.openTavernEvents(panel.getRuntimeGeneration()).isEmpty())
            check(panel.openInjectionFrame(hooks.key).isNullOrEmpty())
            view.destroy()
        }
        js("""
          window.frame06=document.createElement('iframe')
          document.body.appendChild(frame06)
          const w=frame06.contentWindow
          __rikkaInstallFrameApi(w)
          w.injectPrompts([{id:'a',content:'a'}])
          w.TavernHelper.injectPrompts([{id:'b',content:'b'}])
          w.TavernHelper._bind._injectPrompts([{id:'c',content:'c'}])
          window.stale06=w.injectPrompts
        """)
        check(Store.claim(chat,doc).map{it.key.id}==listOf("a","b","c"))
        check(js("frame06.contentWindow.__rikkaDisposeInjections();frame06.remove();try{stale06([{id:'late'}])}catch(e){return true}")=="true")
        check(Store.claim(chat,doc).isEmpty())
        js("""
          window.ev06='GENERATION_AFTER_COMMANDS'
          eventSource06=SillyTavern.getContext().eventSource
          eventSource06.once(ev06,async()=>{
            injectPrompts([{id:'x',content:'old'},{id:'gone'}])
            await new Promise(r=>setTimeout(r,60))
            uninjectPrompts(['gone'])
            TavernHelper.injectPrompts([{id:'x',content:'new',should_scan:true,filter:async()=>true}])
          })
        """.replace("eventSource06=", "window.eventSource06="))
        check(doc.listening)
        start()!!.use { check(it.scan=="new") }
        check(Store.claim(chat,doc).single().prompt.content=="new")
        js("""
          eventSource06.once(ev06,()=>{
            SillyTavern.getContext().setExtensionPrompt('staged06','mirror',1,0)
            const f=document.createElement('iframe')
            document.body.appendChild(f)
            __rikkaInstallFrameApi(f.contentWindow)
            f.contentWindow.injectPrompts([{id:'invalid',filter:()=>true}])
            f.contentWindow.__rikkaDisposeInjections()
            f.remove()
          })
        """)
        check(runCatching{start()}.exceptionOrNull() is CancellationException)
        check(Store.claim(chat,doc).single().key.id=="x")
        log("iframe aliases, panel rejection, async batch and invalid frame OK. rejected mirror="+
            js("return !!SillyTavern.getContext().extensionPrompts.staged06"))
        check(js("return !!SillyTavern.getContext().extensionPrompts.staged06")=="false")
        js("""
          eventSource06.once(ev06,()=>{
            const ctx=SillyTavern.getContext()
            ctx.setExtensionPrompt('accepted06','yes',1,0)
            window.private06=!ctx.extensionPrompts.accepted06
          })
        """)
        start()!!.close()
        check(js("return private06 && SillyTavern.getContext().extensionPrompts.accepted06?.value==='yes'")=="true")
        js("uninjectPrompts(['accepted06'])")
        js("eventSource06.once(ev06,()=>{injectPrompts([{id:'partial'}]);throw Error('fixture')})")
        check(runCatching{start()}.isFailure)
        js("eventSource06.once(ev06,async()=>{injectPrompts([{id:'timeout'}]); await new Promise(r=>window.end06=r);injectPrompts([{id:'late'}])})")
        check(runCatching{start()}.isFailure)
        js("end06()")
        delay(150)
        check(doc.pendingCount==0 && Store.claim(chat,doc).single().key.id=="x")
        bind(Uuid.random().toString(),"actor")
        check(js("return !SillyTavern.getContext().extensionPrompts.accepted06")=="true")
        log("listener failure + timeout atomic, private until commit, cleared on switch")
    }

    @Test fun filters() = runBlocking<Unit>(Dispatchers.IO) {
        val chat=Uuid.random().toString()
        val a=bind(chat,"actor")
        suspend fun sample(host:GenerationHooks) =
            DynamicPrompts.start(chat,"actor",host,"normal")!!.use { it.scan }
        js("""
          window.count06=0
          injectPrompts([()=>true,async()=>true,()=>false,async()=>false,()=>{throw Error()},
            async()=>{count06++;await new Promise(r=>window.release06=r)
              try{window.injectPrompts([{id:'leak'}])}catch(e){}
              try{window.uninjectPrompts(['0'])}catch(e){}
              return true}
          ].map((filter,i)=>({id:String(i),filter,content:'K'+i,should_scan:true})))
        """)
        check(sample(a)=="K0\nK1")
        check(sample(a)=="K0\nK1" && js("return count06")=="1")
        js("release06()")
        delay(150)
        check(Store.claim(chat,a.injections).size==6 && Store.claim(chat,a.injections).first().key.id=="0")
        js("uninjectPrompts(['5'])")
        for (back in listOf(false,true)) {
            val current=checkNotNull(TavernEvents.host?.hooks)
            js("""
              injectPrompts([{id:'expired',filter:async()=>{
                await new Promise(r=>window.release06=r)
                window.injectPrompts([{id:'leak'}]);return true
              }}])
            """)
            DynamicPrompts.start(current.injections.chat,"actor",current,"normal")?.close()
            val b=bind(Uuid.random().toString(),"actor")
            val target=if(back) bind(chat,"actor") else b
            js("release06()")
            delay(100)
            check(Store.claim(target.injections.chat,target.injections).isEmpty())
            log("late switch back=$back store empty")
        }
        val fresh=checkNotNull(TavernEvents.host?.hooks)
        js("injectPrompts([{id:'never',filter:()=>new Promise(()=>{})}])")
        repeat(2) { check(sample(fresh)=="") }
        check(js("try{injectPrompts([{id:'unsafe'}])}catch(e){return true}")=="true")
        withContext(Dispatchers.Main) {
            val field=RuntimeHost.javaClass.getDeclaredField("webView").apply { isAccessible=true }
            (field.get(RuntimeHost) as WebView).reload()
        }
        withTimeout(45000) {
            while(TavernEvents.host?.hooks===fresh || TavernEvents.host?.hooks==null) delay(100)
        }
        val rebuilt=bind(chat,"actor")
        js("injectPrompts([{id:'fresh',content:'rebuilt',should_scan:true}])")
        check(sample(rebuilt)=="rebuilt")
        log("timed filters, next turn, never, reload OK")
    }

    private class Loopback : java.io.Closeable {
        @Volatile var next="normal"
        val calls=CopyOnWriteArrayList<String>()
        val socket=ServerSocket(0,10,InetAddress.getByName("127.0.0.1"))
        val url="http://127.0.0.1:${socket.localPort}/v1"
        init {
            thread(isDaemon=true) {
                while(!socket.isClosed) {
                    val client=runCatching { socket.accept() }.getOrNull() ?: break
                    client.use {
                        it.soTimeout=10000
                        val stream=it.getInputStream().buffered()
                        fun line()=buildString {
                            while(true) {
                                val c=stream.read()
                                check(c>=0)
                                if(c==10) break
                                if(c!=13) append(c.toChar())
                            }
                        }
                        val headers=generateSequence { line().takeIf { it.isNotEmpty() } }.toList()
                        val length=headers.find { h->h.startsWith("Content-Length:",true) }
                            ?.substringAfter(':')?.trim()?.toInt()
                        val bytes=java.io.ByteArrayOutputStream()
                        fun read(n:Int) { repeat(n) { bytes.write(stream.read()) } }
                        if(length!=null) read(length) else while(true) {
                            val size=line().substringBefore(';').toInt(16)
                            if(size==0) break
                            read(size)
                            line()
                        }
                        val body=bytes.toString("UTF-8")
                        calls.add(body)
                        val sse=JSONObject(body).optBoolean("stream")
                        val action=next
                        next="normal"
                        if(action=="retry") return@use
                        if(action=="fail") {
                            it.getOutputStream().write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            return@use
                        }
                        val message=if(action=="approval")
                            """{"role":"assistant","content":null,"tool_calls":[{"id":"call06","type":"function","function":{"name":"ask_user","arguments":"{}"}}]}"""
                        else if(action=="extend") """{"role":"assistant","content":"EXTEND06"}"""
                        else """{"role":"assistant","content":"ANSWER06"}"""
                        val result=if(sse) """data: {"id":"test","created":1,"model":"probe","object":"chat.completion.chunk","choices":[{"index":0,"delta":$message,"finish_reason":"stop"}]}

data: [DONE]

""" else """{"id":"test","model":"probe","created":1,"object":"chat.completion","choices":[{"index":0,"message":$message,"finish_reason":"stop"}]}"""
                        val payload=if(action=="approval") result.replace("stop","tool_calls") else result
                        val type=if(sse) "text/event-stream" else "application/json"
                        it.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${payload.length}\r\nConnection: close\r\n\r\n"+payload).toByteArray())
                    }
                }
            }
        }
        override fun close()=socket.close()
    }

    private fun AppDatabase.fts(key:String)=openHelper.writableDatabase.query(
        "SELECT message_id,text FROM message_fts WHERE conversation_id=? ORDER BY message_id",arrayOf(key)
    ).use { c -> buildList { while(c.moveToNext()) add(c.getString(0) to c.getString(1)) } }

    @Test fun httpRoom() = compare(false)
    @Test fun sseRoom() = compare(true)

    private fun compare(stream:Boolean)=runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val graph=GlobalContext.get()
        val db=graph.get<AppDatabase>()
        val repo=graph.get<ConversationRepository>()
        val service=graph.get<ChatService>()
        val settings=graph.get<SettingsStore>()
        val old=settings.awaitLoaded()
        val model=Model(modelId="probe",displayName="probe")
        fun entry(key:String,value:String)=PromptInjection.RegexInjection(keywords=listOf(key),content=value)
        val book=Lorebook(entries=listOf(entry("SCAN06PLAYER","HIT06"),entry("BOTH06","BOTHHIT06"),
            entry("HIT06","CHAIN06"),entry("ONLY06","BAD06"),entry("NONE06","BAD06"),
            entry("SCAN06PLAYER","BAD06").copy(scanDepth=0)))
        val actor=Assistant(name="Alice",systemPrompt="MAIN06 {{lastUserMessage}} {{lastCharMessage}} {{allchatrange}}",
            chatModelId=model.id,streamOutput=stream,enableMemory=false,enableAutoMemoryExtract=false,
            localTools=emptyList(),lorebookIds=setOf(book.id))
        val history=listOf(MessageNode(messages=listOf(UIMessage.assistant("other"),UIMessage.assistant("REPLY")
            .copy(mvuData="""{"stat":7}""",mvuRevision=7)),selectIndex=1),
            MessageNode(messages=listOf(UIMessage.user("PLAYER"))))
        val summaries=mutableListOf<List<String>>()
        Loopback().use { server ->
            val provider=ProviderSetting.OpenAI(name="offline",apiKey="fixture",baseUrl=server.url,models=listOf(model))
            settings.update(old.copy(providers=listOf(provider),chatModelId=model.id,assistantId=actor.id,
                assistants=listOf(actor),enableAutoTitle=false,enableSuggestion=false,lorebooks=listOf(book),
                worldInfoRecursive=true,authorNoteEnabled=true,authorNote="NOTE06",authorNoteDepth=1))
            withTimeout(15000) { settings.settingsFlow.first { it.chatModelId==model.id } }
            try {
                for (dynamic in listOf(false,true)) {
                    val input=Conversation(assistantId=actor.id,title="test",messageNodes=history)
                    val id=input.id
                    val key=id.toString()
                    repo.insertConversation(input)
                    service.addConversationReference(id)
                    service.initializeConversation(id)
                    val hooks=bind(key,actor.id.toString())
                    val page=TavernInbox(key) {}
                    val token=page.open()
                    TavernEvents.page=page
                    val rows=db.messageNodeDao().getNodesOfConversation(key)
                    val fts=db.fts(key)
                    val before=settings.settingsFlow.value.macroChatVariables
                    js("""
                        window.hook06=0
                        window.filter06=0
                        window.after06=0
                        SillyTavern.getContext().eventSource.once('chat_completion_prompt_ready',d=>{
                            window.hook06++;window.saw06=JSON.stringify(d.chat).includes('BOTH06')
                        })
                    """)
                    if(dynamic) {
                        Store.command(key,"same",Store.InjectedPrompt("same","chat",1,"assistant","CMD06",false,true))
                        js("""
                            SillyTavern.getContext().eventSource.once('GENERATION_AFTER_COMMANDS',async()=>{
                                after06++
                                await Promise.resolve()
                                injectPrompts([
                                  {id:'same',content:'ONLY06 {{lastUserMessage}}',role:'user'},
                                  {id:'b',content:'BOTH06 {{char}} {{incvar::x}}',should_scan:true,
                                     filter:async()=>{filter06++;return true}},
                                  {id:'s',content:'SCAN06{{lastUserMessage}}',position:'none',should_scan:true},
                                  {id:'n',content:'NONE06',position:'none'},
                                  {id:'p',content:'PRE06',position:'before'},
                                  {id:'a',content:'POST06',position:'after'}
                                ],{once:true})
                            })
                        """)
                    }
                    val count=server.calls.size
                    service.triggerGeneration(id)
                    withTimeout(65000) { while(service.isGenerating(id)) delay(100) }
                    val events=generateSequence { page.take(token).takeUnless { it=="null" } }
                        .map { JSONObject(it).getString("name") }.toList()
                    val saved=checkNotNull(repo.getConversationById(id))
                    val final=db.messageNodeDao().getNodesOfConversation(key)
                    val index=db.fts(key)
                    val calls=server.calls.drop(count)
                    log("stream=$stream dynamic=$dynamic calls=${calls.size} events=$events rows=${final.size} fts=${index.size}")
                    check(final.take(2)==rows && final.size==3 && index.containsAll(fts) && fts.isNotEmpty())
                    check(saved.messageNodes.take(2)==history && saved.messageNodes.last().currentMessage.toText()=="ANSWER06")
                    check(index.any { it.second.contains("ANSWER06") })
                    repeat(2) {
                        val reopened=AppDatabaseFactory.create(context)
                        try {
                            check(reopened.messageNodeDao().getNodesOfConversation(key)==final && reopened.fts(key)==index)
                        } finally { reopened.close() }
                    }
                    check(settings.settingsFlow.value.macroChatVariables==before)
                    check(events==listOf("generation_started","message_received","generation_ended"))
                    summaries.add(events)
                    log("raw history ids=${rows.map{it.id}} branches=${history.flatMap{it.messages}.map{it.id}} selection=1,0 revision=7 reopened OK")
                    val request=JSONObject(calls.single())
                    val messages=request.getJSONArray("messages").toString()
                    val jsCounts=js("return [hook06,after06,filter06,window.saw06]")
                    val markers=listOf("PRE06","MAIN06","POST06","NOTE06","CMD06","ONLY06","BOTH06","HIT06","CHAIN06")
                    log("projection=$jsCounts wire="+markers.associateWith { messages.indexOf(it) })
                    check("MAIN06 PLAYER REPLY" in messages && "NOTE06" in messages)
                    check(request.optBoolean("stream")==stream)
                    check(Store.claim(key,hooks.injections).isEmpty())
                    if(dynamic) {
                        check(jsCounts.startsWith("[1,1,1,"))
                        check("ONLY06 PLAYER" in messages && "BOTH06 Alice" in messages)
                        check(markers.all { it in messages } && messages.indexOf("PRE06")<messages.indexOf("MAIN06"))
                        check(messages.indexOf("MAIN06")<messages.indexOf("POST06"))
                        check(listOf("SCAN06PLAYER","BAD06","NONE06").none { it in messages })
                    } else check("BOTH06" !in messages && "CMD06" !in messages)
                    service.removeConversationReference(id)
                    TavernEvents.page=null
                    repo.deleteConversation(saved)
                }
                check(summaries[0]==summaries[1])
            } finally {
                TavernEvents.page=null
                settings.update(old)
            }
        }
    }
    @Test fun turns() {
        val control=lifecycle("control")
        val injected=lifecycle("turns")
        check(control==injected)
    }
    @Test fun approval() { lifecycle("approval") }
    @Test fun pendingSwitch() { lifecycle("switch") }
    @Test fun stopPending() { lifecycle("stop") }
    @Test fun commandApproval() { lifecycle("commands") }
    @Test fun rejectAndRetry() { lifecycle("retry") }
    @Test fun rejectedRequest() { lifecycle("fail") }

    private fun lifecycle(mode:String):String=runBlocking(Dispatchers.IO) {
        u3Emulator()
        val graph=GlobalContext.get()
        val repo=graph.get<ConversationRepository>()
        val service=graph.get<ChatService>()
        val settings=graph.get<SettingsStore>()
        val old=settings.awaitLoaded()
        val model=Model(modelId="probe",displayName="probe",abilities=listOf(me.rerere.ai.provider.ModelAbility.TOOL))
        val actor=Assistant(name="Alice",systemPrompt="MAIN06",chatModelId=model.id,streamOutput=false,
            enableMemory=false,enableAutoMemoryExtract=false,
            localTools=listOf(me.rerere.rikkahub.data.ai.tools.LocalToolOption.AskUser))
        val input=Conversation(assistantId=actor.id,title=mode,messageNodes=listOf(
            MessageNode(messages=listOf(UIMessage.user("PLAYER")))))
        val id=input.id
        val key=id.toString()
        Loopback().use { server ->
            val provider=ProviderSetting.OpenAI(name="offline",apiKey="fixture",baseUrl=server.url,models=listOf(model))
            settings.update(old.copy(providers=listOf(provider),chatModelId=model.id,assistantId=actor.id,
                assistants=listOf(actor),enableAutoTitle=false,enableSuggestion=false))
            withTimeout(15000) { settings.settingsFlow.first { it.chatModelId==model.id } }
            try {
                repo.insertConversation(input)
                val vm=withContext(Dispatchers.Main) {
                    graph.get<me.rerere.rikkahub.ui.pages.chat.ChatVM> { org.koin.core.parameter.parametersOf(key) }
                }
                withTimeout(20000) { vm.conversationReady.first { it } }
                val hooks=bind(key,actor.id.toString())
                val host=me.rerere.rikkahub.ui.pages.chat.buildChatSlashHost(context,vm)
                fun command(content:String) {
                    me.rerere.rikkahub.data.st.script.StSlashExecutor.execute(
                        "/inject id=same position=chat depth=0 role=system once=true $content",host)
                    check(Store.commands(key).single().let { it.once && it.content==content })
                }
                fun tail()=service.getConversationFlow(id).value.messageNodes.last().currentMessage
                suspend fun join() {
                    withTimeout(60000) { while(service.isGenerating(id)) delay(80) }
                    log("$mode requests=${server.calls.size} pending=${tail().getTools().any{it.isPending}} commands=${Store.commands(key).size}")
                }
                val manager=service.javaClass.getDeclaredField("sessionManager").apply{isAccessible=true}.get(service)
                    as me.rerere.rikkahub.service.ConversationSessionManager
                fun parked():Boolean {
                    val p=checkNotNull(manager.get(id)).pendingInjections
                    return p.javaClass.getDeclaredField("paused").apply{isAccessible=true}.get(p)!=null
                }
                if(mode!="control") command("COMMAND06")
                if(mode!="commands" && mode!="control") js("""
                    window.calls06=0
                    injectPrompts([{id:'same',content:'ACTIVE06 {{lastUserMessage}}',filter:async()=>{calls06++;return true}},
                        {id:'false',content:'NO06',filter:()=>false}],{once:true})
                """)
                server.next=when(mode) {
                    "turns","control"->"normal"
                    "retry","fail"->mode
                    else->"approval"
                }
                service.triggerGeneration(id)
                join()
                check(server.calls.isNotEmpty())
                fun checkBodies() {
                    for (raw in server.calls) {
                        check(raw.split("COMMAND06").size==2 && "NO06" !in raw)
                        if(mode!="commands" && mode!="control") check(raw.split("ACTIVE06 PLAYER").size==2)
                    }
                }
                if(mode!="control") checkBodies()
                if(mode!="commands" && mode!="control") check(js("return calls06")=="1")
                when(mode) {
                    "turns","control"->{
                        check(tail().toText()=="ANSWER06")
                        if(mode!="control") command("REGEN06")
                        service.regenerateAtMessage(id,tail())
                        join()
                        check(server.calls.size==2 && ("REGEN06" in server.calls.last())==(mode!="control"))
                        val prior=tail()
                        check(prior.toText()=="ANSWER06")
                        if(mode!="control") command("CONT06")
                        server.next="extend"
                        service.continueGeneration(id)
                        join()
                        check(server.calls.size==3 && ("CONT06" in server.calls.last())==(mode!="control"))
                        val result=tail()
                        log("$mode continuation="+result.toText().replace("\n","/")+" parts="+result.parts.size)
                        check(result.id==prior.id && result.parts.dropLast(1)==prior.parts)
                        check(result.toText().split("EXTEND06").size==2 && result.toText().endsWith("EXTEND06"))
                        check(repo.getConversationById(id)!!.messageNodes.last().currentMessage.let { it.id==result.id && it.parts==result.parts && it.mvuData==result.mvuData && it.mvuRevision==result.mvuRevision })
                    }
                    "retry"->check(server.calls.size>=2 && tail().toText()=="ANSWER06")
                    "fail"->check(tail().toText()!="ANSWER06")
                    else->{
                        check(parked() && tail().getTools().single().isPending)
                        service.handleToolApproval(id,"unrelated",true,answer="wrong")
                        join()
                        check(parked() && server.calls.size==1)
                        if(mode=="stop") service.stopGeneration(id)
                        else {
                            if(mode=="switch" || mode=="commands") bind(Uuid.random().toString(),actor.id.toString())
                            if(mode=="approval") {
                                command("NEXT06")
                                js("injectPrompts([{id:'same',content:'LATER06'}])")
                            }
                            service.handleToolApproval(id,"call06",true,answer="choice06")
                            join()
                            if(mode=="switch") check(server.calls.size==1)
                            else {
                                check(server.calls.size==2)
                                checkBodies()
                                check("choice06" in server.calls.last() && "call06" in server.calls.last())
                                val result=tail()
                                log("$mode response="+result.toText().replace("\n","/")+" tools="+result.getTools().size)
                                check(result.parts.filterIsInstance<UIMessagePart.Text>().joinToString(""){it.text}=="ANSWER06")
                                val tool=result.getTools().single()
                                check(tool.toolCallId=="call06" && tool.isExecuted && tool.output.single()==UIMessagePart.Text("choice06"))
                                check(repo.getConversationById(id)!!.messageNodes.last().currentMessage.let { it.id==result.id && it.parts==result.parts && it.mvuData==result.mvuData && it.mvuRevision==result.mvuRevision })
                            }
                        }
                    }
                }
                check(!parked())
                if(mode=="approval") {
                    check(js("return calls06")=="1")
                    check(Store.commands(key).single().content=="NEXT06")
                    check(Store.claim(key,hooks.injections).any { it.prompt.content=="LATER06" })
                    check("NEXT06" !in server.calls.last() && "LATER06" !in server.calls.last())
                } else check(Store.commands(key).isEmpty())
                log("lifecycle OK $mode")
                tail().toText()
            } finally {
                Store.clearCommands(key)
                settings.update(old)
            }
        }
    }
}
