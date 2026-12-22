package tv.hometimer

import android.view.View
import android.view.ViewTreeObserver

/**
 * Keeps one button on a screen selected, because without a selection the remote can do nothing.
 *
 * Android drops the selection whenever something acts like a mouse or a finger (an air mouse, a phone
 * used as a remote) and when the selected button is removed.
 */
class SelectionKeeper(private val root: View, private val fallback: () -> View? = { null }) {
    private var last: View? = null

    init {
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = watch(root.viewTreeObserver)
            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        if (root.isAttachedToWindow) watch(root.viewTreeObserver)
    }

    private fun watch(observer: ViewTreeObserver) {
        observer.addOnGlobalFocusChangeListener { _, now -> if (now != null) last = now else root.post { restore() } }
        observer.addOnWindowFocusChangeListener { if (it) root.post { restore() } }
    }

    fun restore() {
        if (root.findFocus() != null) return
        val view = last?.takeIf { it.isAttachedToWindow && it.isShown } ?: fallback() ?: firstButton()
        view?.select()
    }

    private fun firstButton() = ArrayList<View>()
        .also { root.addFocusables(it, View.FOCUS_FORWARD, View.FOCUSABLES_ALL) }.firstOrNull { it.isShown }
}

/** Selects this button even while Android thinks a mouse or finger is in use. */
fun View.select() {
    isFocusableInTouchMode = true
    requestFocus()
}
