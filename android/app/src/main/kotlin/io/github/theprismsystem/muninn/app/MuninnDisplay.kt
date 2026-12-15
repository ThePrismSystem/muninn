package io.github.theprismsystem.muninn.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The display Muninn's activity is started on, or null while none is; the run overlays keep off
 * it. Android can stop one activity after starting the next, so only the activity that started
 * last clears it.
 */
class MuninnDisplay {
    private var owner: Any? = null
    private val mutable = MutableStateFlow<Int?>(null)
    val current: StateFlow<Int?> = mutable.asStateFlow()

    @Synchronized
    fun started(
        by: Any,
        display: Int,
    ) {
        owner = by
        mutable.value = display
    }

    @Synchronized
    fun stopped(by: Any) {
        if (owner !== by) return
        owner = null
        mutable.value = null
    }
}
