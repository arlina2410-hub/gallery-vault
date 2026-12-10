package com.example.gallerypoc.core.model

/**
 * A request to move a backup record into [target]. The caller decides the target from the
 * PRD §7.1 trigger notes; the reducer only enforces the table.
 */
@JvmInline
value class BackupEvent(val target: BackupState)

/** A request to move a restore job into [target]. */
@JvmInline
value class RestoreEvent(val target: RestoreState)

/** Outcome of a state-machine step. An illegal step carries no new state. */
sealed interface TransitionResult<out S> {
    data class Allowed<S>(val state: S) : TransitionResult<S>
    data class Illegal<S>(val from: S, val to: S) : TransitionResult<S>

    val isAllowed: Boolean
        get() = this is Allowed
}

/** Pure backup reducer. Illegal transitions return [TransitionResult.Illegal] and never write. */
object BackupReducer {
    fun reduce(from: BackupState, event: BackupEvent): TransitionResult<BackupState> =
        if (LegalTransitions.backupAllows(from, event.target)) {
            TransitionResult.Allowed(event.target)
        } else {
            TransitionResult.Illegal(from, event.target)
        }
}

/** Pure restore reducer. Illegal transitions return [TransitionResult.Illegal] and never write. */
object RestoreReducer {
    fun reduce(from: RestoreState, event: RestoreEvent): TransitionResult<RestoreState> =
        if (LegalTransitions.restoreAllows(from, event.target)) {
            TransitionResult.Allowed(event.target)
        } else {
            TransitionResult.Illegal(from, event.target)
        }
}
