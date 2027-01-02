package me.rerere.rikkahub.ui.pages.chat

import me.rerere.rikkahub.data.ai.transformers.MessageRegexes
import me.rerere.rikkahub.data.st.regex.RegexStage

import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import android.net.Uri
import me.rerere.ai.provider.ModelAbility
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import me.rerere.ui.toast.ToastType
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.Menu03
import me.rerere.hugeicons.stroke.MessageAdd01
import me.rerere.hugeicons.stroke.Telephone
import me.rerere.hugeicons.stroke.Video01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.transformers.visualTransforms
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.ai.core.MessageRole
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.getAssistantOf
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.hasMaterialBorder
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getSelectedASRProvider
import me.rerere.rikkahub.data.datastore.getSelectedTTSProvider
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.FrontendCardMode
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.data.st.extensions.buildRuntimeExtensionsJson
import me.rerere.rikkahub.data.st.extensions.listExtensions
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager
import me.rerere.rikkahub.ui.components.richtext.LocalPanelRoute
import me.rerere.rikkahub.ui.components.richtext.PanelRoute
import me.rerere.rikkahub.data.st.runtime.buildCharacterJson
import me.rerere.rikkahub.data.st.runtime.buildLorebookJson
import me.rerere.rikkahub.data.st.runtime.buildTavernChatJson
import me.rerere.rikkahub.data.st.runtime.projectGreetings
import me.rerere.rikkahub.data.st.runtime.buildTavernScriptsJson
import me.rerere.rikkahub.data.st.runtime.buildWorldNamesJson
import me.rerere.rikkahub.data.st.script.StSlashExecutor
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.ui.components.ai.ChatAttachmentPickerActions
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.message.ChatMessageActionsSheet
import me.rerere.rikkahub.ui.components.message.ChatMessageCopySheet
import me.rerere.rikkahub.ui.components.message.LanguageSelectionDialog
import me.rerere.rikkahub.ui.components.ui.ErrorCardsDisplay
import me.rerere.rikkahub.ui.components.ui.ImagePreviewDialog
import me.rerere.rikkahub.ui.components.richtext.buildMarkdownPreviewHtml
import me.rerere.rikkahub.ui.components.richtext.findFencedHtmlDocument
import me.rerere.rikkahub.ui.components.richtext.splitCardSegments
import me.rerere.ui.webview.WebViewContentCache
import me.rerere.rikkahub.ui.components.ai.FilesPicker
import me.rerere.rikkahub.ui.components.ai.SearchMode
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.components.ai.applyMacroVarSlash
import me.rerere.rikkahub.ui.components.ai.completion.WorkspaceCompletionProvider
import me.rerere.rikkahub.ui.components.ai.rememberChatAttachmentPickerActions
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.rikkahub.utils.removeBracketedContent
import me.rerere.rikkahub.utils.extractQuotedContentAsText
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.hooks.EditStateContent
import me.rerere.rikkahub.ui.hooks.useEditState
import me.rerere.rikkahub.utils.base64Decode
import me.rerere.rikkahub.utils.navigateToChatPage
import me.rerere.ai.ui.isEmptyInputMessage
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null) {
    val vm: ChatVM = koinViewModel(
        parameters = {
            parametersOf(id.toString())
        }
    )
    val filesManager: FilesManager = koinInject()
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 新会话发出首条消息前跟随抽屉选中的文件夹；等初始化落到真实助手后再判一次
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = LocalContext.current as ComponentActivity)
    val selectedFolderId by drawerVm.selectedFolderId.collectAsStateWithLifecycle()
    LaunchedEffect(selectedFolderId, conversation.newConversation, conversation.assistantId) {
        vm.updateDraftFolder(selectedFolderId)
    }

    // 兼容模式下消息区由 WebView 消费滑动，抽屉手势必须让位
    val webViewChat = remember(setting, conversation) { resolveFrontendCardMode(setting, conversation) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    // 玻璃/半透明材质下抽屉底色是半透明的，默认黑色 scrim 会从底下透出来毁掉玻璃感
    val drawerScrimColor =
        if (LocalMaterialMode.current.hasMaterialBorder) Color.Transparent
        else DrawerDefaults.scrimColor
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Handle back press when drawer is open
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch {
            drawerState.close()
        }
    }

    // Clear input focus so popup transitions cannot reopen the keyboard.
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            focusManager.clearFocus(force = true)
            softwareKeyboardController?.hide()
        }
    }

    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    // 进入大屏（永久抽屉）模式时重置抽屉状态为关闭，
    LaunchedEffect(isBigScreen) {
        if (isBigScreen && drawerState.isOpen) {
            drawerState.close()
        }
    }

    val startVoiceMode = rememberVoiceModeStarter(vm, setting)

    val inputState = vm.inputState

    // 初始化输入状态（处理传入的 files 和 text 参数）
    LaunchedEffect(files, text) {
        if (files.isNotEmpty()) {
            val localFiles = filesManager.createChatFilesByContents(files)
            val contentTypes = files.mapNotNull { file ->
                filesManager.getFileMimeType(file)
            }
            val parts = buildList {
                localFiles.forEachIndexed { index, file ->
                    val type = contentTypes.getOrNull(index)
                    if (type?.startsWith("image/") == true) {
                        add(UIMessagePart.Image(url = file.toString()))
                    } else if (type?.startsWith("video/") == true) {
                        add(UIMessagePart.Video(url = file.toString()))
                    } else if (type?.startsWith("audio/") == true) {
                        add(UIMessagePart.Audio(url = file.toString()))
                    }
                }
            }
            inputState.messageContent = parts
        }
        text?.base64Decode()?.let { decodedText ->
            if (decodedText.isNotEmpty()) {
                inputState.setMessageText(decodedText)
            }
        }
    }

    val chatListState = rememberLazyListState()
    LaunchedEffect(nodeId, conversation.messageNodes.size) {
        if (!vm.chatListInitialized && conversation.messageNodes.isNotEmpty()) {
            if (nodeId != null) {
                val index = conversation.messageNodes.indexOfFirst { it.id == nodeId }
                if (index >= 0) {
                    chatListState.scrollToItem(index)
                }
            } else {
                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
            }
            vm.chatListInitialized = true
        }
    }

    // 开场白选择器：新对话且有多条开场白时自动弹出
    var showGreetingPicker by rememberSaveable { mutableStateOf(false) }
    var greetingPicked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(conversation.newConversation, setting.assistants, setting.assistantId) {
        if (conversation.newConversation && !greetingPicked) {
            val assistant = setting.getAssistantById(conversation.assistantId)
                ?: setting.getCurrentAssistant()
            val tav = assistant?.tavernData
            val allGreetings = listOfNotNull(tav?.firstMessage?.takeIf { it.isNotBlank() }) +
                (tav?.alternateGreetings?.filter { it.isNotBlank() } ?: emptyList())
            if (allGreetings.size > 1) {
                showGreetingPicker = true
            }
        }
    }

    if (showGreetingPicker && !greetingPicked) {
        val assistant = setting.getAssistantById(conversation.assistantId)
            ?: setting.getCurrentAssistant()
        val tav = assistant?.tavernData
        val allGreetings = listOfNotNull(tav?.firstMessage?.takeIf { it.isNotBlank() }) +
            (tav?.alternateGreetings?.filter { it.isNotBlank() } ?: emptyList())

        GreetingPickerDialog(
            greetings = allGreetings,
            currentGreeting = assistant?.presetMessages
                ?.firstOrNull { it.role == me.rerere.ai.core.MessageRole.ASSISTANT }
                ?.toText() ?: "",
            onSelect = { position, greeting ->
                val node = conversation.messageNodes.firstOrNull()?.projectGreetings(0, tav?.alternateGreetings.orEmpty())
                val index = if (tav?.firstMessage.isNullOrBlank()) position + 1 else position
                val swipe = node?.messages?.getOrNull(index)
                scope.launch {
                    // 开场白里的宏（{{user}} 等）在此替换，避免界面显示原文
                    val message = UIMessage.assistant(greeting)
                    val processed = assistant?.let {
                        MessageRegexes(setting, it, conversation.modeInjectionIds, conversation.id)
                            .parts(message.parts, message.role, RegexStage.PERSIST, greetingContext = context)
                    } ?: message.parts
                    if (node != null && swipe != null) {
                        vm.selectGreeting(node.id, swipe.id, processed)
                    } else if (node == null && conversation.messageNodes.isEmpty()) {
                        vm.updateConversation(conversation.updateCurrentMessages(listOf(message.copy(parts = processed))))
                    }
                }
                greetingPicked = true
                showGreetingPicker = false
            },
            onDismiss = {
                greetingPicked = true
                showGreetingPicker = false
            },
        )
    }

    when {
        isBigScreen -> {
            PermanentNavigationDrawer(
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting,
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    assistant = assistant,
                    currentChatModel = currentChatModel,
                    bigScreen = true,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
        }

        else -> {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = drawerScrimColor,
                gesturesEnabled = !webViewChat || drawerState.isOpen,
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting,
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    assistant = assistant,
                    currentChatModel = currentChatModel,
                    bigScreen = false,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
        }
    }
}

@Composable
private fun ChatPageContent(
    onStartVoiceMode: () -> Unit,
    inputState: ChatInputState,
    loadingJob: Job?,
    processingStatus: String? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    drawerState: DrawerState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    assistant: Assistant,
    currentChatModel: Model?,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val workspaceRepository: WorkspaceRepository = koinInject()

    var previewMode by rememberSaveable { mutableStateOf(false) }
    val hazeState = rememberHazeState()
    var showFilesSheet by remember { mutableStateOf(false) }
    val attachmentPickerActions = rememberChatAttachmentPickerActions(
        inputState = inputState,
        setting = setting,
        onAttachmentAdded = { showFilesSheet = false },
    )
    val allowAudioVideoAttachments =
        currentChatModel?.findProvider(setting.providers) is ProviderSetting.Google

    val completionProviders = remember(assistant.workspaceId, conversation.workspaceCwd, workspaceRepository) {
        assistant.workspaceId?.let { workspaceId ->
            listOf(
                WorkspaceCompletionProvider(
                    workspaceId = workspaceId.toString(),
                    repository = workspaceRepository,
                    currentCwd = conversation.workspaceCwd,
                )
            )
        }.orEmpty()
    }

    // STscript 中枢：输入框 /、JS triggerSlash 与快速回复共用同一宿主构造
    val currentContext = rememberUpdatedState(context)
    val currentToaster = rememberUpdatedState(toaster)
    val currentInputState = rememberUpdatedState(inputState)
    val openSlashConversation: (Uuid) -> Unit = remember(navController, scope) {
        { id -> navigateToChatPage(navController, chatId = id) }
    }
    val slashDraft = remember(vm, inputState, conversation.id) {
        me.rerere.rikkahub.data.st.runtime.PanelDraft(
            conversation.id.toString(),
            read = {
                if (!vm.conversationReady.value || inputState.isEditing()) null
                else inputState.textContent.text.toString()
            },
            write = inputState::setMessageText,
        )
    }
    DisposableEffect(slashDraft) {
        TavernRuntimeManager.panelDraft = slashDraft
        onDispose {
            if (TavernRuntimeManager.panelDraft === slashDraft) TavernRuntimeManager.panelDraft = null
        }
    }
    DisposableEffect(vm) {
        StSlashExecutor.debugLogger = { msg -> TavernRuntimeManager.appendLog("info", msg) }
        TavernRuntimeManager.slashRunner = runner@{ script, access, startupListener ->
            // Final async admission on this VM, before even the first pipe segment runs.
            if (!TavernRuntimeManager.onBridgeThread() &&
                (!vm.isSlashSessionCurrent() || !access.attached(vm.conversation.value.id.toString()))
            ) return@runner "(slash error: expired document)"
            // The variable credential does not grant native injection authority.
            val host = buildChatSlashHost(
                currentContext.value, vm, currentToaster.value, currentInputState.value, openSlashConversation,
                nativeInjections = false,
                access = access,
            )
            StSlashExecutor.execute(script, if (startupListener) StSlashExecutor.startupHost(host) else host)
        }
        TavernRuntimeManager.quietGenerator = { prompt, raw, sys, access ->
            val host = buildChatSlashHost(currentContext.value, vm, access = access)
            if (raw) {
                host.genRaw(prompt = prompt, systemPrompt = sys).orEmpty()
            } else {
                host.gen(prompt = prompt, asRole = "system", lock = false, length = 0, name = null, trim = false).orEmpty()
            }
        }
        TavernRuntimeManager.appendLog("info", "[slash] slashRunner bound conv=" + conversation.id)
        onDispose {
            // 不置空：切会话时旧 entry 的 onDispose 晚于新 entry 的绑定
        }
    }

    // 酒馆运行时接线：只在 COMPAT（华灯兼容）模式拉起离屏 WebView，NATIVE 纯原生不启动
    val tavernRuntimeEnabled = assistant.frontendCardMode == FrontendCardMode.COMPAT
    val conversationReady by vm.conversationReady.collectAsStateWithLifecycle()
    val pageState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val canBind = pageState == Lifecycle.State.RESUMED && conversationReady && !setting.init &&
        assistant.id == setting.getAssistantOf(conversation).id
    val panelRoute = remember(vm, conversation.id, assistant.id, assistant.frontendCardMode) {
        PanelRoute(conversation.id.toString(), assistant.id.toString(), assistant.frontendCardMode.name)
    }
    LaunchedEffect(panelRoute, canBind) {
        if (!canBind) return@LaunchedEffect
        if (!tavernRuntimeEnabled) {
            TavernRuntimeManager.setActiveConversation(null)
            panelRoute.publish()
            return@LaunchedEffect
        }
        val appContext = context.applicationContext
        TavernRuntimeManager.ensureStarted(appContext)
        TavernRuntimeManager.activeAssistantSupplier = {
            vm.latestSettingsSnapshot().getAssistantOf(vm.conversation.value)
        }
        TavernRuntimeManager.chatJsonSupplier = {
            buildTavernChatJson(vm.conversation.value, vm.latestSettingsSnapshot())
        }
        TavernRuntimeManager.messagePort = vm.messagePort()
        TavernRuntimeManager.tavernScriptsSupplier = {
            buildTavernScriptsJson(vm.assistant.value, vm.latestSettingsSnapshot())
        }
        TavernRuntimeManager.tavernLorebookSupplier = { name ->
            val snapshot = vm.latestSettingsSnapshot()
            buildLorebookJson(snapshot.getAssistantOf(vm.conversation.value), name, snapshot) { requested, stored ->
                TavernRuntimeManager.appendLog("warn", "[lorebook] trim-match '$requested' -> '$stored'")
            }
        }
        TavernRuntimeManager.tavernCharacterSupplier = { buildCharacterJson(vm.assistant.value) }
        TavernRuntimeManager.worldNamesSupplier = {
            val snapshot = vm.latestSettingsSnapshot()
            buildWorldNamesJson(snapshot, snapshot.getAssistantOf(vm.conversation.value))
        }
        TavernRuntimeManager.thirdPartyExtensionsSupplier = {
            buildRuntimeExtensionsJson(
                listExtensions(appContext),
                vm.latestSettingsSnapshot().huadengSettings.tavernThirdPartyDisabled,
            )
        }
        TavernRuntimeManager.thirdPartySettingsSupplier = {
            vm.latestSettingsSnapshot().huadengSettings.tavernExtensionSettings
        }
        TavernRuntimeManager.thirdPartySettingsSaver = { json ->
            vm.patchSettings { s ->
                s.copy(huadengSettings = s.huadengSettings.copy(tavernExtensionSettings = json))
            }
        }
        TavernRuntimeManager.lorebookUpdater = { name, json -> vm.applyLorebookUpdate(name, json) }
        TavernRuntimeManager.lorebookUpserter = { name, json -> vm.applyLorebookUpsert(name, json) }
        TavernRuntimeManager.lorebookCreator = { name, entries, replace ->
            vm.createOrReplaceLorebook(name, entries, replace)
        }
        TavernRuntimeManager.lorebookDeleter = { name -> vm.deleteLorebookByName(name) }
        TavernRuntimeManager.lorebookRebinder = { scopeName, namesJson ->
            vm.rebindLorebooks(scopeName, namesJson)
        }
        TavernRuntimeManager.chatSaver = {
            vm.saveConversationAsync()
            true
        }
        TavernRuntimeManager.assistantMessageInserter = { text ->
            if (text.isBlank()) {
                false
            } else {
                vm.handleInsertMessage(MessageRole.ASSISTANT, text)
                true
            }
        }
        TavernRuntimeManager.userMessageSender = { text ->
            if (text.isBlank()) {
                false
            } else {
                vm.handleMessageSend(listOf(UIMessagePart.Text(text)))
                true
            }
        }
        // 目标仓库的 handleMessageSend 没有落库回执，这里只做乐观回执
        TavernRuntimeManager.userMessageSenderWithReceipt = { text, answer, onPersisted ->
            if (text.isBlank() || !vm.conversationReady.value) {
                onPersisted(false)
                false
            } else {
                vm.handleMessageSend(listOf(UIMessagePart.Text(text)), answer)
                onPersisted(true)
                true
            }
        }
        TavernRuntimeManager.generationStopper = {
            val hadGeneration = vm.conversationJob.value != null
            if (hadGeneration) vm.stopGeneration()
            hadGeneration
        }
        TavernRuntimeManager.setActiveConversation(panelRoute.chat, panelRoute.assistant)
        panelRoute.publish()
        TavernRuntimeManager.appendLog(
            "info",
            "[route] tavern bound conv=" + conversation.id + " assistant=" + assistant.id,
        )
    }

    // Built-in /gen and /impersonate bypass StSlashExecutor. ChatInput clears the
    // command before calling us. Compare and apply its formatted result on Main.
    fun guardSlashDraft(write: (String) -> Unit): (String) -> Unit {
        val access = TavernRuntimeManager.nativeSlashAccess()
        var expected = slashDraft.version()
        return { value ->
            scope.launch {
                if (expected == null || access.draft !== slashDraft || !access.ownsInput() ||
                    !vm.isSlashSessionCurrent() || !access.attached(slashDraft.chat) ||
                    inputState.isEditing() || slashDraft.version() != expected
                ) {
                    expected = null
                    return@launch
                }
                write(value)
                expected = slashDraft.version()
            }
        }
    }

    // 输入框里未被 ChatInput 内置命令命中的 / 文本走完整 StSlashExecutor
    fun runSlashScript(script: String) {
        val access = TavernRuntimeManager.nativeSlashAccess()
        if (access.draft !== slashDraft) return
        val host = buildChatSlashHost(
            currentContext.value, vm, currentToaster.value, currentInputState.value, openSlashConversation,
            access = access,
        )
        scope.launch {
            val result = runCatching {
                kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) {
                    StSlashExecutor.execute(script.trim(), host)
                }
            }.getOrElse { e -> "(slash error: " + (e.message ?: e.javaClass.simpleName) + ")" }
            if (result.isNotBlank()) toaster.show(result)
        }
    }

    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)

    Surface(
        color = setting.displaySetting.chatBackgroundColor?.toComposeColor()
            ?: MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        AssistantBackground(setting = setting, modifier = Modifier.hazeSource(hazeState))
    val pluginManager: me.rerere.rikkahub.plugin.manager.PluginManager = koinInject()
    val pluginList by pluginManager.plugins.collectAsStateWithLifecycle()
    val pluginMessageActions = remember(pluginList) {
        pluginList.filter { it.isEnabled }.flatMap { it.manifest.messageActions }
    }

    // WebView 工具条点按钮 → 原生菜单；处理完清空避免重复触发
    var proxyMenu by remember { mutableStateOf<String?>(null) }
    val pageScope = rememberCoroutineScope()
    val chatAssistant = setting.getAssistantOf(conversation)
    // 对话兼容模式：整块消息区交给单个 WebView，标题栏与输入栏保持原生
    val frontendCardPreferredNow = remember(setting, conversation) {
        resolveFrontendCardMode(setting, conversation)
    }
    var frontendScriptsJson by remember { mutableStateOf("[]") }
    LaunchedEffect(frontendCardPreferredNow, pluginList) {
        frontendScriptsJson = if (frontendCardPreferredNow) pluginManager.buildFrontendScriptsJson() else "[]"
    }
    var webActionIndex by remember { mutableStateOf<Int?>(null) }
    var webCopyMessage by remember { mutableStateOf<UIMessage?>(null) }
    var webPreviewImage by remember { mutableStateOf<String?>(null) }
    val webPreviewColorScheme = MaterialTheme.colorScheme
    val tts = LocalTTSState.current
    val ttsSpeaking by tts.isSpeaking.collectAsStateWithLifecycle()
    val ttsAvailable by tts.isAvailable.collectAsStateWithLifecycle()
    var webTranslateMessage by remember { mutableStateOf<UIMessage?>(null) }
    var webEditIndex by remember { mutableStateOf<Int?>(null) }
    var webEditText by remember { mutableStateOf("") }
    var webScrollToMessageId by remember { mutableStateOf<String?>(null) }

    // Keep completed bubbles formatted while the current assistant streams. An empty
    // tail keeps its depth slot without rerunning history regexes for each delta.
    val rawRows = conversation.currentMessages
    val preview = rawRows.lastOrNull()?.takeIf {
        loadingJob != null && it.role == me.rerere.ai.core.MessageRole.ASSISTANT
    }
    val stableRows = if (preview == null) rawRows else rawRows.dropLast(1) + preview.copy(
        parts = emptyList(), usage = null, finishedAt = null,
    )
    var formatted by remember(conversation.id) { mutableStateOf(rawRows) }
    LaunchedEffect(stableRows, frontendCardPreferredNow, setting, chatAssistant, conversation.modeInjectionIds, conversation.id) {
        if (!frontendCardPreferredNow) return@LaunchedEffect
        formatted = runCatching {
            stableRows.visualTransforms(
                transformers = listOf(
                    me.rerere.rikkahub.data.ai.transformers.ThinkTagTransformer,
                    me.rerere.rikkahub.data.ai.transformers.OutputTagCleanupTransformer,
                    me.rerere.rikkahub.data.ai.transformers.RegexVisualTransformer,
                ),
                context = context,
                model = currentChatModel ?: me.rerere.ai.provider.Model(),
                assistant = chatAssistant,
                settings = setting,
                conversationId = conversation.id,
                conversationModeInjectionIds = conversation.modeInjectionIds,
            )
        }.getOrDefault(stableRows)
    }
    val displayMessages = when {
        formatted.lastOrNull()?.id != rawRows.lastOrNull()?.id -> rawRows
        preview != null -> formatted.dropLast(1) + preview
        else -> formatted
    }

    // 压缩后页面只展示检查点及其后的消息，旧记录由摘要替代
    val webHiddenPrefixCount = remember(conversation.messageNodes) {
        conversation.messageNodes.compressedPrefixSize()
    }
    val webVisibleNodes = remember(conversation.messageNodes, webHiddenPrefixCount) {
        conversation.messageNodes.drop(webHiddenPrefixCount)
    }
    val webVisibleMessages = remember(displayMessages, webHiddenPrefixCount) {
        displayMessages.drop(webHiddenPrefixCount.coerceAtMost(displayMessages.size))
    }
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopBar(
                    settings = setting,
                    assistant = assistant,
                    chatModel = currentChatModel,
                    conversation = conversation,
                    bigScreen = bigScreen,
                    drawerState = drawerState,
                    previewMode = previewMode,
                    frontendCardMode = frontendCardPreferredNow,
                    onNewChat = {
                        navigateToChatPage(navController)
                    },
                    onClickMenu = {
                        previewMode = !previewMode
                    },
                    onUpdateTitle = {
                        vm.updateTitle(it)
                    },
                    onVoiceCall = {
                        val activeId = VoiceCallService.activeConversationId.value
                        when {
                            activeId == null || activeId == conversation.id.toString() -> {
                                navController.navigate(Screen.VoiceCall(conversation.id.toString()))
                            }
                            else -> toaster.show(context.getString(R.string.chat_call_in_progress), type = ToastType.Warning)
                        }
                    },
                    onVideoCall = {
                        val activeId = VoiceCallService.activeConversationId.value
                        if (activeId == null || activeId == conversation.id.toString()) {
                            navController.navigate(Screen.VideoCall(conversation.id.toString()))
                        } else {
                            toaster.show(context.getString(R.string.chat_call_in_progress), type = ToastType.Warning)
                        }
                    },
                )
            },
            bottomBar = {
            val barFocusManager = LocalFocusManager.current
            val barKeyboard = LocalSoftwareKeyboardController.current
                val messageQueue by vm.messageQueue.collectAsStateWithLifecycle()
                val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
                ChatInput(
                    hasFrontendCard = frontendCardPreferredNow,
                    proxyMenu = proxyMenu,
                    onProxyMenuHandled = { proxyMenu = null },
                    onStartVoiceMode = onStartVoiceMode,
                    voiceState = voiceState,
                    onStopVoiceMode = vm.voiceSession::stop,
                    state = inputState,
                    messageQueue = messageQueue,
                    onRemoveQueuedMessage = vm::removeQueuedMessage,
                    onBeginEditQueuedMessage = vm::beginEditQueuedMessage,
                    onFinishEditQueuedMessage = vm::finishEditQueuedMessage,
                    onResumeMessageQueue = vm::resumeMessageQueue,
                    loading = loadingJob != null,
                    settings = setting,
                    assistant = assistant,
                    chatModel = currentChatModel,
                    hazeState = hazeState,
                    completionProviders = completionProviders,
                    onCancelClick = {
                        vm.stopGeneration()
                    },
                    onUpdateSearchMode = { mode ->
                        vm.updateSearch(
                            enableWebSearch = mode == SearchMode.LOCAL,
                            builtInSearch = mode == SearchMode.BUILT_IN,
                        )
                    },
                    onSendClick = {
                        val slashText = inputState.textContent.text.toString().trimStart()
                        if (slashText.startsWith("/") && !inputState.isEditing()) {
                            runSlashScript(slashText)
                            inputState.clearInput()
                            barFocusManager.clearFocus(force = true)
                            barKeyboard?.hide()
                            return@ChatInput
                        }
                        if (currentChatModel == null) {
                            toaster.show(context.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                            return@ChatInput
                        }
                        if (inputState.isEditing()) {
                            vm.handleMessageEdit(inputState.getContents(), inputState.editingMessage!!)
                            inputState.clearInput()
                        } else {
                            vm.handleMessageSend(inputState.getContents())
                            inputState.clearInput()
                        }
                        barFocusManager.clearFocus(force = true)
                        barKeyboard?.hide()
                        scope.launch {
                            delay(100.milliseconds)
                            chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                        }
                    },
                    onLongSendClick = {
                        val slashText = inputState.textContent.text.toString().trimStart()
                        if (slashText.startsWith("/") && !inputState.isEditing()) {
                            runSlashScript(slashText)
                            inputState.clearInput()
                            barFocusManager.clearFocus(force = true)
                            barKeyboard?.hide()
                            return@ChatInput
                        }
                        if (inputState.isEditing()) {
                            vm.handleMessageEdit(inputState.getContents(), inputState.editingMessage!!)
                        } else {
                            vm.handleMessageSend(content = inputState.getContents(), answer = false)
                        }
                        inputState.clearInput()
                        barFocusManager.clearFocus(force = true)
                        barKeyboard?.hide()
                    },
                    onSlashDuplicate = {
                        val src = setting.getCurrentAssistant()
                        val dup = src.copy(
                            id = kotlin.uuid.Uuid.random(),
                            name = src.name.ifBlank { context.getString(R.string.slash_ui_unnamed) } + context.getString(R.string.slash_ui_copy_suffix),
                        )
                        vm.updateSettings { it.copy(assistants = setting.assistants + dup) }
                        toaster.show(context.getString(R.string.slash_toast_char_duplicated, dup.name))
                    },
                    onSlashInsert = { role, text, name, at ->
                        val draft = inputState.textContent.text.toString()
                        scope.launch {
                            runCatching { vm.handleInsertMessage(role, text, name, at).await() }.onFailure {
                                if (!inputState.isEditing() && inputState.textContent.text.isEmpty()) inputState.setMessageText(draft)
                                toaster.show(it.message.orEmpty(), type = ToastType.Error)
                            }
                        }
                    },
                    onSlashPersona = { query, mode ->
                        val personas = setting.personas
                        val current = personas.find { it.id == setting.activePersonaId }
                        when {
                            query.isBlank() -> {
                                toaster.show(
                                    if (current != null) {
                                        context.getString(R.string.slash_toast_persona_current, current.name)
                                    } else {
                                        context.getString(R.string.slash_toast_persona_none_active, personas.joinToString(context.getString(R.string.slash_field_sep)) { it.name })
                                    }
                                )
                            }

                            query.equals("off", ignoreCase = true) || query.equals("none", ignoreCase = true) -> {
                                if (setting.activePersonaId != null) {
                                    vm.updateSettings { it.copy(activePersonaId = null) }
                                    toaster.show(context.getString(R.string.slash_toast_persona_off))
                                } else {
                                    toaster.show(context.getString(R.string.slash_toast_persona_already_off))
                                }
                            }

                            else -> {
                                val target = personas.firstOrNull {
                                    it.name.equals(query, ignoreCase = true) || it.title.equals(query, ignoreCase = true)
                                }
                                when {
                                    // 官方 /persona-set mode=lookup：只选已有人设
                                    target == null && mode == "lookup" -> {
                                        toaster.show(context.getString(R.string.slash_toast_persona_not_found, query))
                                    }

                                    // 官方 /persona-set mode=temp：只设置临时用户名
                                    target != null && mode == "temp" -> {
                                        vm.updateSettings { it.copy(displaySetting = it.displaySetting.copy(userNickname = query)) }
                                        toaster.show(context.getString(R.string.slash_toast_persona_temp_set, query))
                                    }

                                    // 官方 /persona-set mode=all（默认）：先找已有
                                    target != null -> {
                                        vm.updateSettings { it.copy(activePersonaId = target.id) }
                                        toaster.show(context.getString(R.string.slash_toast_persona_switched, target.name))
                                    }

                                    else -> {
                                        vm.updateSettings { it.copy(displaySetting = it.displaySetting.copy(userNickname = query)) }
                                        toaster.show(context.getString(R.string.slash_toast_persona_fallback, query, query))
                                    }
                                }
                            }
                        }
                    },
                    onSlashTrigger = {
                        if (currentChatModel == null) {
                            toaster.show(context.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else if (vm.conversation.value.currentMessages.isEmpty()) {
                            toaster.show(context.getString(R.string.slash_toast_trigger_no_messages), type = ToastType.Warning)
                        } else {
                            runCatching { vm.handleTriggerGeneration() }.onFailure {
                                toaster.show(it.message.orEmpty(), type = ToastType.Error)
                            }
                        }
                    },
                    onSlashContinue = { prompt ->
                        if (currentChatModel == null) {
                            toaster.show(context.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            vm.continueGeneration(prompt)
                        }
                    },
                    onSlashImpersonate = { prefill ->
                        if (currentChatModel == null) {
                            toaster.show(context.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            var announced = false
                            vm.impersonateDraft(prefill, onDraft = guardSlashDraft { draft ->
                                // 官方流式写输入框：每次 chunk 全量替换
                                inputState.setMessageText(draft)
                                if (!announced) {
                                    announced = true
                                    toaster.show(context.getString(R.string.slash_toast_draft_ready))
                                }
                            })
                        }
                    },
                    onSlashRerollPick = { seedArg ->
                        val chatKey = conversation.id.toString()
                        runCatching {
                            val next = TavernVariableStore.reroll(chatKey, seedArg.toLongOrNull())
                            toaster.show(context.getString(R.string.slash_toast_reroll_done, next))
                        }.onFailure { toaster.show("变量写入失败", type = ToastType.Error) }
                    },
                    onSlashSysgen = { prompt, name, at, trim ->
                        if (currentChatModel == null) {
                            toaster.show(context.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            vm.handleGenerateSystemNarration(prompt, name, at, trim)
                        }
                    },
                    onSlashGen = { args, onDraft ->
                        if (currentChatModel == null) {
                            toaster.show(context.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            vm.quietGenerate(args, guardSlashDraft(onDraft))
                        }
                    },
                    onSlashVar = { op, name, value ->
                        runCatching {
                            applyMacroVarSlash(context, op, name, value, conversation.id.toString())
                        }.getOrDefault("(slash error: 变量操作失败)")
                    },
                    onUpdateChatModel = vm::setChatModel,
                    onUpdateAssistant = vm::updateAssistant,
                    onUpdateSearchService = { index ->
                        vm.updateSettings { it.copy(searchServiceSelected = index) }
                    },
                    onMoreClick = {
                        showFilesSheet = true
                    },
                )
            },
        ) { innerPadding ->

            webTranslateMessage?.let { target ->
                LanguageSelectionDialog(
                    onLanguageSelected = { locale ->
                        vm.translateMessage(target, locale)
                        webTranslateMessage = null
                    },
                    onClearTranslation = {
                        vm.clearTranslationField(target.id)
                        webTranslateMessage = null
                    },
                    onDismissRequest = { webTranslateMessage = null },
                )
            }
            webActionIndex?.let { index ->
                val message = conversation.currentMessages.getOrNull(index)
                if (message == null) {
                    webActionIndex = null
                } else {
                    val node = conversation.messageNodes.find { node ->
                        node.messages.any { it.id == message.id }
                    }
                    ChatMessageActionsSheet(
                        message = message,
                        model = message.modelId?.let { id ->
                            setting.providers.flatMap { it.models }.find { it.id == id }
                        } ?: currentChatModel,
                        onDelete = { vm.deleteMessage(message) },
                        onEdit = {
                            inputState.setContents(message.parts)
                            inputState.editingMessage = message.id
                        },
                        onShare = {
                            val text = message.parts.filterIsInstance<UIMessagePart.Text>()
                                .joinToString("\n") { it.text }
                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, text)
                            }
                            runCatching { context.startActivity(android.content.Intent.createChooser(intent, null)) }
                        },
                        onFork = {
                            scope.launch {
                                val fork = vm.forkMessage(message = message)
                                navigateToChatPage(navController, chatId = fork.id)
                            }
                        },
                        onSelectAndCopy = { webCopyMessage = message },
                        isFavorite = node?.isFavorite == true,
                        onToggleFavorite = node?.let { target -> { vm.toggleMessageFavorite(target) } },
                        onWebViewPreview = {
                            val text = message.parts
                                .filterIsInstance<UIMessagePart.Text>()
                                .joinToString("\n\n") { it.text }
                                .trim()
                            if (text.isNotBlank()) {
                                val html = buildMarkdownPreviewHtml(context, text, webPreviewColorScheme)
                                val contentId = WebViewContentCache.store(context.cacheDir, html)
                                navController.navigate(Screen.WebView(contentId = contentId))
                            }
                        },
                        onDismissRequest = { webActionIndex = null },
                    )
                }
            }
            webCopyMessage?.let { message ->
                ChatMessageCopySheet(
                    message = message,
                    onDismissRequest = { webCopyMessage = null },
                )
            }
            webPreviewImage?.let { url ->
                ImagePreviewDialog(
                    images = listOf(url),
                    onDismissRequest = { webPreviewImage = null },
                )
            }
            webEditIndex?.let { index ->
                val message = conversation.currentMessages.getOrNull(index)
                if (message == null) {
                    webEditIndex = null
                } else {
                    AlertDialog(
                        onDismissRequest = { webEditIndex = null },
                        title = { Text(stringResource(R.string.edit)) },
                        text = {
                            OutlinedTextField(
                                value = webEditText,
                                onValueChange = { webEditText = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                vm.handleMessageEdit(listOf(UIMessagePart.Text(webEditText)), message.id)
                                webEditIndex = null
                            }) { Text(stringResource(R.string.confirm)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { webEditIndex = null }) { Text(stringResource(R.string.cancel)) }
                        },
                    )
                }
            }

            if (frontendCardPreferredNow) {
                // 对话兼容模式：整块消息区交给单个 WebView，标题栏与输入栏保持原生
                val uriHandler = LocalUriHandler.current
                Box(modifier = Modifier.fillMaxSize()) {
                WebChatSurface(
                    messages = webVisibleMessages,
                    nodes = webVisibleNodes,
                    scrollToMessageId = webScrollToMessageId,
                    onScrollToMessageConsumed = { webScrollToMessageId = null },
                    assistant = chatAssistant,
                    settings = setting,
                    streaming = loadingJob != null,
                    modelName = currentChatModel?.displayName.orEmpty(),
                    searchEnabled = chatAssistant.enableWebSearch,
                    searchVisible = !setting.displaySetting.hideSearchPicker,
                    reasoningEnabled = chatAssistant.reasoningLevel.isEnabled,
                    // 与原生一致：模型不支持推理就不渲染该按钮（关掉它反而会让入口消失）
                    reasoningVisible = !setting.displaySetting.hideReasoningPicker &&
                        currentChatModel?.abilities?.contains(ModelAbility.REASONING) == true,
                    symbolVisible = setting.displaySetting.enableBracketButton &&
                        setting.displaySetting.bracketButtonSymbol.isNotBlank(),
                    bracketSymbol = setting.displaySetting.bracketButtonSymbol,
                    moreVisible = !setting.displaySetting.hideMoreButton,
                    speaking = ttsSpeaking,
                    ttsAvailable = ttsAvailable,
                    onRequestMenu = { name ->
                        // 只接受原生真正拥有的菜单入口，其余忽略
                        if (name in setOf("model", "search", "reasoning", "more")) proxyMenu = name
                    },
                    variablesJson = buildVariablesJson(setting),
                    onSaveVariables = { json ->
                        val parsed = parseVariablesJson(json)
                        vm.updateSettings {
                            val history = it.huadengSettings.webviewVariables.filterKeys(::isLegacyVariableScope)
                            it.copy(huadengSettings = it.huadengSettings.copy(
                                webviewVariables = history + parsed.filterKeys { name -> !isLegacyVariableScope(name) },
                            ))
                        }
                    },
                    frontendScriptsJson = frontendScriptsJson,
                    onSetVariables = { payload ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject ?: return@runCatching
                            val scope = obj["scope"]?.toString()?.trim('"')?.takeIf { it.isNotBlank() } ?: "local"
                            val vars = obj["vars"] as? kotlinx.serialization.json.JsonObject ?: return@runCatching
                            if (isLegacyVariableScope(scope)) return@runCatching
                            val stored = vars.toMap()
                            vm.updateSettings { s ->
                                val current = s.huadengSettings.webviewVariables
                                s.copy(huadengSettings = s.huadengSettings.copy(webviewVariables = current + (scope to stored)))
                            }
                        }
                    },
                    // 宏一律走后端引擎（与开场白同一入口），页面与卡片都不自己实现宏语义
                    onSubstituteMacros = { text ->
                        me.rerere.rikkahub.data.ai.transformers.PlaceholderTransformer
                            .substituteGreetingMacros(context, setting, chatAssistant, text, conversation.id)
                    },
                    // 卡片里的本地路由请求走 App 的网络栈（代理/证书与 App 一致）
                    onHttpRequest = { payload, done ->
                        pageScope.launch {
                            val result = runCatching {
                                val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                    as? kotlinx.serialization.json.JsonObject
                                val method = obj?.get("method")?.toString()?.trim('"') ?: "GET"
                                val url = obj?.get("url")?.toString()?.trim('"') ?: ""
                                val body = obj?.get("body")?.toString()?.trim('"').orEmpty()
                                val absolute = if (url.startsWith("http")) url else "http://127.0.0.1$url"
                                val connection = (java.net.URL(absolute).openConnection() as java.net.HttpURLConnection).apply {
                                    requestMethod = method.uppercase()
                                    connectTimeout = 15_000
                                    readTimeout = 20_000
                                    if (body.isNotEmpty() && method.uppercase() != "GET") {
                                        doOutput = true
                                        outputStream.use { it.write(body.toByteArray()) }
                                    }
                                }
                                val status = connection.responseCode
                                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                                buildJsonObject {
                                    put("status", JsonPrimitive(status))
                                    put("body", JsonPrimitive(text))
                                    put("contentType", JsonPrimitive(connection.contentType ?: "application/json"))
                                }.toString()
                            }.getOrElse { error ->
                                buildJsonObject {
                                    put("status", JsonPrimitive(0))
                                    put("body", JsonPrimitive(""))
                                    put("error", JsonPrimitive(error.message.orEmpty()))
                                }.toString()
                            }
                            done(result)
                        }
                    },
                    onSelectSwipe = { payload ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val nodeId = obj?.get("nodeId")?.toString()?.trim('"')
                            val index = obj?.get("index")?.toString()?.trim('"')?.toIntOrNull()
                            val node = conversation.messageNodes.firstOrNull { it.id.toString() == nodeId }
                            if (node != null && index != null) vm.selectMessageNode(node.id, index)
                        }
                    },
                    messagePort = remember(vm) { vm.messagePort(visibleOnly = true) },
                    onWorldbook = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                            val entriesJson = (obj?.get("entries") as? kotlinx.serialization.json.JsonArray)
                            val result = when (op) {
                                "set" -> {
                                    val createOnly = obj?.get("createOnly")?.toString() == "true"
                                    val existing = setting.lorebooks.find { it.name == name }
                                    if (createOnly && existing != null) {
                                        "false"
                                    } else {
                                        val entries = entriesJson?.mapNotNull { element ->
                                            (element as? kotlinx.serialization.json.JsonObject)?.let {
                                                jsonToLorebookEntry(it)
                                            }
                                        }.orEmpty()
                                        vm.updateSettings { s ->
                                            val book = s.lorebooks.find { it.name == name }
                                            val updated = if (book == null) {
                                                s.lorebooks + me.rerere.rikkahub.data.model.Lorebook(name = name, entries = entries)
                                            } else {
                                                s.lorebooks.map {
                                                    if (it.name == name) it.copy(entries = entries) else it
                                                }
                                            }
                                            s.copy(lorebooks = updated)
                                        }
                                        if (existing == null) "true" else "false"
                                    }
                                }

                                "delete" -> {
                                    val existed = setting.lorebooks.any { it.name == name }
                                    if (existed) {
                                        vm.updateSettings { s -> s.copy(lorebooks = s.lorebooks.filterNot { it.name == name }) }
                                    }
                                    existed.toString()
                                }

                                "setGlobal" -> {
                                    val names = (obj?.get("names") as? kotlinx.serialization.json.JsonArray)
                                        ?.mapNotNull { it.toString().trim('"').takeIf { text -> text.isNotBlank() } }
                                        .orEmpty()
                                    vm.updateSettings { s ->
                                        s.copy(huadengSettings = s.huadengSettings.copy(globalWorldbookNames = names))
                                    }
                                    "true"
                                }

                                "setChar" -> {
                                    val primary = obj?.get("primary")?.toString()?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
                                    val additional = (obj?.get("additional") as? kotlinx.serialization.json.JsonArray)
                                        ?.mapNotNull { it.toString().trim('"').takeIf { text -> text.isNotBlank() } }
                                        .orEmpty()
                                    val names = listOfNotNull(primary) + additional
                                    val ids = names.mapNotNull { n -> setting.lorebooks.find { it.name == n }?.id }.toSet()
                                    val assistantId = chatAssistant.id
                                    vm.updateSettings { s ->
                                        s.copy(assistants = s.assistants.map {
                                            if (it.id == assistantId) it.copy(lorebookIds = ids) else it
                                        })
                                    }
                                    "true"
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onPersona = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            fun resolvePersona(key: String): me.rerere.rikkahub.data.model.Persona? {
                                val k = key.trim()
                                return when {
                                    k.isBlank() || k == "current" -> setting.personas.find { it.id == setting.activePersonaId }
                                    else -> setting.personas.find { it.name == k }
                                        ?: setting.personas.find { it.id.toString() == k }
                                }
                            }
                            val result = when (op) {
                                "set" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolvePersona(id)
                                    val partial = obj?.get("persona") as? kotlinx.serialization.json.JsonObject
                                    if (target == null || partial == null) {
                                        "false"
                                    } else {
                                        val merged = jsonToPersona(partial, target)
                                        vm.updateSettings { s ->
                                            s.copy(personas = s.personas.map { if (it.id == target.id) merged else it })
                                        }
                                        "true"
                                    }
                                }

                                "create" -> {
                                    val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                                    val partial = obj?.get("persona") as? kotlinx.serialization.json.JsonObject
                                    if (name.isBlank() || setting.personas.any { it.name == name }) {
                                        "false"
                                    } else {
                                        val persona = jsonToPersona(
                                            partial ?: kotlinx.serialization.json.JsonObject(emptyMap()),
                                            me.rerere.rikkahub.data.model.Persona(name = name),
                                        )
                                        vm.updateSettings { s -> s.copy(personas = s.personas + persona) }
                                        "true"
                                    }
                                }

                                "delete" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolvePersona(id)
                                    if (target == null) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s -> s.copy(personas = s.personas.filterNot { it.id == target.id }) }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onCharacter = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            fun resolveCharacter(key: String): me.rerere.rikkahub.data.model.Assistant? {
                                val k = key.trim()
                                return when {
                                    k.isBlank() || k == "current" -> chatAssistant
                                    else -> setting.assistants.find { it.name == k }
                                        ?: setting.assistants.find { it.id.toString() == k }
                                }
                            }
                            val result = when (op) {
                                "set" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolveCharacter(id)
                                    val partial = obj?.get("character") as? kotlinx.serialization.json.JsonObject
                                    if (target == null || partial == null) {
                                        "false"
                                    } else {
                                        val updated = applyCharacterJson(target, partial)
                                        vm.updateSettings { s ->
                                            s.copy(assistants = s.assistants.map { if (it.id == target.id) updated else it })
                                        }
                                        "true"
                                    }
                                }

                                "create" -> {
                                    val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                                    val partial = obj?.get("character") as? kotlinx.serialization.json.JsonObject
                                    if (name.isBlank() || setting.assistants.any { it.name == name }) {
                                        "false"
                                    } else {
                                        val created = applyCharacterJson(
                                            me.rerere.rikkahub.data.model.Assistant(name = name),
                                            partial ?: kotlinx.serialization.json.JsonObject(emptyMap()),
                                        )
                                        vm.updateSettings { s -> s.copy(assistants = s.assistants + created) }
                                        "true"
                                    }
                                }

                                "delete" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolveCharacter(id)
                                    if (target == null) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s -> s.copy(assistants = s.assistants.filterNot { it.id == target.id }) }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onPreset = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                            val presets = setting.huadengSettings.tavernPresets
                            val result = when (op) {
                                "save" -> {
                                    val preset = obj?.get("preset") as? kotlinx.serialization.json.JsonObject
                                    val createOnly = obj?.get("createOnly")?.toString() == "true"
                                    val exists = presets.containsKey(name)
                                    if (name.isBlank() || preset == null || (createOnly && exists)) {
                                        "false"
                                    } else {
                                        val target = applyPresetToAssistant(chatAssistant, preset)
                                        vm.updateSettings { s ->
                                            s.copy(
                                                assistants = s.assistants.map { if (it.id == target.id) target else it },
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets + (name to preset),
                                                    loadedPresetName = name,
                                                ),
                                            )
                                        }
                                        if (exists) "false" else "true"
                                    }
                                }

                                "delete" -> {
                                    if (!presets.containsKey(name)) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s ->
                                            s.copy(
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets - name,
                                                    loadedPresetName = s.huadengSettings.loadedPresetName
                                                        ?.takeUnless { it == name },
                                                ),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                "rename" -> {
                                    val newName = obj?.get("newName")?.toString()?.trim('"').orEmpty()
                                    val preset = presets[name]
                                    if (preset == null || newName.isBlank() || presets.containsKey(newName)) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s ->
                                            s.copy(
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets - name + (newName to preset),
                                                    loadedPresetName = s.huadengSettings.loadedPresetName
                                                        ?.let { if (it == name) newName else it },
                                                ),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                "load" -> {
                                    val preset = presets[name] as? kotlinx.serialization.json.JsonObject
                                    if (preset == null) {
                                        "false"
                                    } else {
                                        val target = applyPresetToAssistant(chatAssistant, preset)
                                        vm.updateSettings { s ->
                                            s.copy(
                                                assistants = s.assistants.map { if (it.id == target.id) target else it },
                                                huadengSettings = s.huadengSettings.copy(loadedPresetName = name),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onTavernRegex = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val type = obj?.get("type")?.toString()?.trim('"').orEmpty()
                            val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                            val regexesJson = obj?.get("regexes") as? kotlinx.serialization.json.JsonArray
                            val regexes = jsonToAssistantRegexes(regexesJson)
                            val result = when (type) {
                                "global" -> {
                                    vm.updateSettings { s ->
                                        val existing = s.regexGroups.find { it.name == context.getString(R.string.chat_tavern_assistant) }
                                        val updated = if (existing == null) {
                                            s.regexGroups + me.rerere.rikkahub.data.model.RegexGroup(
                                                name = context.getString(R.string.chat_tavern_assistant),
                                                regexes = regexes,
                                            )
                                        } else {
                                            s.regexGroups.map { if (it.id == existing.id) it.copy(regexes = regexes) else it }
                                        }
                                        s.copy(regexGroups = updated)
                                    }
                                    "true"
                                }

                                "character" -> {
                                    val target = setting.assistants.find { it.name == name }
                                        ?: setting.assistants.find { it.id.toString() == name }
                                        ?: if (name.isBlank() || name == "current") chatAssistant else null
                                    if (target == null) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s ->
                                            s.copy(assistants = s.assistants.map {
                                                if (it.id == target.id) it.copy(regexes = regexes) else it
                                            })
                                        }
                                        "true"
                                    }
                                }

                                "preset" -> {
                                    val presetName = if (name.isBlank() || name == "in_use") {
                                        setting.huadengSettings.loadedPresetName.orEmpty()
                                    } else {
                                        name
                                    }
                                    val preset = setting.huadengSettings.tavernPresets[presetName]
                                        as? kotlinx.serialization.json.JsonObject
                                    if (preset == null || regexesJson == null) {
                                        "false"
                                    } else {
                                        val extensions = (preset["extensions"] as? kotlinx.serialization.json.JsonObject)
                                            ?: kotlinx.serialization.json.JsonObject(emptyMap())
                                        val newExtensions = kotlinx.serialization.json.JsonObject(
                                            extensions + ("regex_scripts" to regexesJson),
                                        )
                                        val newPreset = kotlinx.serialization.json.JsonObject(
                                            preset + ("extensions" to newExtensions),
                                        )
                                        vm.updateSettings { s ->
                                            s.copy(
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets + (presetName to newPreset),
                                                ),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onClipboard = { text ->
                        runCatching {                            val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clip.setPrimaryClip(android.content.ClipData.newPlainText("card", text))
                        }
                    },
                    // 页面内的操作按钮直接执行，不再弹原生菜单
                    onMessageAction = { payload ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val action = obj?.get("action")?.toString()?.trim('"').orEmpty()
                            val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                            val message = conversation.currentMessages.firstOrNull { it.id.toString() == id }
                            if (message != null && action.isEmpty()) {
                                // 只给 id：打开原生菜单（复制、编辑、翻译、重试等）
                                webActionIndex = conversation.currentMessages.indexOf(message)
                            } else if (message != null) {
                                if (action == "menu" || action !in WEB_ACTIONS) {
                                    webActionIndex = conversation.currentMessages.indexOf(message)
                                    return@runCatching
                                }
                                when (action) {
                                    "copy" -> {
                                        val text = message.parts
                                            .filterIsInstance<me.rerere.ai.ui.UIMessagePart.Text>()
                                            .joinToString("\n") { it.text }
                                        val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                            as android.content.ClipboardManager
                                        clip.setPrimaryClip(android.content.ClipData.newPlainText("message", text))
                                        toaster.show(context.getString(R.string.copied))
                                    }

                                    "delete" -> vm.deleteMessage(message)
                                    "regenerate" -> vm.regenerateAtMessage(message, regenerateAssistantMsg = true)
                                    "translate" -> webTranslateMessage = message
                                    "favorite" -> {
                                        val node = conversation.messageNodes.find { node ->
                                            node.messages.any { it.id == message.id }
                                        }
                                        if (node != null) vm.toggleMessageFavorite(node)
                                    }

                                    "share" -> {
                                        val text = message.parts
                                            .filterIsInstance<me.rerere.ai.ui.UIMessagePart.Text>()
                                            .joinToString("\n") { it.text }
                                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(intent, null))
                                    }

                                    "edit" -> {
                                        inputState.setContents(message.parts)
                                        inputState.editingMessage = message.id
                                    }

                                    "speak" -> {
                                        if (tts.isSpeaking.value) {
                                            tts.stop()
                                        } else {
                                            var text = message.toText()
                                            if (setting.displaySetting.ttsOnlyReadQuoted) {
                                                text = text.extractQuotedContentAsText() ?: text
                                            }
                                            if (setting.displaySetting.ttsOnlyReadOutsideBrackets) {
                                                text = text.removeBracketedContent() ?: text
                                            }
                                            if (text.isNotBlank()) tts.speak(text)
                                        }
                                    }
                                }
                            }
                        }
                    },
                    safeAreaTop = innerPadding.calculateTopPadding(),
                    safeAreaBottom = innerPadding.calculateBottomPadding(),
                    onInsertSymbol = { symbol -> inputState.insertSymbol(symbol) },
                    onSlash = { command ->
                        val trimmed = command.trim()
                        val sendPrefix = "/send "
                        if (trimmed.startsWith(sendPrefix)) {
                            inputState.setMessageText(trimmed.removePrefix(sendPrefix))
                            vm.handleMessageSend(inputState.getContents())
                            inputState.clearInput()
                        } else {
                            toaster.show(
                                context.getString(R.string.huadeng_frontend_card_slash_unsupported, trimmed),
                                type = ToastType.Warning,
                            )
                        }
                    },
                    onSend = { text ->
                        inputState.setMessageText(text)
                        vm.handleMessageSend(inputState.getContents())
                        inputState.clearInput()
                    },
                    onStop = { vm.stopGeneration() },
                    onRegenerate = { conversation.currentMessages.lastOrNull()?.let { vm.regenerateAtMessage(it) } },
                    onOpenLink = { url -> runCatching { uriHandler.openUri(url) } },
                    onOpenImage = { url -> webPreviewImage = url },
                    // 铺满全屏：原生标题栏与输入栏由 Scaffold 覆盖在其上
                    modifier = Modifier.fillMaxSize(),
                )
                // 前端卡模式没有原生消息列表，错误卡片得自己浮在 WebView 上，
                // 否则中转站报错、压缩失败这类错误在这里完全不可见
                ErrorCardsDisplay(
                    errors = errors,
                    onDismissError = onDismissError,
                    onClearAllErrors = onClearAllErrors,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(5f),
                )
                if (previewMode) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        ChatListPreview(
                            innerPadding = innerPadding,
                            conversation = conversation,
                            settings = setting,
                            hazeState = hazeState,
                            onJumpToMessage = { index ->
                                previewMode = false
                                webScrollToMessageId = webVisibleNodes.getOrNull(index)?.currentMessage?.id?.toString()
                            },
                        )

                    }
                }
                }
            } else {
            CompositionLocalProvider(LocalPanelRoute provides panelRoute) {
            ChatList(
                innerPadding = innerPadding,
                conversation = conversation,
                state = chatListState,
                loading = loadingJob != null,
                processingStatus = processingStatus,
                previewMode = previewMode,
                settings = setting,
                hazeState = hazeState,
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                onRegenerate = { vm.regenerateAtMessage(it) },
                onImpersonate = { msg ->
                    inputState.setMessageText(msg.toText())
                },
                onEdit = { msg ->
                    inputState.setContents(msg.parts)
                    inputState.editingMessage = msg.id
                },
                onForkMessage = { msg ->
                    scope.launch {
                        val fork = vm.forkMessage(message = msg)
                        navigateToChatPage(navController, chatId = fork.id)
                    }
                },
                onDelete = {
                    if (loadingJob != null) {
                        vm.showDeleteBlockedWhileGeneratingError()
                    } else {
                        vm.deleteMessage(it)
                    }
                },
                onDeleteMessages = { messages ->
                    if (loadingJob != null) {
                        vm.showDeleteBlockedWhileGeneratingError()
                    } else {
                        vm.deleteMessages(messages)
                    }
                },

                onUpdateMessage = { node -> vm.selectBranch(node) },
                onClickSuggestion = { suggestion ->
                    inputState.editingMessage = null
                    inputState.setMessageText(suggestion)
                },
                onTranslate = { message, locale ->
                    vm.translateMessage(message, locale)
                },
                onClearTranslation = { message ->
                    vm.clearTranslationField(message.id)
                },
                onJumpToMessage = { index ->
                    previewMode = false
                    scope.launch {
                        chatListState.requestScrollToItem(index)
                    }
                },
                onToolApproval = { toolCallId, approved, reason ->
                    vm.handleToolApproval(toolCallId, approved, reason)
                },
                onToolAnswer = { toolCallId, answer ->
                    vm.handleToolAnswer(toolCallId, answer)
                },
                onToggleFavorite = { node ->
                    vm.toggleMessageFavorite(node)
                },
                onConversationSystemPromptChange = { newPrompt ->
                    vm.updateConversation(conversation.copy(customSystemPrompt = newPrompt))
                    vm.saveConversationAsync()
                },
                pluginActions = pluginMessageActions,
                onPluginAction = { pluginAction ->
                    when (pluginAction.action) {
                        "slash" -> {
                            inputState.setMessageText(pluginAction.payload)
                            vm.handleMessageSend(inputState.getContents())
                            inputState.clearInput()
                        }
                        "regenerate" -> conversation.currentMessages.lastOrNull()?.let {
                            vm.regenerateAtMessage(it)
                        }
                        else -> toaster.show("插件动作: ${pluginAction.label}", type = ToastType.Info)
                    }
                },

            )
            }
            }
        }

        if (showFilesSheet) {
            ChatFilesPickerSheet(
                inputState = inputState,
                setting = setting,
                conversation = conversation,
                assistant = assistant,
                chatModel = currentChatModel,
                vm = vm,
                attachmentPickerActions = attachmentPickerActions,
                onStartVoiceMode = onStartVoiceMode,
                onDismiss = { showFilesSheet = false },
            )
        }
    }
}

@Composable
private fun ChatFilesPickerSheet(
    inputState: ChatInputState,
    setting: Settings,
    conversation: Conversation,
    assistant: Assistant,
    chatModel: Model?,
    vm: ChatVM,
    attachmentPickerActions: ChatAttachmentPickerActions,
    onStartVoiceMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showCompressDialog by remember { mutableStateOf(false) }

    fun dismissAll() {
        showCompressDialog = false
        onDismiss()
    }

    val filesSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        sheetState = filesSheetState,
        onDismissRequest = { dismissAll() },
    ) {
        FilesPicker(
            conversation = conversation,
            state = inputState,
            assistant = assistant,
            chatModel = chatModel,
            mcpManager = vm.mcpManager,
            onCompressContext = vm::handleCompressContext,
            onUpdateAssistant = vm::updateAssistant,
            onUpdateWorkspaceCwd = vm::updateWorkspaceCwd,
            showCompressDialog = showCompressDialog,
            onShowCompressDialogChange = { showCompressDialog = it },
            onDismiss = { dismissAll() },
            onTakePic = attachmentPickerActions.onTakePicture,
            onPickImage = attachmentPickerActions.onPickImage,
            onPickVideo = attachmentPickerActions.onPickVideo,
            onPickAudio = attachmentPickerActions.onPickAudio,
            onPickFile = attachmentPickerActions.onPickFile,
            onSketch = attachmentPickerActions.onSketch,
            onStartVoiceMode = if (
                setting.getSelectedASRProvider()?.supportsServerVadVoiceMode == true &&
                voiceState.phase == VoicePhase.Off
            ) {
                {
                    dismissAll()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onStartVoiceMode()
                }
            } else null,
            // 酒馆模式快捷开关：就地写入华灯设置，保持面板不关闭，方便连点确认状态
            onToggleTavernMode = { enabled ->
                vm.updateSettings {
                    it.copy(
                        huadengSettings = it.huadengSettings.copy(enableTavernMode = enabled),
                    )
                }
            },
            onUpdateConversationInjections = vm::updateConversationInjections,
        )
    }
}

// 开场白选择弹窗 — 新对话有多条开场白时自动弹出
@Composable
private fun TopBar(
    settings: Settings,
    assistant: Assistant,
    chatModel: Model?,
    conversation: Conversation,
    bigScreen: Boolean,
    drawerState: DrawerState,
    previewMode: Boolean,
    frontendCardMode: Boolean = false,
    onNewChat: () -> Unit,
    onClickMenu: () -> Unit,
    onUpdateTitle: (String) -> Unit,
    onVoiceCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val titleState = useEditState<String> {
        onUpdateTitle(it)
    }

    // 消息区在 WebView 里时原生列表的顶部渐隐不生效，补一层按主题背景色的遮罩
    val scrimColor = MaterialTheme.colorScheme.background
    val topScrimModifier = if (frontendCardMode) {
        Modifier.drawWithCache {
            val scrimHeight = size.height + 24.dp.toPx()
            val brush = Brush.verticalGradient(
                0f to scrimColor,
                0.6f to scrimColor.copy(alpha = 0.85f),
                1f to scrimColor.copy(alpha = 0f),
                startY = 0f,
                endY = scrimHeight,
            )
            onDrawBehind { drawRect(brush, size = Size(size.width, scrimHeight)) }
        }
    } else Modifier
    TopAppBar(
        modifier = topScrimModifier,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = {
            if (!bigScreen) {
                IconButton(
                    onClick = {
                        // 抽屉已打开时再点一次收起，不必只靠手势划回
                        scope.launch { if (drawerState.isClosed) drawerState.open() else drawerState.close() }
                    }
                ) {
                    Icon(HugeIcons.Menu03, "Messages")
                }
            }
        },
        title = {
            val editTitleWarning = stringResource(R.string.chat_page_edit_title_warning)
            Surface(
                onClick = {
                    if (conversation.messageNodes.isNotEmpty()) {
                        titleState.open(conversation.title)
                    } else {
                        toaster.show(editTitleWarning, type = ToastType.Warning)
                    }
                },
                color = Color.Transparent,
            ) {
                Column {
                    val provider = chatModel?.findProvider(providers = settings.providers, checkOverwrite = false)
                    Text(
                        text = conversation.title.ifBlank { stringResource(R.string.chat_page_new_chat) },
                        maxLines = 1,
                        style = MaterialTheme.typography.bodyMedium,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (chatModel != null && provider != null) {
                        Text(
                            text = "${assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }} / ${chatModel.displayName} (${provider.name})",
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            color = LocalContentColor.current.copy(0.65f),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                            )
                        )
                    }
                }
            }
        },
        actions = {
            // 语音 / 视频通话：仅在 TTS 与 ASR 均已配置时显示
            val ttsReady = settings.getSelectedTTSProvider() != null
            val asrReady = settings.getSelectedASRProvider() != null
            if (ttsReady && asrReady) {
                IconButton(onClick = onVideoCall) {
                    Icon(HugeIcons.Video01, contentDescription = stringResource(R.string.chat_video_call))
                }
                IconButton(onClick = onVoiceCall) {
                    Icon(HugeIcons.Telephone, contentDescription = stringResource(R.string.chat_voice_call))
                }
            }
            if (!settings.displaySetting.hideTopBarListButton) {
                IconButton(onClick = onClickMenu) {
                    Icon(
                        if (previewMode) HugeIcons.Cancel01 else HugeIcons.LeftToRightListBullet,
                        contentDescription = null,
                    )
                }
            }
            if (!settings.displaySetting.hideTopBarNewChatButton) {
                IconButton(onClick = onNewChat) {
                    Icon(HugeIcons.MessageAdd01, contentDescription = null)
                }
            }
        },
    )
    titleState.EditStateContent { title, onUpdate ->
        AlertDialog(
            onDismissRequest = { titleState.dismiss() },
            title = { Text(stringResource(R.string.chat_page_edit_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = onUpdate,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { titleState.confirm() }) {
                    Text(stringResource(R.string.chat_page_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { titleState.dismiss() }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }
}

@Composable
private fun GreetingPickerDialog(
    greetings: List<String>,
    currentGreeting: String,
    onSelect: (Int, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CustomColors.listItemColors.containerColor,
        dragHandle = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chat_page_select_opening),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                }) {
                    Icon(HugeIcons.Cancel01, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(greetings) { index, greeting ->
                val isSelected = greeting == currentGreeting
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isSelected) { if (!isSelected) onSelect(index, greeting) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            CustomColors.listItemColors.containerColor,
                    ),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(24.dp),
                        )
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onSurface,
                            lineHeight = 20.sp,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.chat_page_opening_current),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}


// 前端卡动作名，页面回传时据此分流到原生能力
private val WEB_ACTIONS = setOf("copy", "delete", "regenerate", "translate", "favorite", "share", "edit", "speak", "menu")

// ChatPage 与 ChatPageContent 共用同一份判定：只有「对话兼容模式」整页交给 WebView
private fun resolveFrontendCardMode(setting: Settings, conversation: Conversation): Boolean =
    setting.getAssistantOf(conversation).frontendCardMode == FrontendCardMode.CONVERSATION

// The former local bucket has no conversation identity. Retain it only as evidence.
internal fun isLegacyVariableScope(scope: String) = scope.lowercase() in setOf("chat", "local", "global")

// WebView 变量域：从设置里取出各个作用域
private fun buildVariablesJson(settings: Settings): String =
    kotlinx.serialization.json.buildJsonObject {
        settings.huadengSettings.webviewVariables.filterKeys { !isLegacyVariableScope(it) }.forEach { (scope, vars) ->
            put(scope, kotlinx.serialization.json.JsonObject(vars))
        }
    }.toString()

// 页面回传的变量域快照，转成可持久化的结构（保留原始 JSON 类型）
private fun parseVariablesJson(json: String): Map<String, Map<String, kotlinx.serialization.json.JsonElement>> = runCatching {
    val obj = kotlinx.serialization.json.Json.parseToJsonElement(json) as? kotlinx.serialization.json.JsonObject
        ?: return emptyMap()
    obj.mapValues { (_, value) -> (value as? kotlinx.serialization.json.JsonObject)?.toMap().orEmpty() }
}.getOrDefault(emptyMap())
