package org.koitharu.kotatsu.settings.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.AttributeSet
import androidx.core.view.ViewCompat
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceViewHolder
import org.koitharu.kotatsu.R

/**
 * A settings category whose header folds and unfolds its items. Starts unfolded when the XML sets
 * `android:defaultValue="true"`; the choice is remembered while the app runs. With the
 * [KEY_COLLAPSIBLE] switch off the header does nothing and every item stays shown.
 */
class CollapsibleCategory @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : PreferenceCategory(context, attrs) {

    private val stateKey: String = key ?: title?.toString() ?: toString()
    private var isExpanded: Boolean =
        states[stateKey] ?: (attrs?.getAttributeBooleanValue(ANDROID_NS, "defaultValue", false) ?: false)

    /** Items this category hid itself: only those are shown again, so an item hidden by its screen stays hidden. */
    private val folded = ArrayList<Preference>()

    private val isCollapsing: Boolean
        get() = sharedPreferences?.getBoolean(KEY_COLLAPSIBLE, true) ?: true

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
        if (changed != KEY_COLLAPSIBLE) return@OnSharedPreferenceChangeListener
        // Switched on: every group folds, wherever it was left
        if (isCollapsing) {
            states.clear()
            isExpanded = false
        }
        applyState()
        notifyChanged()
    }

    override fun onAttached() {
        super.onAttached()
        sharedPreferences?.registerOnSharedPreferenceChangeListener(prefListener)
        applyState()
    }

    override fun onDetached() {
        sharedPreferences?.unregisterOnSharedPreferenceChangeListener(prefListener)
        super.onDetached()
    }

    /** Unfolds the category, e.g. so that a setting found by search is on screen. */
    fun expand() {
        if (isExpanded) return
        isExpanded = true
        states[stateKey] = true
        applyState()
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val collapsing = isCollapsing
        val title = holder.findViewById(android.R.id.title) as? android.widget.TextView
        if (!collapsing) {
            holder.itemView.setOnClickListener(null)
            holder.itemView.isClickable = false
            holder.itemView.isFocusable = false
            ViewCompat.setStateDescription(holder.itemView, null)
            title?.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
            return
        }
        holder.itemView.isClickable = true
        holder.itemView.isFocusable = true
        // Without it a screen reader announces a plain title, with no hint that it folds or what it is doing now
        ViewCompat.setStateDescription(
            holder.itemView,
            context.getString(if (isExpanded) R.string.category_expanded else R.string.category_collapsed),
        )
        holder.itemView.setOnClickListener {
            isExpanded = !isExpanded
            states[stateKey] = isExpanded
            applyState()
            notifyChanged()
        }
        title?.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0,
            0,
            if (isExpanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
            0,
        )
    }

    private fun applyState() {
        if (isExpanded || !isCollapsing) {
            for (child in folded) child.isVisible = true
            folded.clear()
        } else {
            for (i in 0 until preferenceCount) {
                val child = getPreference(i)
                if (child.isVisible) {
                    child.isVisible = false
                    folded.add(child)
                }
            }
        }
    }

    companion object {
        const val KEY_COLLAPSIBLE = "settings_collapse_categories"
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private val states = HashMap<String, Boolean>()
    }
}
