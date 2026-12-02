package org.koitharu.kotatsu.reader.ui.pager

import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.core.prefs.ReaderAnimation
import org.koitharu.kotatsu.core.ui.BaseFragment
import org.koitharu.kotatsu.core.ui.widgets.ZoomControl
import org.koitharu.kotatsu.core.util.ext.hasGlobalPoint
import org.koitharu.kotatsu.core.util.ext.isAnimationsEnabled
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.reader.ui.ReaderState
import org.koitharu.kotatsu.reader.ui.ReaderViewModel
import kotlin.coroutines.resume

/** The longest a restored page is waited for to be laid out. */
private const val LAYOUT_WAIT_MS = 1000L

abstract class BaseReaderFragment<B : ViewBinding> :
    BaseFragment<B>(),
    ZoomControl.ZoomControlListener {

    protected val viewModel by activityViewModels<ReaderViewModel>()

    protected var readerAdapter: BaseReaderAdapter<*>? = null
        private set

    override fun onViewBindingCreated(binding: B, savedInstanceState: Bundle?) {
        super.onViewBindingCreated(binding, savedInstanceState)
        readerAdapter = onCreateAdapter()

        viewModel.content.observe(viewLifecycleOwner) {
            // content.state is explicitly set on chapter switch / mode switch — always prefer it.
            // Only fall back to getCurrentState() on initial load (state == null, adapter empty)
            // and only if getCurrentState() targets the same chapter as the incoming pages.
            val pendingState = if (it.state != null) {
                it.state
            } else {
                val currentState = viewModel.getCurrentState()
                if (currentState != null &&
                    it.pages.isNotEmpty() &&
                    readerAdapter?.hasItems != true &&
                    it.pages.any { page -> page.chapterId == currentState.chapterId }
                ) {
                    currentState
                } else {
                    it.state
                }
            }
            onPagesChanged(it.pages, pendingState)
        }
    }

    override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

    override fun onPause() {
        super.onPause()
        viewModel.saveCurrentState(getCurrentState())
    }

    override fun onDestroyView() {
        viewModel.saveCurrentState(getCurrentState())
        readerAdapter = null
        super.onDestroyView()
    }

    protected fun requireAdapter() = checkNotNull(readerAdapter) {
        "Adapter was not created or already destroyed"
    }

    /**
     * Waits until the jump to the restored page has been laid out. Reporting the page before that lets the
     * viewmodel prepend a neighbouring chapter (instant when its pages are cached) while the jump is still
     * pending: the list then lays out at the old raw position, showing the other chapter under this title.
     * A view that never lays out (hidden, zero size) does not hold the reader up for more than a moment.
     */
    protected suspend fun View.awaitLayout() {
        if (isLaidOut && !isLayoutRequested) return
        withTimeoutOrNull(LAYOUT_WAIT_MS) {
            suspendCancellableCoroutine<Unit> { cont ->
                // A layout listener fires only when this view's own bounds change, not when its children move:
                // the next frame to be drawn has been laid out
                val observer = viewTreeObserver
                val listener = object : ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        if (viewTreeObserver.isAlive) viewTreeObserver.removeOnPreDrawListener(this)
                        if (cont.isActive) cont.resume(Unit)
                        return true
                    }
                }
                observer.addOnPreDrawListener(listener)
                cont.invokeOnCancellation {
                    if (observer.isAlive) observer.removeOnPreDrawListener(listener)
                }
            }
        }
    }

    protected fun isAnimationEnabled(): Boolean = context?.isAnimationsEnabled == true && viewModel.pageAnimation.value != ReaderAnimation.NONE

    abstract fun switchPageBy(delta: Int)

    abstract fun switchPageTo(position: Int, smooth: Boolean)

    open fun scrollBy(delta: Int, smooth: Boolean): Boolean = false

    abstract fun getCurrentState(): ReaderState?

    /** The page under a point on screen. */
    abstract fun findPageHolderAt(rawX: Int, rawY: Int): BasePageHolder<*>?

    protected fun RecyclerView.findPageHolderAt(rawX: Int, rawY: Int): BasePageHolder<*>? {
        for (child in children) {
            if (child.hasGlobalPoint(rawX, rawY)) {
                return getChildViewHolder(child) as? BasePageHolder<*>
            }
        }
        return null
    }

    protected abstract fun onCreateAdapter(): BaseReaderAdapter<*>

    protected abstract suspend fun onPagesChanged(pages: List<ReaderPage>, pendingState: ReaderState?)
}
