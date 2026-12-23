"""Compile the actual bridge and card model with the standalone f05 JVM classpath."""
import os
from pathlib import Path
import subprocess
import tempfile

data = Path('app/src/main/java/me/rerere/rikkahub/data')
runtime = data / 'st/runtime'
model = (data / 'model/Assistant.kt').read_text()
cp = os.pathsep.join([os.environ['F05_OUT'], *map(str, Path(os.environ['F05_LIB']).glob('*.jar'))])
with tempfile.TemporaryDirectory() as temp:
    out = Path(temp)
    (out / 'Model.kt').write_text('''package me.rerere.rikkahub.data.model
import kotlin.uuid.Uuid
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.*

data class Assistant(val id:Uuid=Uuid.random(), val name:String="Probe", val talkativeness:Float=0.5f,
    val modeInjectionIds:Set<Uuid> = emptySet(), val lorebookIds:Set<Uuid> = emptySet(),
    val tavernData:TavernCharacterData?=null)
''' + model[model.index('@Serializable\nenum class InjectionPosition'):model.index('fun getTriggeredInjections')].rsplit('/**', 1)[0])
    (out / 'Settings.kt').write_text('''package me.rerere.rikkahub.data.datastore
import me.rerere.rikkahub.data.model.*
data class Flags(val enableConversationPromptBinding: Boolean = true)
data class Settings(val assistants:List<Assistant>, val lorebooks:List<Lorebook>,
    val huadengSettings: Flags = Flags(), val modeInjections:List<PromptInjection.ModeInjection> = emptyList())
''')
    binding = (data / 'model/ConversationConfig.kt').read_text()
    (out / 'Binding.kt').write_text("""package me.rerere.rikkahub.data.datastore
import kotlin.uuid.Uuid
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
fun Settings.getStoredAssistantOf(c: Conversation) = assistants.single { it.id == c.assistantId }
fun Settings.effective(c: Conversation) = getStoredAssistantOf(c).copy(lorebookIds = boundLorebookIds(c))
""" + binding.split("private fun Settings.boundLorebookIds", 1)[1].split("/**", 1)[0]
        .replace("(conversation: Conversation)", "private fun Settings.boundLorebookIds(conversation: Conversation)"))
    sources = [runtime / name for name in ['TavernScripts.kt', 'TavernScriptCompat.kt', 'TavernScriptStore.kt']]
    probe = Path(__file__).with_name('BridgeProbe.kt.in')
    (out / 'BridgeProbe.kt').write_text(probe.read_text())
    subprocess.run(['java', '-cp', cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-cp', cp, '-d', out, data / 'model/TavernCard.kt', *sources, *out.glob('*.kt')], check=True)
    subprocess.run(['java', '-cp', str(out) + os.pathsep + cp, 'BridgeProbeKt'], check=True)
