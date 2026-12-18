package com.highsierralabs.photobench

import android.app.Application
import android.os.Bundle
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * One route on the back stack with its own ViewModelStore and SavedStateRegistry (T10 D-12, hand-written navigation): the
 * features' view models live here, so popping a route frees them (previews are megabytes), and T09's CleanViewModel gets a
 * SavedStateHandle that survives process death (its registry is saved in the activity's under "pb.entries"). Held by
 * AppViewModel, so it outlives a configuration change. Main thread only.
 */
class RouteEntry(val id: String, val route: Route, private val application: Application, restored: Bundle?) :
    ViewModelStoreOwner, LifecycleOwner, SavedStateRegistryOwner, HasDefaultViewModelProviderFactory {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    override val viewModelStore: ViewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory by lazy { SavedStateViewModelFactory(application, this) }

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply {
            set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, application)
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@RouteEntry)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@RouteEntry)
        }

    init {
        controller.performAttach()
        enableSavedStateHandles()
        controller.performRestore(restored)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    /** What this entry's registry holds now (its SavedStateHandles included). */
    fun save(): Bundle = Bundle().also { controller.performSave(it) }

    var destroyed: Boolean = false
        private set

    /** Clears the view models; the entry is not used again. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
