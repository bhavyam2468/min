package dev.bhavyam.min.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import dev.bhavyam.min.theme.Theme
import kotlin.math.roundToInt

/**
 * The phone's own widgets (every app's), hosted by min: which there are, their views and sizes, and
 * the steps of adding one. The activity hands its results to [onResult]. [onGone] hears of a
 * widget whose app was removed.
 */
class PhoneWidgets(context: Context, private val onGone: (Int) -> Unit) {

    private val app = context.applicationContext
    private val manager = AppWidgetManager.getInstance(app)

    private val host = object : AppWidgetHost(app, HOST_ID) {
        override fun onCreateView(context: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = Hosted(context)
        override fun onAppWidgetRemoved(id: Int) = onGone(id)
    }

    /** An app's widget filling its card, with no margin of the platform's own around it. */
    private class Hosted(context: Context) : AppWidgetHostView(context) {
        override fun setAppWidget(id: Int, info: AppWidgetProviderInfo?) {
            super.setAppWidget(id, info)
            setPadding(0, 0, 0, 0)
        }
    }

    private class Pending(val activity: Activity, val id: Int, val info: AppWidgetProviderInfo, val done: (Int?) -> Unit)

    /** The widget being added, while another screen has the user. */
    private var pending: Pending? = null
    private var settingUp = false

    /** The user is on another screen about a widget: the page should be as they left it when they are back. */
    val isBusy get() = pending != null || settingUp

    fun start() {
        quietly("listen for widgets") { host.startListening() }
    }

    fun stop() {
        quietly("stop listening for widgets") { host.stopListening() }
    }

    /** Every app's home-screen widgets, in every profile, by the app's name; sized for a page of [cells]. Asks the phone: not for the main thread. */
    fun makers(cells: Cells): List<Maker> = quietly("list widgets") {
        val packages = app.packageManager
        app.getSystemService(UserManager::class.java).userProfiles
            .flatMap(manager::getInstalledProvidersForProfile)
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .groupBy { it.activityInfo.applicationInfo.loadLabel(packages).toString() }
            .map { (name, infos) ->
                Maker(name, infos.map { info ->
                    val spans = spans(info, cells)
                    Pick.Phone(info, info.loadLabel(packages), spans.w, spans.h)
                })
            }
            .sortedBy { it.name.lowercase() }
    }.orEmpty()

    fun info(id: Int): AppWidgetProviderInfo? = quietly("read a widget") { manager.getAppWidgetInfo(id) }

    /** A live view of widget [id], or null if its app is gone. */
    fun view(context: Context, id: Int): AppWidgetHostView? {
        val info = info(id) ?: return null
        return quietly("show a widget") { host.createView(context, id, info) }
    }

    /**
     * What [info]'s widget looks like before it is added, in [theme]'s light or dark: the picture its
     * app made for a picker, as a view (newer apps), or null when all there is is an image
     * ([AppWidgetProviderInfo.loadPreviewImage]).
     */
    fun preview(context: Context, info: AppWidgetProviderInfo, theme: Theme): AppWidgetHostView? {
        val made = generated(info)
        if (made == null && info.previewLayout == 0) return null
        return quietly("preview a widget") {
            val shown = info.clone().apply { if (made == null) initialLayout = previewLayout }
            Hosted(WidgetColours.dressed(context, theme)).apply {
                setAppWidget(AppWidgetManager.INVALID_APPWIDGET_ID, shown)
                updateAppWidget(made)
            }
        }
    }

    /** The preview an app keeps up to date itself (Android 15 and later). */
    private fun generated(info: AppWidgetProviderInfo): RemoteViews? {
        val category = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || info.generatedPreviewCategories and category == 0) return null
        return quietly("read a widget's preview") { manager.getWidgetPreview(info.provider, info.profile, category) }
    }

    /** [info]'s sizes on a page of [cells]. */
    fun spans(info: AppWidgetProviderInfo, cells: Cells): Spans {
        val density = app.resources.displayMetrics.density
        fun across(px: Int) = WidgetFlow.cells(px.toFloat(), cells.wide, cells.gap)
        fun down(px: Int) = WidgetFlow.cells(px.toFloat(), cells.tall, cells.gap)

        // What its app designed it for, to the nearest cell; never smaller than it says it can be.
        fun target(count: Int, unit: Int, cell: Float) = (((unit * count - TARGET_TRIM_DP) * density + cells.gap) / (cell + cells.gap)).roundToInt()
        val leastW = across(least(info.minResizeWidth, info.minWidth)).coerceAtMost(cells.columns)
        val leastH = down(least(info.minResizeHeight, info.minHeight))
        val w = (if (info.targetCellWidth > 0) target(info.targetCellWidth, TARGET_WIDTH_DP, cells.wide) else across(info.minWidth))
            .coerceIn(leastW, cells.columns)
        val h = (if (info.targetCellHeight > 0) target(info.targetCellHeight, TARGET_HEIGHT_DP, cells.tall) else down(info.minHeight))
            .coerceAtLeast(leastH)

        val wider = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
        val taller = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
        return Spans(
            w, h,
            minW = if (wider) leastW else w,
            minH = if (taller) leastH else h,
            maxW = if (!wider) w else if (info.maxResizeWidth > 0) across(info.maxResizeWidth).coerceIn(w, cells.columns) else cells.columns,
            maxH = if (!taller) h else if (info.maxResizeHeight > 0) down(info.maxResizeHeight).coerceAtLeast(h) else maxOf(h, MAX_ROWS),
        )
    }

    private fun least(resize: Int, normal: Int) = if (resize > 0) minOf(resize, normal) else normal

    /** Tells the widget in [view] that it is now [w] by [h] px. */
    fun resized(view: AppWidgetHostView, w: Int, h: Int) {
        val density = view.resources.displayMetrics.density
        quietly("resize a widget") { view.updateAppWidgetSize(Bundle(), listOf(SizeF(w / density, h / density))) }
    }

    /** Whether widget [id] has settings of its own that can be opened again. */
    fun canSetUp(id: Int) = info(id)?.let { it.configure != null && it.has(AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) } == true

    /**
     * Adds [info]'s widget: the phone may first ask the user to let min show widgets, and the widget
     * may want setting up. [done] gets its new id, or null if it was given up on the way.
     */
    fun add(activity: Activity, info: AppWidgetProviderInfo, done: (Int?) -> Unit) {
        pending?.let(::giveUp)
        val id = quietly("make room for a widget") { host.allocateAppWidgetId() } ?: return done(null)
        val next = Pending(activity, id, info, done)
        if (quietly("bind a widget") { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) } == true) return configure(next)
        pending = next
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        @Suppress("DEPRECATION") // the platform's own call; the activity-result library would be a new dependency
        quietly("ask to show widgets") { activity.startActivityForResult(ask, REQUEST_BIND) } ?: giveUp(next)
    }

    /** True if the result was about a widget: it carries the adding on, or gives it up. */
    fun onResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode == REQUEST_SET_UP) {
            settingUp = false
            return true
        }
        if (requestCode != REQUEST_BIND && requestCode != REQUEST_CONFIGURE) return false
        val waiting = pending ?: return true
        pending = null
        when {
            resultCode != Activity.RESULT_OK -> giveUp(waiting)
            requestCode == REQUEST_BIND -> configure(waiting)
            else -> waiting.done(waiting.id)
        }
        return true
    }

    /** Opens widget [id]'s own settings again. */
    fun setUp(activity: Activity, id: Int) {
        if (!canSetUp(id)) return
        settingUp = quietly("set up a widget") { host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_SET_UP, null) } != null
    }

    fun delete(id: Int) {
        quietly("delete a widget") { host.deleteAppWidgetId(id) }
    }

    /** A widget that has to be set up before it shows anything is; one that can wait is added as it is. */
    private fun configure(add: Pending) {
        val canWait = add.info.has(AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) && add.info.has(AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE)
        if (add.info.configure == null || canWait) return add.done(add.id)
        pending = add
        quietly("set up a new widget") { host.startAppWidgetConfigureActivityForResult(add.activity, add.id, 0, REQUEST_CONFIGURE, null) } ?: giveUp(add)
    }

    private fun giveUp(add: Pending) {
        pending = null
        delete(add.id)
        add.done(null)
    }

    private fun AppWidgetProviderInfo.has(feature: Int) = widgetFeatures and feature != 0

    /** Runs [call] on the phone's widget service; null (and a line in the log) when it refuses: another app's widget must never take min down. */
    private inline fun <T> quietly(what: String, call: () -> T): T? = try {
        call()
    } catch (e: RuntimeException) {
        Log.w(TAG, "couldn't $what", e)
        null
    }

    private companion object {
        const val HOST_ID = 1
        const val REQUEST_BIND = 7101
        const val REQUEST_CONFIGURE = 7102
        const val REQUEST_SET_UP = 7103
        const val TAG = "min/widgets"

        /** The platform's measure of a target cell: n of them are `unit * n - trim` dp. */
        const val TARGET_WIDTH_DP = 73
        const val TARGET_HEIGHT_DP = 118
        const val TARGET_TRIM_DP = 16

        /** How tall a widget that names no limit can be made, in rows. */
        const val MAX_ROWS = 8
    }
}
