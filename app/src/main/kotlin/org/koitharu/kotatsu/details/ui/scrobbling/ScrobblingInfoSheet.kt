package org.koitharu.kotatsu.details.ui.scrobbling

import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.RatingBar
import android.widget.Toast
import androidx.appcompat.widget.PopupMenu
import androidx.core.text.method.LinkMovementMethodCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.sheet.BaseAdaptiveSheet
import org.koitharu.kotatsu.core.util.ext.consume
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.core.util.ext.sanitize
import org.koitharu.kotatsu.databinding.SheetScrobblingBinding
import org.koitharu.kotatsu.details.ui.DetailsViewModel
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingStatus

@AndroidEntryPoint
class ScrobblingInfoSheet :
    BaseAdaptiveSheet<SheetScrobblingBinding>(),
    AdapterView.OnItemSelectedListener,
    RatingBar.OnRatingBarChangeListener,
    View.OnClickListener,
    PopupMenu.OnMenuItemClickListener {

    private val viewModel by activityViewModels<DetailsViewModel>()
    private var scrobblerIndex: Int = -1
    private var isBindingSpinner = false
    private var hasBoundInitialState = false

    /** Sent to the tracker and not yet reflected in the stored info. */
    private var requestedStatus: ScrobblingStatus? = null

    private var menu: PopupMenu? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scrobblerIndex = requireArguments().getInt(AppRouter.KEY_INDEX, scrobblerIndex)
    }

    override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetScrobblingBinding = SheetScrobblingBinding.inflate(inflater, container, false)

    override fun onViewBindingCreated(binding: SheetScrobblingBinding, savedInstanceState: Bundle?) {
        super.onViewBindingCreated(binding, savedInstanceState)
        viewModel.scrobblingInfo.observe(viewLifecycleOwner, ::onScrobblingInfoChanged)
        viewModel.onError.observeEvent(viewLifecycleOwner) {
            requestedStatus = null
            // The update failed: show what is actually stored again
            viewModel.scrobblingInfo.value.getOrNull(scrobblerIndex)?.let { info -> showStatus(info.status) }
            Toast.makeText(binding.root.context, it.getDisplayMessage(binding.root.resources), Toast.LENGTH_SHORT)
                .show()
        }

        binding.spinnerStatus.onItemSelectedListener = this
        binding.ratingBar.onRatingBarChangeListener = this
        binding.buttonMenu.setOnClickListener(this)
        binding.imageViewCover.setOnClickListener(this)
        binding.textViewDescription.movementMethod = LinkMovementMethodCompat.getInstance()

        menu = PopupMenu(binding.root.context, binding.buttonMenu).apply {
            inflate(R.menu.opt_scrobbling)
            setOnMenuItemClickListener(this@ScrobblingInfoSheet)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        menu = null
        hasBoundInitialState = false
        isBindingSpinner = false
        requestedStatus = null
    }

    override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
        val typeMask = WindowInsetsCompat.Type.systemBars()
        viewBinding?.root?.updatePadding(
            bottom = insets.getInsets(typeMask).bottom,
        )
        return insets.consume(v, typeMask, bottom = true)
    }

    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
        if (isBindingSpinner || !hasBoundInitialState) {
            return
        }
        val status = ScrobblingStatus.entries.getOrNull(position)
        val info = viewModel.scrobblingInfo.value.getOrNull(scrobblerIndex)
        if (status != null && info != null && status !in info.supportedStatuses) {
            // The tracker has no such status: back to what it has, instead of clearing it
            parent?.setSelection((requestedStatus ?: info.status)?.ordinal ?: -1)
            return
        }
        if (info == null || status == (requestedStatus ?: info.status)) {
            return
        }
        requestedStatus = status
        viewModel.updateScrobbling(
            index = scrobblerIndex,
            rating = requireViewBinding().ratingBar.rating / requireViewBinding().ratingBar.numStars,
            status = status,
        )
    }

    override fun onNothingSelected(parent: AdapterView<*>?) = Unit

    override fun onRatingChanged(ratingBar: RatingBar, rating: Float, fromUser: Boolean) {
        if (fromUser) {
            viewModel.updateScrobbling(
                index = scrobblerIndex,
                rating = rating / ratingBar.numStars,
                status = ScrobblingStatus.entries.getOrNull(requireViewBinding().spinnerStatus.selectedItemPosition),
            )
        }
    }

    override fun onClick(v: View) {
        when (v.id) {
            R.id.button_menu -> menu?.show()

            R.id.imageView_cover -> router.openImage(
                url = viewModel.scrobblingInfo.value.getOrNull(scrobblerIndex)?.coverUrl ?: return,
                source = null,
                anchor = v,
            )
        }
    }

    private fun onScrobblingInfoChanged(scrobblings: List<ScrobblingInfo>) {
        val scrobbling = scrobblings.getOrNull(scrobblerIndex)
        if (scrobbling == null) {
            dismissAllowingStateLoss()
            return
        }
        val binding = viewBinding ?: return
        requestedStatus = null
        binding.textViewTitle.text = scrobbling.title
        binding.ratingBar.rating = scrobbling.rating * binding.ratingBar.numStars
        binding.textViewDescription.text = scrobbling.description?.sanitize()
        showStatus(scrobbling.status)
        hasBoundInitialState = true
        binding.imageViewLogo.contentDescription = getString(scrobbling.scrobbler.titleResId)
        binding.imageViewLogo.setImageResource(scrobbling.scrobbler.iconResId)
        binding.imageViewCover.setImageAsync(scrobbling.coverUrl)
    }

    private fun showStatus(status: ScrobblingStatus?) {
        val spinner = viewBinding?.spinnerStatus ?: return
        val targetPos = status?.ordinal ?: -1
        if (spinner.selectedItemPosition != targetPos) {
            isBindingSpinner = true
            spinner.setSelection(targetPos)
            spinner.post { isBindingSpinner = false }
        }
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_browser -> {
                val url = viewModel.scrobblingInfo.value.getOrNull(scrobblerIndex)?.externalUrl ?: return false
                if (!router.openExternalBrowser(url, getString(R.string.open_in_browser))) {
                    Snackbar.make(
                        viewBinding?.textViewDescription ?: return false,
                        R.string.operation_not_supported,
                        Snackbar.LENGTH_SHORT,
                    ).show()
                }
            }

            R.id.action_unregister -> {
                viewModel.unregisterScrobbling(scrobblerIndex)
                dismiss()
            }

            R.id.action_edit -> {
                val manga = viewModel.manga.value ?: return false
                val scrobblerService = viewModel.scrobblingInfo.value.getOrNull(scrobblerIndex)?.scrobbler
                activity?.router?.showScrobblingSelectorSheet(manga, scrobblerService)
                dismiss()
            }
        }
        return true
    }
}
