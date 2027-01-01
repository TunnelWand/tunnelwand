package com.tunnelwand.core.common

/**
 * Where the app should land the user, independent of *how* each caller
 * expresses that destination as a concrete nav route.
 *
 * This exists so the "if a paired server exists, skip the connect flow"
 * decision is made in exactly one place. Before this, the same ternary was
 * re-implemented at every call site that needed it (cold start, sign-in,
 * account creation, sign-in "skip") — easy to drift when one of them changes
 * and the others don't.
 */
sealed interface StartDestination {
    /** A paired, previously-used server exists — go straight into the app. */
    data object Home : StartDestination

    /** No paired server yet, but onboarding has already been completed. */
    data object ConnectHub : StartDestination

    /** Neither onboarding nor pairing has happened — show the first-run flow. */
    data object Onboarding : StartDestination
}

/**
 * Resolves [StartDestination] from purely local state — no network I/O.
 *
 * Deliberately does not take a reachability/health signal: whether the
 * desktop currently answers is not something the app should block initial
 * navigation on. Callers that don't have (or care about) an onboarding
 * concept — e.g. post-sign-in navigation, where onboarding is always already
 * complete by construction — pass `hasCompletedOnboarding = true`, which
 * collapses this to the plain "paired server? Home : ConnectHub" check.
 */
fun resolveStartDestination(
    hasPairedServer: Boolean,
    hasCompletedOnboarding: Boolean,
): StartDestination = when {
    hasPairedServer -> StartDestination.Home
    hasCompletedOnboarding -> StartDestination.ConnectHub
    else -> StartDestination.Onboarding
}
