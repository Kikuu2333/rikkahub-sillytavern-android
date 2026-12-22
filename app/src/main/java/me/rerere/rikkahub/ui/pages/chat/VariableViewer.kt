package me.rerere.rikkahub.ui.pages.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.utils.l10n
import kotlin.uuid.Uuid

@Composable
internal fun VariableViewer(
    owner: Uuid,
    conversation: StateFlow<Conversation>,
    scopes: Map<String, String>,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val jobs = rememberCoroutineScope()
    var automatic by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember(scopes) { mutableStateOf(VariableTarget()) }
    var query by remember { mutableStateOf("") }
    val observer = remember(owner, scopes) { VariableObserver(owner, scopes.keys) }
    var snapshot by remember(owner) { mutableStateOf(conversation.value) }
    var sample by remember(owner, selected) { mutableStateOf<VariableSample?>(null) }
    LaunchedEffect(observer, selected, automatic, refresh) {
        observer.watch(conversation, selected, automatic).flowOn(Dispatchers.Default).collect { (live, reading) ->
            snapshot = live
            sample = reading
        }
        if (conversation.value.id != owner) dismiss()
    }
    if (snapshot.id != owner) return

    val nodes = snapshot.messageNodes
    val floor = selected.node?.let { id -> nodes.indexOfFirst { it.id == id } } ?: -1
    val node = nodes.getOrNull(floor)
    val swipe = node?.messages?.indexOfFirst { it.id == selected.swipe } ?: -1
    val page = node?.messages?.getOrNull(swipe)
    fun selectFloor(index: Int) {
        val row = nodes.getOrNull(index)
        selected = VariableTarget("message", row?.id, row?.messages?.getOrNull(row.selectIndex)?.id)
    }
    fun floorName(index: Int): String {
        val row = nodes[index]
        val message = row.messages.getOrNull(row.selectIndex)
        return listOfNotNull("#$index", message?.role?.name, message?.name?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
    }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(.96f).fillMaxHeight(.92f),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l10n("查看变量", "Variables"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = dismiss) { Text(l10n("关闭", "Close")) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    val keys = scopes.keys.toList()
                    VariablePicker(scopes.getValue(selected.scope), keys.size, { scopes.getValue(keys[it]) }) {
                        if (keys[it] == "message") selectFloor(nodes.lastIndex)
                        else selected = VariableTarget(keys[it])
                    }
                    if (selected.scope == "message") {
                        VariablePicker(
                            if (node == null) l10n("选楼层", "Floor") else floorName(floor),
                            nodes.size, { floorName(nodes.lastIndex - it) },
                        ) { selectFloor(nodes.lastIndex - it) }
                        if (node != null) {
                            VariablePicker(
                                "Swipe ${if (swipe >= 0) swipe + 1 else "–"}/${node.messages.size}",
                                node.messages.size, { "Swipe ${it + 1}" + if (it == node.selectIndex) " ✓" else "" },
                            ) { selected = selected.copy(swipe = node.messages[it].id) }
                        }
                    }
                }
                if (selected.scope == "message") {
                    val latest = nodes.indexOfLast { it.messages.getOrNull(it.selectIndex)?.hasMessageVariables == true }
                    val status = when {
                        page == null -> l10n("无此消息页", "Page unavailable")
                        page.hasMessageVariables -> l10n("已绑定", "Bound")
                        else -> l10n("未绑定", "Unbound")
                    }
                    val last = if (latest < 0) l10n("无", "none") else "#$latest"
                    Text(
                        "$status · rev ${page?.mvuRevision ?: "–"} · " + l10n("最新已绑定 $last", "Latest bound $last"),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text(l10n("搜索名称、路径或值", "Search names, paths or values")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val current = sample
                var copied by remember(current) { mutableStateOf<String?>(null) }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { automatic = !automatic }) {
                        Text(if (automatic) l10n("暂停自动刷新", "Pause") else l10n("恢复自动刷新", "Resume"))
                    }
                    TextButton(onClick = { refresh++ }) { Text(l10n("刷新", "Refresh")) }
                    FilledTonalButton(enabled = current?.value != null, onClick = {
                        jobs.launch {
                            val json = withContext(Dispatchers.Default) { current?.value?.toString() } ?: return@launch
                            copied = try {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("JSON", json))
                                l10n("已复制", "Copied")
                            } catch (_: RuntimeException) {
                                l10n("复制失败", "Copy failed")
                            }
                        }
                    }) { Text(copied ?: l10n("复制 JSON", "Copy JSON")) }
                }
                Text(
                    l10n("高亮仅表示最近两次观测间的变化", "Highlights compare observed snapshots only"),
                    style = MaterialTheme.typography.labelSmall,
                )
                when {
                    current?.unreadable == true -> Text(l10n("无法解析存档 JSON", "Unreadable JSON"))
                    current?.value != null -> key(selected) { VariableTree(current, query) }
                }
            }
        }
    }
}

@Composable
private fun VariablePicker(title: String, size: Int, label: (Int) -> String, select: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, enabled = size > 0) { Text("$title ▾") }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { open = false }) { Text(l10n("取消", "Cancel")) } },
            text = {
                LazyColumn {
                    items(size) { i ->
                        Text(label(i), Modifier.fillMaxWidth().clickable { open = false; select(i) }.padding(14.dp))
                    }
                }
            },
        )
    }
}

@Composable
private fun VariableTree(sample: VariableSample, query: String) {
    var expanded by remember { mutableStateOf(setOf("")) }
    val rows by produceState(emptyList<VariableRow>(), sample.value, sample.previous, expanded, query) {
        val paths = expanded
        value = withContext(Dispatchers.Default) { sample.rows(paths, query) }
    }
    if (rows.isEmpty()) Text(l10n("没有匹配的键或值", "No matching keys or values"))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(rows, key = { it.path }) { row ->
            val path = row.path
            val arrow = when {
                !row.expandable -> ""
                path in expanded || query.isNotBlank() -> "▾ "
                else -> "▸ "
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (row.changed) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().clickable(enabled = row.expandable && query.isBlank()) {
                    expanded = if (path in expanded) expanded - path else expanded + path
                },
            ) {
                val label = if (path.isEmpty()) "$" else path
                val value = if (row.removed) l10n("已移除", "Removed") else row.text
                Text(
                    "$arrow$label  $value",
                    modifier = Modifier.padding(10.dp).padding(start = (row.depth.coerceAtMost(6) * 8).dp),
                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}
