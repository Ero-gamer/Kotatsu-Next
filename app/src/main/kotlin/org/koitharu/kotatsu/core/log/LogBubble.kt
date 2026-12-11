package org.koitharu.kotatsu.core.log

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.settings.log.LogViewerActivity
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * A small transparent circle drawn over the screens of the app while the logger runs (and the user asked for it in
 * the logger settings). Tapping it opens the log; it can be dragged out of the way. Drawn inside the window of each
 * activity, so no permission is needed and nothing is shown outside the app.
 */
internal object LogBubble : Application.ActivityLifecycleCallbacks {

    private const val SIZE_DP = 44f
    private const val ELEVATION_DP = 6f
    private const val PADDING_DP = 10f
    private const val FILL_ALPHA = 0x99

    private val mainHandler = Handler(Looper.getMainLooper())
    private var app: Application? = null
    private var current: WeakReference<Activity>? = null

    // Where the bubble was left, as a share of the room it has to move in: kept across screens and rotation
    private var fractionX = 1f
    private var fractionY = 0.5f

    // Held by this object: SharedPreferences keeps only a weak reference to its listeners
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == AppLog.KEY_BUBBLE || key == AppLog.KEY_READER_SHORTCUT) {
            mainHandler.post { refresh() }
        }
    }

    @Synchronized
    fun install(application: Application) {
        if (app != null) return
        app = application
        application.registerActivityLifecycleCallbacks(this)
        application.getSharedPreferences(AppLog.PREFS_NAME, Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefListener)
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            AppLog.runningFlow.collect { refresh() }
        }
    }

    private fun refresh() {
        val application = app ?: return
        val activity = current?.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        val shown = AppLog.isRunning && AppLog.isBubbleEnabled(application) && activity !is LogViewerActivity
        if (shown) attach(activity) else detach(activity)
    }

    private fun contentOf(activity: Activity): ViewGroup? = activity.findViewById(android.R.id.content)

    private fun detach(activity: Activity) {
        val content = contentOf(activity) ?: return
        content.findViewById<View>(R.id.log_bubble)?.let { content.removeView(it) }
    }

    @SuppressLint("RtlHardcoded") // positioned by physical translation, so anchored to the physical left
    private fun attach(activity: Activity) {
        val content = contentOf(activity) ?: return
        content.findViewById<View>(R.id.log_bubble)?.let {
            // Dragged on another screen since this one was left: follow the shared position
            place(it)
            return
        }
        val size = activity.dp(SIZE_DP)
        val padding = activity.dp(PADDING_DP)
        val bubble = ImageView(activity).apply {
            id = R.id.log_bubble
            setImageResource(R.drawable.ic_script)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            setPadding(padding, padding, padding, padding)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(FILL_ALPHA, 0x30, 0x30, 0x30))
                setStroke(activity.dp(1f), Color.argb(FILL_ALPHA, 0xFF, 0xFF, 0xFF))
            }
            elevation = activity.dp(ELEVATION_DP).toFloat()
            contentDescription = activity.getString(R.string.logger)
            isClickable = true
            isFocusable = true
            setOnClickListener { activity.startActivity(Intent(activity, LogViewerActivity::class.java)) }
            setOnTouchListener(DragListener())
        }
        content.addView(bubble, FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.LEFT))
        bubble.post { place(bubble) }
        // The room changes with the window (rotation, split screen): the bubble keeps its share of it
        val onParentLayout = View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) place(bubble)
        }
        content.addOnLayoutChangeListener(onParentLayout)
        bubble.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) {
                content.removeOnLayoutChangeListener(onParentLayout)
                v.removeOnAttachStateChangeListener(this)
            }
        })
    }

    private fun place(bubble: View) {
        val parent = bubble.parent as? View ?: return
        val maxX = (parent.width - bubble.width).coerceAtLeast(0)
        val maxY = (parent.height - bubble.height).coerceAtLeast(0)
        bubble.translationX = fractionX * maxX
        bubble.translationY = fractionY * maxY
    }

    private fun Context.dp(value: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    private class DragListener : View.OnTouchListener {

        private var downX = 0f
        private var downY = 0f
        private var startTx = 0f
        private var startTy = 0f
        private var dragging = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val parent = v.parent as? View ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startTx = v.translationX
                    startTy = v.translationY
                    dragging = false
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    val slop = ViewConfiguration.get(v.context).scaledTouchSlop
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        val maxX = (parent.width - v.width).coerceAtLeast(0).toFloat()
                        val maxY = (parent.height - v.height).coerceAtLeast(0).toFloat()
                        v.translationX = (startTx + dx).coerceIn(0f, maxX)
                        v.translationY = (startTy + dy).coerceIn(0f, maxY)
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent.requestDisallowInterceptTouchEvent(false)
                    if (dragging) {
                        val maxX = (parent.width - v.width).coerceAtLeast(1).toFloat()
                        val maxY = (parent.height - v.height).coerceAtLeast(1).toFloat()
                        fractionX = (v.translationX / maxX).coerceIn(0f, 1f)
                        fractionY = (v.translationY / maxY).coerceIn(0f, 1f)
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                    dragging = false
                    return true
                }
            }
            return false
        }
    }

    override fun onActivityResumed(activity: Activity) {
        current = WeakReference(activity)
        refresh()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
