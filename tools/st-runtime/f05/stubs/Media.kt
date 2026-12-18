package me.rerere.ai.util
data class EncodedImage(val base64: String)
fun me.rerere.ai.ui.UIMessagePart.Image.encodeBase64() = Result.success(EncodedImage(url))
fun logRequestBody(tag:String, method:String, body:()->String) {}
