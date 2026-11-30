package com.kilowhat.app.data.network

import android.content.Context
import com.kilowhat.app.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The two server addresses the app talks to. Both are normalized and end with "/". */
data class ServerConfig(
    val backendUrl: String,
    val simulatorUrl: String
) {
    companion object {
        const val BACKEND_PORT = 8080
        const val SIMULATOR_PORT = 8001

        /** Build-time values, used until the user saves their own. */
        val DEFAULT = ServerConfig(
            backendUrl = withTrailingSlash(BuildConfig.BACKEND_BASE_URL),
            simulatorUrl = withTrailingSlash(BuildConfig.SIMULATOR_BASE_URL)
        )

        /**
         * Turns what the user typed into a usable base URL, or returns null if it is invalid.
         *
         * A bare address such as "192.168.1.5" becomes "http://192.168.1.5:<defaultPort>/".
         * If the user types a scheme (http:// or https://), the port is left exactly as typed.
         */
        fun normalizeUrl(input: String, defaultPort: Int): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null

            val hasScheme = trimmed.contains("://")
            val parsed = (if (hasScheme) trimmed else "http://$trimmed").toHttpUrlOrNull()
                ?: return null
            if (parsed.query != null || parsed.fragment != null) return null

            val hasPort = Regex(":\\d+$").containsMatchIn(trimmed.substringBefore('/'))
            val url = if (!hasScheme && !hasPort) {
                parsed.newBuilder().port(defaultPort).build()
            } else {
                parsed
            }
            return withTrailingSlash(url.toString())
        }

        private fun withTrailingSlash(url: String): String =
            if (url.endsWith("/")) url else "$url/"
    }
}

/** Persists the user's server addresses across app restarts. */
class ServerConfigStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("server_config", Context.MODE_PRIVATE)

    fun load(): ServerConfig = ServerConfig(
        backendUrl = loadUrl(KEY_BACKEND, ServerConfig.BACKEND_PORT, ServerConfig.DEFAULT.backendUrl),
        simulatorUrl = loadUrl(KEY_SIMULATOR, ServerConfig.SIMULATOR_PORT, ServerConfig.DEFAULT.simulatorUrl)
    )

    /**
     * Values equal to the build-time default are not stored, so a later build with a
     * different default still takes effect for users who never overrode it.
     */
    fun save(config: ServerConfig) {
        val editor = prefs.edit()
        if (config.backendUrl == ServerConfig.DEFAULT.backendUrl) {
            editor.remove(KEY_BACKEND)
        } else {
            editor.putString(KEY_BACKEND, config.backendUrl)
        }
        if (config.simulatorUrl == ServerConfig.DEFAULT.simulatorUrl) {
            editor.remove(KEY_SIMULATOR)
        } else {
            editor.putString(KEY_SIMULATOR, config.simulatorUrl)
        }
        editor.apply()
    }

    private fun loadUrl(key: String, defaultPort: Int, fallback: String): String =
        prefs.getString(key, null)
            ?.let { ServerConfig.normalizeUrl(it, defaultPort) }
            ?: fallback

    private companion object {
        const val KEY_BACKEND = "backend_url"
        const val KEY_SIMULATOR = "simulator_url"
    }
}
