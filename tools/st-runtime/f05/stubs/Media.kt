package me.rerere.ai.util
data class EncodedImage(val base64: String, val mimeType: String = "image/png")
// No Android file codecs here. Mirror the supported data URL and remote image branches.
fun me.rerere.ai.ui.UIMessagePart.Image.encodeBase64(withPrefix:Boolean=true) = runCatching {
    require(url.startsWith("data:") || url.startsWith("http"))
    EncodedImage(url, if (url.startsWith("data:")) url.substringAfter("data:").substringBefore(";") else "image/png")
}
fun me.rerere.ai.ui.UIMessagePart.Video.encodeBase64(withPrefix:Boolean=true): Result<String> = error("Android video codec unavailable")
fun me.rerere.ai.ui.UIMessagePart.Audio.encodeBase64(withPrefix:Boolean=true): Result<String> = error("Android audio codec unavailable")
