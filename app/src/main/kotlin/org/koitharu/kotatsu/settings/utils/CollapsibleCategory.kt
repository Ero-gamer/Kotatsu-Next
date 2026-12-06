package org.koitharu.kotatsu.settings.utils

import android.content.Context
import android.util.AttributeSet
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceViewHolder
import org.koitharu.kotatsu.R

/**
 * A settings category whose header folds and unfolds its items. Starts unfolded when the XML sets
 * `android:defaultValue="true"`; the choice is remembered while the app runs.
 */
class CollapsibleCategory @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : PreferenceCategory(context, attrs) {

    private val stateKey: String = key ?: title?.toString() ?: toString()
    private var isExpanded: Boolean =
        states[stateKey] ?: (attrs?.getAttributeBooleanValue(ANDROID_NS, "defaultValue", false) ?: false)

    override fun onAttached() {
        super.onAttached()
        applyState()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.itemView.isClickable = true
        holder.itemView.isFocusable = true
        holder.itemView.setOnClickListener {
            isExpanded = !isExpanded
            states[stateKey] = isExpanded
            applyState()
            notifyChanged()
        }
        (holder.findViewById(android.R.id.title) as? android.widget.TextView)
            ?.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0,
                0,
                if (isExpanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
                0,
            )
    }

    private fun applyState() {
        for (i in 0 until preferenceCount) {
            val child = getPreference(i)
            if (child.isVisible != isExpanded) child.isVisible = isExpanded
        }
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        val states = HashMap<String, Boolean>()
    }
}
