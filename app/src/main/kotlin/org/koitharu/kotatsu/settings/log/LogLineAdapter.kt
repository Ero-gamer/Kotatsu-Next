package org.koitharu.kotatsu.settings.log

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.databinding.ItemLogLineBinding
import androidx.appcompat.R as appcompatR
import com.google.android.material.R as materialR

class LogLineAdapter(
    context: Context,
    private val onLongClick: (String) -> Unit,
) : RecyclerView.Adapter<LogLineAdapter.Holder>() {

    private val colorError = context.getThemeColor(appcompatR.attr.colorError)
    private val colorWarn = ContextCompat.getColor(context, R.color.warning)
    private val colorNormal = context.getThemeColor(materialR.attr.colorOnSurface)
    private val colorDim = context.getThemeColor(materialR.attr.colorOnSurfaceVariant)

    var rows: List<LogRow> = emptyList()
        @SuppressLint("NotifyDataSetChanged")
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    class Holder(val binding: ItemLogLineBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemLogLineBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = rows.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        with(holder.binding.textLine) {
            text = row.text
            setTextColor(
                when {
                    row.level >= 6 -> colorError
                    row.level == 5 -> colorWarn
                    row.level == 4 -> colorNormal
                    else -> colorDim
                },
            )
            setOnLongClickListener {
                onLongClick(row.text)
                true
            }
        }
    }
}
