package dev.torrential.app.policy

/** Whether any download job needs the CPU and Wi-Fi locks kept awake. */
object PowerState {
    private val activeStates = setOf("queued", "metadata", "checking", "downloading")

    fun keepsLocks(states: List<String>): Boolean = states.any { it in activeStates }
}
