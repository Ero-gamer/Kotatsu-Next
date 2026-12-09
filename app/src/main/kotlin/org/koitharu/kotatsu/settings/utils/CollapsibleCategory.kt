package org.koitharu.kotatsu.settings.utils

import android.content.Context
import android.util.AttributeSet
import androidx.core.view.ViewCompat
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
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
        states[stateKey] ?: (!foldUnknown && attrs?.getAttributeBooleanValue(ANDROID_NS, "defaultValue", false) == true)

    /** Items this category hid itself: only those are shown again, so an item hidden by its screen stays hidden. */
    private val folded = ArrayList<Preference>()

    private var isCollapsing = true

    override fun onAttached() {
        super.onAttached()
        // The app's own data store when the screen uses it (the switch lives there), else the manager's file
        isCollapsing = preferenceDataStore?.getBoolean(KEY_COLLAPSIBLE, true)
            ?: sharedPreferences?.getBoolean(KEY_COLLAPSIBLE, true)
            ?: true
        applyState()
    }

    /** The switch changed on the screen that shows this category. */
    private fun setCollapsing(enabled: Boolean) {
        if (isCollapsing == enabled) return
        isCollapsing = enabled
        if (enabled) {
            // Switched on: every group folds, wherever it was left, and so do those opened later
            states.clear()
            foldUnknown = true
            isExpanded = false
        }
        applyState()
        notifyChanged()
    }

    /**
     * Shows or hides one of the items. While the category is folded a shown item stays out of sight until it
     * unfolds, so a screen can update its items (e.g. [org.koitharu.kotatsu.settings.utils.DozeHelper]) at any time.
     */
    fun setItemVisible(child: Preference, visible: Boolean) {
        if (visible && !isExpanded && isCollapsing) {
            child.isVisible = false
            if (child !in folded) folded.add(child)
        } else {
            folded.remove(child)
            child.isVisible = visible
        }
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

        /** Applies the switch to every collapsible category under [group], as soon as it is flipped. */
        fun setCollapsingIn(group: PreferenceGroup, enabled: Boolean) {
            for (i in 0 until group.preferenceCount) {
                when (val child = group.getPreference(i)) {
                    is CollapsibleCategory -> child.setCollapsing(enabled)
                    is PreferenceGroup -> setCollapsingIn(child, enabled)
                    else -> Unit
                }
            }
        }

        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private val states = HashMap<String, Boolean>()

        /** Set once the switch was turned on: groups with no remembered state then start folded whatever their XML says. */
        private var foldUnknown = false
    }
}
