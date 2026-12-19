package androidx.compose.ui.util
inline fun <T> List<T>.fastForEachIndexed(action: (Int,T) -> Unit) = forEachIndexed(action)
