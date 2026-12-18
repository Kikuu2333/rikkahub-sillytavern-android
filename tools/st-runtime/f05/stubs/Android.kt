package android.content
class Context {
    val filesDir = java.io.File(".")
    val cacheDir = filesDir
    fun getString(id: Int, vararg args: Any) = "resource $id"
}
