package android.content
class Context {
    val assets = Assets()
    class Assets { fun open(path: String) = java.io.File("app/src/main/assets", path).inputStream() }
    val filesDir = java.io.File(".")
    val cacheDir = filesDir
    fun getString(id: Int, vararg args: Any) = "resource $id"
}
