package me.rerere.rikkahub.capability

import java.util.Locale

// Expand only resources actually referenced by the component, preserving their order.
internal fun String.withChineseLabels(xml: String): String {
    val labels = Regex("""<string name="(\w+)">([^<]*)</string>""").findAll(xml)
        .associate { it.groupValues[1] to it.groupValues[2] }
    return Regex("""R\.string\.(\w+)""").replace(this) { ref ->
        labels[ref.groupValues[1]]?.let { "\"$it\"" } ?: ref.value
    }
}

internal inline fun <T> localized(locale: Locale, check: () -> T): T {
    val previous = Locale.getDefault()
    return try {
        Locale.setDefault(locale)
        check()
    } finally {
        Locale.setDefault(previous)
    }
}
