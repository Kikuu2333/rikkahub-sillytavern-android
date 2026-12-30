host=(env['root']/'ui/pages/chat/ChatSlashHost.kt').read_text()
slash=(d/'st/script/StSlashExecutor.kt').read_text()
part=env['between']
(o/'StSlashParser.kt').write_text((d/'st/script/StSlashParser.kt').read_text())
(o/'Toggle.kt').write_text('''package fixture
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.data.st.script.StSlashParser
class Toggle(var s:Settings) {
 fun currentAssistant()=s.assistants.single()
 fun commitSettings(f:(Settings)->Settings){s=f(s)}
 fun unavailable(c:String):String=error(c)
'''+part(host,'        override fun toggleRegex(','        override fun setInput(').replace('override fun','fun')+
part(slash,'    private fun resolveRest(','    private inline fun insertCmd(')+part(slash,'    private fun isTrueBoolean(', '    /** 官方 isFalseBoolean')+'''
 fun run(line:String):String{
 val seg=StSlashParser.parse(line).single()
 val host=this
 val rawArgs=seg.args
 val pipe=""
 val isFirst=true
 val assistant=currentAssistant()
 val unnamed=rawArgs
 return when(seg.command) {
'''+part(slash,'        "regex", "regex-toggle" -> {','        // ———— 算术')+
part(host,'                "regex-state", "regex-preset" -> {','                "tag-list" ->')+'''
 else -> error(line)
 }
 }
}
''')
(o/'StClosure.kt').write_text((d/'st/script/StClosure.kt').read_text())
