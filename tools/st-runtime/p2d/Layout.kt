// JVM collaborators for layout.py. Placeholders receive the actual measure bodies.
import kotlin.math.max
import kotlin.math.roundToInt

data class Constraints(val minWidth:Int=0, val maxWidth:Int=Infinity, val minHeight:Int=0, val maxHeight:Int=Infinity) {
    companion object {
        const val Infinity = Int.MAX_VALUE
        fun fixed(w:Int,h:Int) = Constraints(w,w,h,h)
    }
    val hasBoundedHeight get()=maxHeight!=Infinity
    val hasBoundedWidth get()=maxWidth!=Infinity
    fun copyMaxDimensions()=copy(minHeight=0,minWidth=0)
}
object LayoutParams { const val MATCH_PARENT = -1; const val WRAP_CONTENT = -2 }
object MeasureSpec {
    const val EXACTLY = 1; const val AT_MOST = 2; const val UNSPECIFIED = 0
    fun makeMeasureSpec(size:Int, mode:Int):Int {
        if (mode == EXACTLY) return size
        check(mode == UNSPECIFIED && size == 0)
        return -1
    }
}
private enum class Direction { Both, Vertical, Horizontal }
private class Placeable(val width:Int,val height:Int)
private class Measurable(val matchesParentSize:Boolean,val measure:(Constraints)->Placeable)
private fun layout(w:Int,h:Int,placement:()->Unit)=Placeable(w,h)
private fun placeInBox(vararg args:Any) {}
private fun Float.fastRoundToInt()=roundToInt()
private fun Int.fastCoerceIn(min:Int,max:Int)=coerceIn(min,max)
private fun Placeable.placeRelative(x:Int,y:Int) {}
private fun <T> List<T>.fastForEachIndexed(block:(Int,T)->Unit)=forEachIndexed(block)
private fun fill(measurable:Measurable,constraints:Constraints):Placeable {
    val fraction=1f
    val direction=Direction.Both
    // FILL
}
private fun box(measurables:List<Measurable>,constraints:Constraints):Placeable {
    val propagateMinConstraints=false
    val alignment=0
    val layoutDirection=0
    // BOX
}
private fun measure(match:Boolean,dp:Int):Int {
    val constraints=Constraints.fixed(990,2401)
    val isVertical=true
    // LAZY
    check(!childConstraints.hasBoundedHeight)
    val height=(dp*2.75f).roundToInt()
    val outer=Constraints(990,990,if(dp==0) 220 else height,if(dp==0) childConstraints.maxHeight else height)
    var spec=-2
    val native=Measurable(false) {
        spec=obtainMeasureSpec(it.minHeight,it.maxHeight,LayoutParams.MATCH_PARENT)
        // Model a WebView with zero intrinsic height before content is ready.
        Placeable(it.maxWidth,max(0,spec))
    }
    val items=mutableListOf(Measurable(match){ if(match) native.measure(it) else fill(native,it) })
    if(dp==0) items.add(Measurable(false){Placeable(55,55)})
    check(box(items,outer).height==max(height,220))
    return spec
}

// Fake view and clock exercise the production PanelContainer's logging and cancellation only.
class Context
class MotionEvent
class Rect { fun flattenToString()="0 0 990 220" }
object IntSize { val Zero=0 }
open class View {
    val measuredWidth=990; val measuredHeight=220; val width=990; val height=220
    val isAttachedToWindow=true; val isLaidOut=true; val isLayoutRequested=false
    val isShown=true; val visibility=0; val alpha=1f; val isHardwareAccelerated=true; val layerType=0
}
class WebView:View() {
    var reply:((String?)->Unit)?=null
    fun evaluateJavascript(s:String, cb:(String?)->Unit) { reply=cb }
    fun getGlobalVisibleRect(rect:Rect)=true
}
open class FrameLayout(ctx:Context):View() {
    val child=WebView()
    fun getChildAt(i:Int):View?=child
    open fun onAttachedToWindow(){}
    open fun onDetachedFromWindow(){}
    open fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int){}
    open fun onInterceptTouchEvent(ev:MotionEvent)=false
}
class PanelMountState { var mounted=true; var webView:WebView?=null; var isDisposed=false }
object Looper { fun getMainLooper()=0 }
class Handler(l:Int) {
    companion object {
        val tasks=sortedMapOf<Long,()->Unit>()
        fun runAll(){ while(tasks.isNotEmpty()) tasks.remove(tasks.firstKey())!!() }
    }
    fun postDelayed(r:()->Unit,ms:Long){tasks[ms]=r}
    fun post(r:()->Unit)=r()
    fun removeCallbacksAndMessages(token:Any?)=tasks.clear()
}
object TavernRuntimeManager {
    var panelLogGeneration=0L
    val logs=mutableListOf<String>()
    fun appendLog(level:String,text:String){logs.add(text)}
}
fun main(){
    check(measure(false,0)==-1 && measure(true,0)==220)
    println("initial box=220px, before UNSPECIFIED(0), after EXACTLY(220)")
    val samples=listOf(listOf(86), listOf(86,667),listOf(932,931),listOf(2925),listOf(3765,3841),listOf(873))
    val expected=listOf(listOf(237),listOf(237,1834),listOf(2563,2560),listOf(4095),listOf(4095,4095),listOf(2401))
    samples.forEachIndexed { i,seq ->
        val sizes=seq.map { raw ->
            val dp=computePanelHeightConstraint(raw,2.75f).first
            check(measure(false,dp)==measure(true,dp))
            measure(true,dp)
        }
        check(sizes==expected[i])
        println("$seq -> $sizes px")
    }
    val log=TavernRuntimeManager.logs
    run {
        val state=PanelMountState().apply { mounted=false }
        val owner=PanelGeometry()
        val container=PanelContainer(Context(),owner,state)
        state.webView=container.child
        container.observeOwner(owner,2.75f,873)
        container.onAttachedToWindow()
        container.observeHeight(86)
        check(log.isEmpty())
        state.mounted=true
        container.begin("mount")
        check(log.size==2 && log.last().contains("raw=86"))
        container.onDetachedFromWindow()
        container.markRestored()
        container.onAttachedToWindow()
        check(log.size==2 && Handler.tasks.isEmpty())
        container.observeOwner(PanelGeometry(86),2.75f,873)
        check(log.size==3 && log.last().contains("reason=restore") && log.last().contains("ownerMatch=false"))
        container.onDetachedFromWindow()
        println("early height and restored owner OK")
    }
    for (action in listOf("detach","stop","dispose","generation","replace","remount","normal")){
        val state=PanelMountState()
        val owner=PanelGeometry()
        val container=PanelContainer(Context(),owner,state)
        state.webView=container.child
        container.observeOwner(owner,2.75f,873)
        container.onAttachedToWindow()
        log.clear()
        for(raw in listOf(3765,3841)){
            owner.requestedDp=computePanelHeightConstraint(raw,2.75f).first
            container.observeHeight(raw)
        }
        check(owner.changes==1 && log.size==2)
        check(Handler.tasks.keys.toList()==listOf(500L,3000L,8000L))
        val oldReply=container.child.reply!!
        when(action){
            "detach" -> container.onDetachedFromWindow()
            "stop" -> container.stopSampling()
            "dispose" -> state.isDisposed=true
            "generation" -> TavernRuntimeManager.panelLogGeneration++
            "replace" -> state.webView=null
            "remount" -> container.begin("mount")
        }
        if(action in listOf("stop","detach","remount")) check(Handler.tasks.isEmpty())
        log.clear()
        oldReply("[873,873,2.75,86,667,360]")
        Handler.runAll()
        if(action=="normal"){
            check(log.size==4 && log.last().contains("+8000"))
            repeat(30){ container.observeOwner(owner,2.75f,500+it) }
            check(log.size==10) // 12 native samples minus mount and two heights, plus one JS answer
        } else check(log.isEmpty())
        println("$action OK")
    }
}
