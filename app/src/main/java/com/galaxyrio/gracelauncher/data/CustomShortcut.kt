package com.galaxyrio.gracelauncher.data

/** A user-made shortcut searchable by name. Target is `app:<app key>` or `url:<https URL>`. */
data class CustomShortcut(val name: String, val target: String) {
    val isApp: Boolean get() = target.startsWith("app:")
    val appKey: String? get() = target.removePrefix("app:").takeIf { isApp }
    val url: String? get() = target.removePrefix("url:").takeIf { target.startsWith("url:") }

    companion object {
        fun forApp(name: String, appKey: String) = CustomShortcut(name.trim(), "app:${appKey.trim()}")
        fun forUrl(name: String, url: String) = CustomShortcut(name.trim(), "url:${url.trim()}")
    }
}
