package org.koitharu.kotatsu.core.log

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import co.touchlab.kermit.BaseLogger
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.LogcatWriter
import co.touchlab.kermit.MutableLoggerConfig
import co.touchlab.kermit.Severity
import co.touchlab.kermit.chunked
import co.touchlab.kermit.mutableLoggerConfigInit
import com.davemorrissey.labs.subscaleview.SsivLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koitharu.kotatsu.BuildConfig
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * In-app logger for debugging. It is OFF until [start] is called (from the logger settings screen) and is off again
 * after every process start: nothing is captured, no thread runs and no file is opened while it is stopped.
 *
 * Normal mode keeps info / warning / error lines. Full mode keeps everything, including this app's own logcat,
 * HTTP calls and activity lifecycle. Credentials are masked by [LogRedactor] before a line is stored.
 *
 * Built on Kermit (https://github.com/touchlab/Kermit): [BaseLogger] dispatches every line to three writers: [RingWriter]
 * (memory, for the viewer), [FileLineWriter] (rotating files) and Kermit's `LogcatWriter` (logcat).
 */
object AppLog {

    const val VERBOSE = Log.VERBOSE
    const val DEBUG = Log.DEBUG
    const val INFO = Log.INFO
    const val WARN = Log.WARN
    const val ERROR = Log.ERROR

    const val PREFS_NAME = "applog"
    const val KEY_MODE = "log_mode"
    const val KEY_FILE_MB = "log_file_mb"
    const val KEY_AUTO_PAUSE = "log_auto_pause"
    const val KEY_MUTED_TAGS = "log_muted_tags"
    const val KEY_READER_SHORTCUT = "log_reader_shortcut"
    const val KEY_BUBBLE = "log_bubble"
    const val MODE_NORMAL = "normal"
    const val MODE_FULL = "full"

    private const val MAX_MESSAGE = 8000
    private const val MAX_TAG = 23
    private const val RING_NORMAL = 2000
    private const val RING_FULL = 20000

    @Volatile
    private var minPriority = Int.MAX_VALUE

    @Volatile
    private var running = false

    @Volatile
    private var logcatActive = false

    @Volatile
    private var mutedTags: Set<String> = emptySet()

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val autoPause = Runnable {
        i("applog", "auto-pause timer elapsed")
        stop()
    }
    private var watchdog: MainThreadWatchdog? = null

    private var app: Application? = null
    private var store: LogStore? = null
    private var kermitConfig: MutableLoggerConfig? = null
    private var logger: BaseLogger? = null

    private val dispatchLock = Any()
    private val clearLock = Any()

    // Reuse the file writer across pauses so all disk operations stay on the same worker.
    @Volatile
    private var fileWriter: FileLineWriter? = null
    private var capture: LogcatCapture? = null
    private var hooksInstalled = false
    private var exitReasonsLogged = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_MODE || key == KEY_MUTED_TAGS) applyConfig()
    }

    val isRunning: Boolean
        get() = running

    private val runningState = MutableStateFlow(false)

    /** Whether the logger runs, as a flow: for what is shown only while it does (the floating bubble). */
    val runningFlow: StateFlow<Boolean> = runningState.asStateFlow()

    /** Whether the reader menu has a Logger button. */
    fun isReaderShortcutEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_READER_SHORTCUT, false)

    /** Whether the floating bubble is shown while the logger runs (it needs the reader shortcut to be on). */
    fun isBubbleEnabled(context: Context): Boolean =
        isReaderShortcutEnabled(context) && prefs(context).getBoolean(KEY_BUBBLE, false)

    val isFullMode: Boolean
        get() = app?.let { prefs(it).getString(KEY_MODE, MODE_NORMAL) == MODE_FULL } == true

    /** Cheap: only remembers the context. Nothing is captured until [start]. */
    @Synchronized
    fun attach(application: Application) {
        if (app != null) return
        app = application
        LogBubble.install(application)
        store = LogStore(File(application.filesDir, "logs"))
        val config = mutableLoggerConfigInit(emptyList<LogWriter>())
        config.minSeverity = Severity.Assert
        kermitConfig = config
        logger = BaseLogger(config)
    }

    @Synchronized
    fun start(): Boolean {
        val application = app ?: return false
        val s = store ?: return false
        val config = kermitConfig ?: return false
        if (running) return true
        val writers = ArrayList<LogWriter>(3)
        writers.add(RingWriter(s))
        createFileWriter(s, application)?.let { writers.add(it) }
        writers.add(MirrorWriter(LogcatWriter().chunked()) { !logcatActive })
        config.logWriterList = writers
        prefs(application).registerOnSharedPreferenceChangeListener(prefListener)
        running = true
        runningState.value = true
        SsivLog.sink = SsivLog.Sink { priority, tag, message, error -> log(priority, "ssiv", "$tag: $message", error) }
        applyConfig()
        installHooks(application)
        val pauseMin = prefs(application).getString(KEY_AUTO_PAUSE, "0")?.toIntOrNull() ?: 0
        if (pauseMin > 0) mainHandler.postDelayed(autoPause, pauseMin * 60_000L)
        i(
            "applog",
            "=== logger started: pid=${Process.myPid()} v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
                "sdk=${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL} mode=${if (isFullMode) MODE_FULL else MODE_NORMAL} auto-pause=${if (pauseMin > 0) "$pauseMin min" else "off"} ===",
        )
        if (!exitReasonsLogged && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            exitReasonsLogged = true
            Thread { logExitReasons(application) }.apply {
                name = "applog-exit"
                isDaemon = true
            }.start()
        }
        return true
    }

    @Synchronized
    fun stop() {
        if (!running) return
        i("applog", "=== logger paused ===")
        running = false
        runningState.value = false
        minPriority = Int.MAX_VALUE
        SsivLog.sink = null
        mainHandler.removeCallbacks(autoPause)
        capture?.cancel()
        capture = null
        watchdog?.cancel()
        watchdog = null
        logcatActive = false
        app?.let { prefs(it).unregisterOnSharedPreferenceChangeListener(prefListener) }
        kermitConfig?.logWriterList = emptyList()
    }

    fun isLoggable(priority: Int): Boolean = priority >= minPriority

    /** Also false when the user muted [tag] in the logger settings. */
    fun isLoggable(priority: Int, tag: String): Boolean = priority >= minPriority && !mutedTags.contains(tag)

    /** Drops a visible separator line into the log (for "I am about to tap X"). */
    fun mark(text: String = "") {
        i("mark", if (text.isBlank()) "-------- MARK --------" else "-------- MARK: $text --------")
    }

    fun log(priority: Int, tag: String, message: String, throwable: Throwable? = null) {
        if (priority < minPriority || mutedTags.contains(tag)) return
        try {
            val target = logger ?: return
            val text = prepare(if (throwable == null) message else message + '\n' + stackTraceOf(throwable))
            synchronized(dispatchLock) {
                target.log(levelToSeverity(priority), safeTag(tag), null, "[${Thread.currentThread().name}] $text")
            }
        } catch (_: Exception) {
            // the logger must never break the app
        }
    }

    fun v(tag: String, message: String, throwable: Throwable? = null) = log(VERBOSE, tag, message, throwable)

    fun d(tag: String, message: String, throwable: Throwable? = null) = log(DEBUG, tag, message, throwable)

    fun i(tag: String, message: String, throwable: Throwable? = null) = log(INFO, tag, message, throwable)

    fun w(tag: String, message: String, throwable: Throwable? = null) = log(WARN, tag, message, throwable)

    fun e(tag: String, message: String, throwable: Throwable? = null) = log(ERROR, tag, message, throwable)

    /** The message is built only when the level is captured. */
    inline fun v(tag: String, message: () -> String) {
        if (isLoggable(VERBOSE, tag)) log(VERBOSE, tag, message())
    }

    inline fun d(tag: String, message: () -> String) {
        if (isLoggable(DEBUG, tag)) log(DEBUG, tag, message())
    }

    inline fun i(tag: String, message: () -> String) {
        if (isLoggable(INFO, tag)) log(INFO, tag, message())
    }

    inline fun w(tag: String, message: () -> String) {
        if (isLoggable(WARN, tag)) log(WARN, tag, message())
    }

    /** Entries of this run, oldest first. */
    fun snapshot(): List<LogEntry> = store?.snapshot().orEmpty()

    /** Bumps on every new line and on [clear]: the viewer refreshes only when it changes. */
    fun revision(): Long = store?.total?.get() ?: 0L

    /** The last [limit] entries stored in the log files (this run and earlier ones), oldest first. */
    fun readFiles(limit: Int = 30000): List<LogEntry> {
        waitForWriter()
        return store?.readFiles(limit).orEmpty()
    }

    /** Clears the ring and waits for disk truncation. Call off the main thread. */
    fun clear() = synchronized(clearLock) {
        val s = store ?: return@synchronized
        val completion = synchronized(dispatchLock) {
            val writer = fileWriter
            val pending = writer?.enqueueClear()
            s.clearRing()
            if (writer == null) s.clearFiles()
            pending
        }
        completion?.get()
        Unit
    }

    /** Gives the file worker a moment to write what was just logged. Never call on the UI thread. */
    private fun waitForWriter() {
        val writer = synchronized(dispatchLock) { fileWriter } ?: return
        try {
            val barrier = writer.enqueueBarrier()
            if (barrier != null) {
                try {
                    barrier.get(WRITER_WAIT_MAX_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                } catch (_: java.util.concurrent.ExecutionException) {
                } catch (_: java.util.concurrent.TimeoutException) {
                }
            } else {
                Thread.sleep(WRITER_WAIT_MS)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /** Drops old exports only: a share started a moment ago may still be read by the receiving app. */
    private fun pruneExports(dir: File) {
        val cutoff = System.currentTimeMillis() - EXPORT_KEEP_MS
        dir.listFiles { f ->
            f.name.startsWith("applog-") && (f.name.endsWith(".zip") || f.name.endsWith(".log")) &&
                f.lastModified() < cutoff
        }?.forEach { it.delete() }
    }

    private fun safeTag(tag: String) = tag.ifEmpty { "app" }.replace(' ', '_').take(MAX_TAG)

    @Synchronized
    private fun createFileWriter(s: LogStore, context: Context): LogWriter? {
        fileWriter?.let { return it }
        return try {
            s.dir.mkdirs()
            val mb = (prefs(context).getString(KEY_FILE_MB, "5")?.toIntOrNull() ?: 5).coerceIn(1, 50)
            FileLineWriter(s, mb * 1024L * 1024L).also { fileWriter = it }
        } catch (_: Exception) {
            null
        }
    }

    /** A zip of the log files plus a device info file, or null when there is nothing to share. */
    fun exportZip(context: Context): File? {
        val s = store ?: return null
        waitForWriter()
        val files = s.files()
        if (files.isEmpty()) return null
        val dir = File(context.cacheDir, "logs").apply { mkdirs() }
        pruneExports(dir)
        val zip = File.createTempFile("applog-", ".zip", dir)
        try {
            ZipOutputStream(zip.outputStream().buffered()).use { z ->
                z.putNextEntry(ZipEntry("device.txt"))
                z.write(deviceInfo().toByteArray())
                z.closeEntry()
                for (f in files) {
                    z.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(z) }
                    z.closeEntry()
                }
            }
        } catch (e: IOException) {
            zip.delete()
            throw e
        }
        return zip
    }

    /**
     * Writes one plain UTF-8 text log: the device header, then every log file oldest to newest.
     * Returns false when there is nothing to write.
     */
    fun writeCombined(out: java.io.OutputStream): Boolean {
        val s = store ?: return false
        waitForWriter()
        val files = s.files()
        if (files.isEmpty()) return false
        out.write(deviceInfo().toByteArray(Charsets.UTF_8))
        out.write("\n".toByteArray(Charsets.UTF_8))
        for (f in files) f.inputStream().use { it.copyTo(out) }
        out.flush()
        return true
    }

    /** The combined log as a single `.log` file in the cache, or null when there is nothing to share. */
    fun exportText(context: Context): File? {
        val dir = File(context.cacheDir, "logs").apply { mkdirs() }
        pruneExports(dir)
        val file = File.createTempFile("applog-", ".log", dir)
        try {
            val written = file.outputStream().buffered().use { writeCombined(it) }
            if (!written) {
                file.delete()
                return null
            }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        return file
    }

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun prepare(raw: String): String {
        val text = LogRedactor.redact(raw)
        return if (text.length > MAX_MESSAGE) text.substring(0, MAX_MESSAGE) + "...[truncated]" else text
    }

    private fun stackTraceOf(t: Throwable): String {
        val sw = StringWriter()
        PrintWriter(sw).use { t.printStackTrace(it) }
        return sw.toString().trimEnd()
    }

    private fun deviceInfo(): String = buildString {
        append("app: ").append(BuildConfig.APPLICATION_ID).append(' ').append(BuildConfig.VERSION_NAME)
            .append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
        append("android: ").append(Build.VERSION.RELEASE).append(" sdk ").append(Build.VERSION.SDK_INT).append('\n')
        append("device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        append("abis: ").append(Build.SUPPORTED_ABIS.joinToString()).append('\n')
        append("exported: ").append(Date()).append('\n')
    }

    @Synchronized
    private fun applyConfig() {
        val application = app ?: return
        val s = store ?: return
        val config = kermitConfig ?: return
        if (!running) return
        val full = prefs(application).getString(KEY_MODE, MODE_NORMAL) == MODE_FULL
        s.capacity = if (full) RING_FULL else RING_NORMAL
        config.minSeverity = if (full) Severity.Verbose else Severity.Info
        minPriority = if (full) VERBOSE else INFO
        SsivLog.minPriority = minPriority
        mutedTags = prefs(application).getString(KEY_MUTED_TAGS, "").orEmpty()
            .split(',', ' ', ';', '\n').map { it.trim() }.filterTo(HashSet<String>()) { it.isNotEmpty() }
        if (full) {
            if (watchdog == null) watchdog = MainThreadWatchdog().also { it.start() }
            if (capture == null) {
                val c = LogcatCapture(
                    sink = { level, tag, message ->
                        if (running && tag !in mutedTags) {
                            val text = prepare(message)
                            synchronized(dispatchLock) {
                                logger?.log(levelToSeverity(level), safeTag(tag), null, text)
                            }
                        }
                    },
                    onActive = { owner, active ->
                        synchronized(this) {
                            if (capture === owner) logcatActive = active
                        }
                    },
                )
                capture = c
                c.start()
            }
        } else {
            watchdog?.cancel()
            watchdog = null
            capture?.cancel()
            capture = null
            logcatActive = false
        }
    }

    private fun installHooks(application: Application) {
        if (hooksInstalled) return
        hooksInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                if (running) {
                    log(ERROR, "crash", "FATAL EXCEPTION in thread ${thread.name}", error)
                    waitForWriter() // give the asynchronous file writer a moment before the process dies
                }
            } catch (_: Throwable) {
                // never hide the original crash
            }
            previous?.uncaughtException(thread, error)
        }
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    lifecycle(activity, if (savedInstanceState != null) "created (restored)" else "created")
                    (activity as? FragmentActivity)?.supportFragmentManager
                        ?.registerFragmentLifecycleCallbacks(fragmentCallbacks, true)
                }

                override fun onActivityStarted(activity: Activity) = lifecycle(activity, "started")

                override fun onActivityResumed(activity: Activity) = lifecycle(activity, "resumed")

                override fun onActivityPaused(activity: Activity) = lifecycle(activity, "paused")

                override fun onActivityStopped(activity: Activity) = lifecycle(activity, "stopped")

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

                override fun onActivityDestroyed(activity: Activity) = lifecycle(activity, if (activity.isChangingConfigurations) "destroyed (config change)" else "destroyed")

                private fun lifecycle(activity: Activity, event: String) {
                    d("ui.nav") { "${activity.javaClass.simpleName} $event" }
                }
            },
        )
        application.registerComponentCallbacks(
            object : ComponentCallbacks2 {
                override fun onConfigurationChanged(newConfig: Configuration) = Unit

                override fun onLowMemory() {
                    w("memory", "onLowMemory")
                }

                override fun onTrimMemory(level: Int) {
                    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                        w("memory") { "onTrimMemory level=$level" }
                    }
                }
            },
        )
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun logExitReasons(context: Context) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            for (info in am.getHistoricalProcessExitReasons(null, 0, 5)) {
                val name = when (info.reason) {
                    ApplicationExitInfo.REASON_ANR -> "ANR"
                    ApplicationExitInfo.REASON_CRASH -> "CRASH"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (killed by the system)"
                    ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                    ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
                    else -> "reason=${info.reason}"
                }
                val bad = info.reason == ApplicationExitInfo.REASON_ANR ||
                    info.reason == ApplicationExitInfo.REASON_CRASH ||
                    info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    info.reason == ApplicationExitInfo.REASON_LOW_MEMORY
                val msg = "previous process exit: $name at ${Date(info.timestamp)} proc=${info.processName} " +
                    "pss=${info.pss}kB rss=${info.rss}kB desc=${info.description}"
                if (bad) w("exit", msg) else i("exit", msg)
            }
        } catch (_: Exception) {
            // not available on this device
        }
    }

    private val fragmentCallbacks = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
            d("ui.nav") { "${f.javaClass.simpleName} resumed" }
        }

        override fun onFragmentViewDestroyed(fm: FragmentManager, f: Fragment) {
            d("ui.nav") { "${f.javaClass.simpleName} view destroyed" }
        }
    }

    private const val WRITER_WAIT_MS = 150L
    private const val WRITER_WAIT_MAX_MS = 2000L
    private const val EXPORT_KEEP_MS = 10 * 60 * 1000L
}
