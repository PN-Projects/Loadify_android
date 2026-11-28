package io.loadify.core.engine.resolve

/** What the resolver is doing right now, narrated on the Analyzing screen. */
sealed interface ResolveStep {
    data object FollowingLink : ResolveStep

    data object ReadingPage : ResolveStep

    /** A retry profile is running; [attempt] counts from 1. */
    data class TryingAnotherMethod(val attempt: Int) : ResolveStep

    data object UpdatingEngine : ResolveStep

    data object CheckingDirectFile : ResolveStep

    data object SearchingPage : ResolveStep
}
