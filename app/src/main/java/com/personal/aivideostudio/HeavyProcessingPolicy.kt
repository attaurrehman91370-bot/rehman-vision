package com.personal.aivideostudio

/** Keeps memory- and decoder-heavy editor jobs mutually exclusive. */
internal object HeavyProcessingPolicy {
    fun mayStartAnotherOperation(vararg operationRunning: Boolean): Boolean =
        operationRunning.none { it }
}
