package dev.bhavyam.min.modules.notifications

import android.content.Context
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.settings.Permissions
import dev.bhavyam.min.widgets.OwnWidget
import dev.bhavyam.min.widgets.OwnWidgetView
import dev.bhavyam.min.widgets.Spans

/** Music on the widgets page: what is playing, built of pieces the user turns on and off ([MusicView]). */
internal class MusicWidget(private val host: ModuleHost) : OwnWidget {
    override val kind = "music"
    override val title = "Music"
    override val spans = Spans(4, 2, 2, 1, 8, 6)

    private val source = MusicSource(host.nowPlaying)

    override fun create(context: Context): OwnWidgetView =
        MusicView(context, host.settings, source) { host.ask(Permissions.NOTIFICATIONS) }
}
