package dev.bhavyam.min.cli

import android.text.format.DateUtils
import dev.bhavyam.min.LauncherUi
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.apps.AppEntry
import dev.bhavyam.min.music.LyricsState
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.Choice
import dev.bhavyam.min.settings.Feel
import dev.bhavyam.min.settings.SettingItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.Text
import dev.bhavyam.min.settings.Toggle
import dev.bhavyam.min.theme.DesignFile
import dev.bhavyam.min.theme.SavedDesign
import java.io.File

/** The adb command table: each command is a name, its arguments, a line of help and what it does. */
class Commands(private val app: MinApp) {

    class Reply private constructor(val ok: Boolean, val text: String) {
        companion object {
            fun ok(text: String) = Reply(true, text)
            fun error(text: String) = Reply(false, "error: $text")
        }
    }

    private class Command(val name: String, val args: String, val help: String, val run: (String) -> Reply)

    private val commands: List<Command> = listOf(
        Command("help", "", "this list") { Reply.ok(help()) },
        Command("status", "", "what the launcher is showing, and counts") { Reply.ok(status()) },
        Command("search", "<query>", "the top hit, then each section, as the search screen shows them") { q ->
            if (q.isEmpty()) Reply.error("usage: search <query>") else Reply.ok(search(q))
        },
        Command("open_app", "<name>", "launch the best matching app") { q ->
            withApp(q) { found ->
                val ui = app.ui
                if (ui != null) ui.run(found, null) else app.apps.launch(found, null)
                Reply.ok("ok: opened ${found.label}")
            }
        },
        Command("list_home", "", "home's groups, each with what's in it, top to bottom") { Reply.ok(listHome()) },
        Command("add_to_home", "<query>", "put the best result at the end of the first group") { q ->
            withItem(q, "result", { true }) { found ->
                if (app.engine.find(found.id) == null) Reply.error("${found.title} can't live on home (it's worked out from what was typed)")
                else if (found.id in app.groups) Reply.ok("ok: ${found.title} is already on home")
                else {
                    app.groups.add(found.id)
                    Reply.ok("ok: added ${found.title} to home")
                }
            }
        },
        Command("remove_from_home", "<query>", "take the best matching thing off home") { q ->
            withItem(q, "thing on home", { it.id in app.groups }) { found ->
                app.groups.remove(found.id)
                Reply.ok("ok: removed ${found.title} from home")
            }
        },
        Command("export_design", "", "write home as it looks now (its look, its groups, its photo) to a file to pull") { Reply.ok(exportDesign()) },
        Command("rename_group", "<number> [name]", "name a group (1 is the top one); no name clears it") { args ->
            val parts = args.split(WHITESPACE, limit = 2)
            val group = parts[0].toIntOrNull()?.minus(1)
            if (group == null || group !in app.groups.all.indices) Reply.error("which group? 1..${app.groups.all.size}, got \"${parts[0]}\"")
            else {
                app.groups.rename(group, parts.getOrElse(1) { "" })
                Reply.ok("ok: group ${group + 1} is " + app.groups.all[group].name.ifEmpty { "unnamed" })
            }
        },
        Command("open_settings", "", "show settings") { withUi { it.openSettings(); Reply.ok("ok: settings open") } },
        Command("close_settings", "", "hide settings") { withUi { it.closeSettings(); Reply.ok("ok: settings closed") } },
        Command("open_search", "[query]", "pull down search, optionally typing a query") { q ->
            withUi { it.openSearch(q); Reply.ok(if (q.isEmpty()) "ok: search open" else "ok: search open for \"$q\"") }
        },
        Command("close_search", "", "push search back up") { withUi { it.closeSearch(); Reply.ok("ok: search closed") } },
        Command("open_widgets", "", "slide home up to the widgets page") {
            withUi { if (app.settings[SettingsRegistry.WIDGETS]) { it.openWidgets(); Reply.ok("ok: widgets open") } else Reply.error("the widgets page is off (set_setting widgets_page on)") }
        },
        Command("close_widgets", "", "slide home back down") { withUi { it.closeWidgets(); Reply.ok("ok: widgets closed") } },
        Command("get_setting", "[key]", "one setting, or all of them") { key ->
            if (key.isEmpty()) Reply.ok(app.settingValues.joinToString("\n") { "${it.key} = ${valueOf(it)}" })
            else setting(key)?.let { Reply.ok("${it.key} = ${valueOf(it)}") } ?: unknownSetting(key)
        },
        Command("set_setting", "<key> <value>", "change a setting (get_setting lists the keys)") { args ->
            val parts = args.split(WHITESPACE, limit = 2)
            if (parts.size < 2) Reply.error("usage: set_setting <key> <value>") else setSetting(parts[0], parts[1])
        },
        Command("music_mode", "[on|off]", "show or toggle Music Mode on home") { arg -> musicMode(arg) },
        Command("now_playing", "", "current track, playback state and Spotify status") { Reply.ok(nowPlaying()) },
        Command("lyrics", "", "current lyrics state and lines for the playing track") { Reply.ok(lyrics()) },
    )

    fun run(line: String): Reply {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return Reply.error("no command given (try: help)")
        val parts = trimmed.split(WHITESPACE, limit = 2)
        val command = commands.firstOrNull { it.name == parts[0].lowercase() }
            ?: return Reply.error("unknown command \"${parts[0]}\" (try: help)")
        return command.run(parts.getOrElse(1) { "" }.trim())
    }

    private fun help(): String = commands.joinToString("\n") { c ->
        "${"${c.name} ${c.args}".trim().padEnd(HELP_COLUMN)} ${c.help}"
    }

    /** Home as one design file, where adb can reach it. */
    private fun exportDesign(): String {
        val look = app.theme.own()
        val photo = if (look.wallOn) app.wallpaper.open()?.use { it.readBytes() } else null
        val file = File(app.getExternalFilesDir(null), DesignFile.NAME)
        file.writeText(DesignFile.write(SavedDesign(look, app.groups.all), photo))
        return file.path
    }

    private fun status(): String {
        val ui = app.ui
        return listOf(
            "launcher: " + if (ui == null) "not running" else "running",
            "search: " + when {
                ui == null -> "-"
                ui.isSearchOpen -> "open \"${ui.query}\""
                else -> "closed"
            },
            "settings: " + if (ui?.isSettingsOpen == true) "open" else "closed",
            "widgets: " + (if (!app.settings[SettingsRegistry.WIDGETS]) "off" else if (ui?.isWidgetsOpen == true) "open" else "closed") + ", ${app.widgetPage.all.size} on the page",
            "music_mode: " + if (app.settings[SettingsRegistry.MUSIC_MODE]) "on" else "off",
            "apps: ${app.apps.apps.size}" + if (app.apps.isLoaded) "" else " (loading)",
            "home: ${app.groups.all.size} groups, ${app.groups.all.sumOf { it.items.size }} things",
            "search sources: ${app.engine.sourceLabels.joinToString()}",
        ).joinToString("\n")
    }

    /**
     * Runs [query] through the shared engine, then puts the engine back on the screen's query. Holds
     * the engine's lock throughout, so the search thread can't run in between.
     */
    private fun search(query: String): String = synchronized(app.engine) {
        val engine = app.engine
        val previous = engine.query.text
        engine.search(query)
        val top = engine.top?.let { "top: ${line(it)}" } ?: "top: (none)"
        val text = top + engine.sections.joinToString("") { section ->
            val more = if (section.hidden > 0) "\n  (+${section.hidden} more)" else ""
            "\n${section.category?.label?.uppercase()}" + section.items.joinToString("") { "\n  ${line(it)}" } + more
        } + engine.offers.joinToString(" · ", prefix = "\nbeside the bar: ") { it.shortTitle }.takeIf { engine.offers.isNotEmpty() }.orEmpty()
        engine.search(previous)
        text
    }

    /** A result as the screen shows it: its name, its detail, and its ways when it has several. */
    private fun line(item: SearchItem): String {
        val detail = item.detail?.let { " · $it" } ?: ""
        val ways = if (item.actions.size > 1) " [" + item.actions.joinToString(" / ") { it.label } + "]" else ""
        return item.title + detail + ways
    }

    /** Each group (its name, or its number) and what's in it; ids search can't find now are shown as ids. */
    private fun listHome(): String = app.groups.all.withIndex().joinToString("\n") { (i, g) ->
        val head = g.name.ifEmpty { "group ${i + 1}" } + (g.at?.let { " at ${it.encode()}" } ?: "")
        head + g.items.joinToString("") { "\n  " + (app.engine.find(it)?.let(::line) ?: it) }
    }.ifEmpty { "(nothing on home)" }

    private fun withApp(query: String, action: (AppEntry) -> Reply): Reply = withItem(query, "app", { it is AppEntry }) { action(it as AppEntry) }

    /** The best result for [query] that is [accepted], ranked exactly as the search screen ranks. */
    private fun withItem(query: String, what: String, accepted: (SearchItem) -> Boolean, action: (SearchItem) -> Reply): Reply {
        if (query.isEmpty()) return Reply.error("which $what? give a name")
        if (!app.apps.isLoaded) return Reply.error("apps are still loading, try again")
        val engine = app.engine
        val found = synchronized(engine) {
            val previous = engine.query.text
            engine.search(query)
            val ranked = listOfNotNull(engine.top) + engine.sections.flatMap { it.items }
            engine.search(previous)
            ranked.firstOrNull(accepted)
        }
        return found?.let(action) ?: Reply.error("no $what matches \"$query\"")
    }

    private fun withUi(action: (LauncherUi) -> Reply): Reply =
        app.ui?.let(action) ?: Reply.error("the launcher isn't running (press home once)")

    private fun setting(key: String) = app.settingValues.firstOrNull { it.key == key.lowercase() }

    private fun unknownSetting(key: String) =
        Reply.error("unknown setting \"$key\" (keys: ${app.settingValues.joinToString { it.key }})")

    private fun valueOf(item: SettingItem): String = when (item) {
        is Toggle -> if (app.settings[item]) "on" else "off"
        is Choice -> item.options[app.settings[item]].lowercase()
        is Feel -> "%.2f %.2f".format(java.util.Locale.ROOT, app.settings.pace(item), app.settings.bounce(item))
        is Text -> app.settings[item].let { if (item.secret && it.isNotEmpty()) "(set)" else it.ifEmpty { "(empty)" } }
        else -> "-"
    }

    private fun setSetting(key: String, raw: String): Reply {
        val item = setting(key) ?: return unknownSetting(key)
        val value = raw.trim().lowercase()
        when (item) {
            is Toggle -> app.settings[item] = when (value) {
                in TRUE -> true
                in FALSE -> false
                else -> return Reply.error("${item.key} is on/off, got \"$raw\"")
            }
            is Choice -> {
                val i = item.options.indexOfFirst { it.lowercase() == value }
                if (i < 0) return Reply.error("${item.key} is one of ${item.options.joinToString("/") { it.lowercase() }}, got \"$raw\"")
                app.settings[item] = i
            }
            is Text -> app.settings[item] = raw
            is Feel -> {
                val parts = value.split(WHITESPACE).mapNotNull { it.toFloatOrNull() }
                if (parts.size != 2 || parts.any { it < 0f || it > 1f }) return Reply.error("${item.key} is \"<pace> <bounce>\", each 0..1, got \"$raw\"")
                app.settings.setFeel(item, parts[0], parts[1])
            }
            else -> return unknownSetting(key)
        }
        return Reply.ok("ok: ${item.key} = ${valueOf(item)}")
    }

    private fun musicMode(arg: String): Reply {
        if (arg.isEmpty()) return Reply.ok("music_mode = " + if (app.settings[SettingsRegistry.MUSIC_MODE]) "on" else "off")
        val value = arg.lowercase()
        val next = when (value) {
            in TRUE -> true
            in FALSE -> false
            else -> return Reply.error("music_mode is on/off, got \"$arg\"")
        }
        app.settings[SettingsRegistry.MUSIC_MODE] = next
        return Reply.ok("ok: music_mode = " + if (next) "on" else "off")
    }

    private fun nowPlaying(): String {
        val np = app.nowPlaying
        val song = np.song
        val mode = if (app.settings[SettingsRegistry.MUSIC_MODE]) "on" else "off"
        val backend = if (app.player?.isConnected == true) "connected" else "disconnected"
        if (song == null) return "(nothing playing)\nspotify: $backend\nmusic_mode: $mode"
        val pos = DateUtils.formatElapsedTime(np.position / SECOND_MS)
        val len = if (song.length > 0L) DateUtils.formatElapsedTime(song.length / SECOND_MS) else "-"
        return buildString {
            append(song.title)
            if (song.artist.isNotEmpty()) append(" — ").append(song.artist)
            if (song.album.isNotEmpty()) append("\nalbum: ").append(song.album)
            if (song.app.isNotEmpty()) append("\napp: ").append(song.app)
            append("\nstate: ").append(if (np.isPlaying) "playing" else "paused")
            append(" (").append(pos).append(" / ").append(len).append(")")
            append("\nspotify: ").append(backend)
            append("\nmusic_mode: ").append(mode)
        }
    }

    private fun lyrics(): String {
        val src = app.lyrics ?: return "lyrics: unavailable"
        return when (val st = src.state) {
            LyricsState.None -> "lyrics: none"
            LyricsState.Loading -> "lyrics: loading"
            is LyricsState.Synced -> {
                val active = src.indexAt(app.nowPlaying.position)
                buildString {
                    append("lyrics: synced (").append(st.lines.size).append(" lines)")
                    for ((i, line) in st.lines.withIndex()) {
                        val mark = if (i == active) "> " else "  "
                        val time = DateUtils.formatElapsedTime(line.timeMs / SECOND_MS)
                        append('\n').append(mark).append('[').append(time).append("] ").append(line.text)
                    }
                }
            }
            is LyricsState.Plain -> buildString {
                append("lyrics: plain (").append(st.lines.size).append(" lines)")
                for (line in st.lines) append("\n  ").append(line)
            }
        }
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
        val TRUE = setOf("on", "true", "1", "yes")
        val FALSE = setOf("off", "false", "0", "no")
        const val HELP_COLUMN = 30
        const val SECOND_MS = 1000L
    }
}
