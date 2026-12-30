package dev.bhavyam.min.modules.plugins

import android.content.Intent
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.settings.Toggle

/**
 * Search columns from other apps. Any installed app that offers a content provider for
 * [ACTION] (see `docs/PLUGINS.md`) shows up on the Plugins page, switched off until the user turns it on.
 * Plugins are found when min starts.
 */
object PluginsModule : Module {
    override val id = "plugins"
    override val order = 500

    const val ACTION = "dev.bhavyam.min.plugin.SEARCH"

    override fun install(host: ModuleHost) {
        val pm = host.context.packageManager
        val found = pm.queryIntentContentProviders(Intent(ACTION), 0).mapNotNull { it.providerInfo }
            .filter { it.exported && !it.authority.isNullOrEmpty() }
            .sortedBy { it.authority }
        for (info in found) {
            val label = info.loadLabel(pm).toString().ifBlank { info.packageName }
            val app = info.applicationInfo.loadLabel(pm).toString()
            val toggle = Toggle("plugin_${info.authority.substringBefore(';')}", label, "From $app", false)
            host.searchProvider(PluginProvider(host, info, label, toggle))
            host.plugin(toggle)
        }
    }
}
