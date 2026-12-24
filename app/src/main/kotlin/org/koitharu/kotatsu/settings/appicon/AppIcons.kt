package org.koitharu.kotatsu.settings.appicon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import org.koitharu.kotatsu.R
import java.util.Locale

/**
 * How an icon design is drawn. The ids match the `ic_iNN_<id>` mipmaps and the `I NN <Suffix>` launcher aliases
 * declared in the manifest.
 */
enum class AppIconVariant(val id: String, val suffix: String, @StringRes val label: Int) {
    AUTO("auto", "Auto", R.string.app_icon_variant_auto),
    BLACK("black", "Black", R.string.app_icon_variant_black),
    WHITE("white", "White", R.string.app_icon_variant_white),
    CLEAR("clear", "Clear", R.string.app_icon_variant_clear),
    MONO("mono", "Mono", R.string.app_icon_variant_mono),
    COLOR("color", "Color", R.string.app_icon_variant_color),
}

/** One launcher icon: a [design] (1..[AppIcons.DESIGN_COUNT]) drawn as a [variant]. */
data class AppIcon(val design: Int, val variant: AppIconVariant) {

    /** Name of the `activity-alias` that shows this icon in the launcher. */
    val componentName: String
        get() = String.format(Locale.ROOT, "org.koitharu.kotatsu.icon.I%02d%s", design, variant.suffix)

    /** Name of the adaptive icon resource (type `mipmap`). */
    val resourceName: String
        get() = String.format(Locale.ROOT, "ic_i%02d_%s", design, variant.id)
}

object AppIcons {

    const val DESIGN_COUNT = 12

    /** The icon the manifest enables by default. */
    val DEFAULT = AppIcon(design = 4, variant = AppIconVariant.COLOR)

    val designNames = intArrayOf(
        R.string.app_icon_design_01, R.string.app_icon_design_02, R.string.app_icon_design_03,
        R.string.app_icon_design_04, R.string.app_icon_design_05, R.string.app_icon_design_06,
        R.string.app_icon_design_07, R.string.app_icon_design_08, R.string.app_icon_design_09,
        R.string.app_icon_design_10, R.string.app_icon_design_11, R.string.app_icon_design_12,
    )

    private val all: List<AppIcon> = (1..DESIGN_COUNT).flatMap { design ->
        AppIconVariant.entries.map { AppIcon(design, it) }
    }

    private fun Context.component(icon: AppIcon) = ComponentName(packageName, icon.componentName)

    private fun PackageManager.isShown(context: Context, icon: AppIcon): Boolean = when (getComponentEnabledSetting(context.component(icon))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true

        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == DEFAULT

        // the manifest default
        else -> false
    }

    private const val PREFS = "app_icons"
    private const val KEY_DEFAULT_MIGRATED = "default_migrated"

    /**
     * Once, after the default alias changed: when the user had picked an icon, that alias is explicitly enabled and
     * the old default explicitly disabled, but the new default is still in the manifest state (enabled), so the
     * launcher would show two entries. Disables it explicitly then. Nothing changes for a user who never picked one.
     * Synchronized with [apply], so a pick made meanwhile is never undone by a stale check.
     */
    @Synchronized
    fun migrateDefault(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_DEFAULT_MIGRATED, false)) return
        runCatching {
            val pm = context.packageManager
            val default = context.component(DEFAULT)
            val enabled = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            val picked = all.any { it != DEFAULT && pm.getComponentEnabledSetting(context.component(it)) == enabled }
            if (picked && pm.getComponentEnabledSetting(default) == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                pm.setComponentEnabledSetting(
                    default,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }.onSuccess {
            prefs.edit().putBoolean(KEY_DEFAULT_MIGRATED, true).apply()
        }
    }

    /** The icon the launcher currently shows. */
    fun current(context: Context): AppIcon {
        val pm = context.packageManager
        // An explicit pick wins over the manifest default, also while the one-time migration has not run yet
        return runCatching {
            all.firstOrNull {
                pm.getComponentEnabledSetting(context.component(it)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: all.firstOrNull { pm.isShown(context, it) }
        }.getOrNull() ?: DEFAULT
    }

    /**
     * Shows [target] in the launcher: it is enabled first, so the app never has no launcher entry,
     * then every other shown alias is disabled.
     */
    @Synchronized
    fun apply(context: Context, target: AppIcon): Boolean = runCatching {
        val pm = context.packageManager
        pm.setComponentEnabledSetting(
            context.component(target),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        for (icon in all) {
            if (icon != target && pm.isShown(context, icon)) {
                pm.setComponentEnabledSetting(
                    context.component(icon),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }.isSuccess

    /** The adaptive icon resource of [icon], or `0` if the build has none. */
    fun resourceId(context: Context, icon: AppIcon): Int = context.resources.getIdentifier(icon.resourceName, "mipmap", context.packageName)
}
