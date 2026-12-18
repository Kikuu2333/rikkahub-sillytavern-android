package me.rerere.ai.provider
class ProviderManager(private val provider: Provider<ProviderSetting>) {
    fun getProviderByType(setting: ProviderSetting) = provider
}
