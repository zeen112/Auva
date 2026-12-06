package com.music.bitchord.island

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

class DynamicIslandOverlayView @JvmOverloads constructor(
    context: Context,
    private val host: DynamicIslandHost,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val viewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    init {
        setViewTreeLifecycleOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
        setViewTreeViewModelStoreOwner(this)
        handleEvent(Lifecycle.Event.ON_CREATE)
        addView(
            ComposeView(context).apply {
                setContent { DynamicIslandUi(host = host) }
            },
        )
        handleEvent(Lifecycle.Event.ON_START)
        handleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun handleEvent(event: Lifecycle.Event) {
        if (event == Lifecycle.Event.ON_CREATE) {
            savedStateRegistryController.performAttach()
            savedStateRegistryController.performRestore(null)
        }
        lifecycleRegistry.handleLifecycleEvent(event)
        if (event == Lifecycle.Event.ON_DESTROY) {
            viewModelStore.clear()
        }
    }

    override fun onDetachedFromWindow() {
        handleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDetachedFromWindow()
    }
}
