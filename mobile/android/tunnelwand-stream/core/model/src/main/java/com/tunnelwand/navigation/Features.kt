package com.tunnelwand.navigation

/**
 * Optional TunnelWand accounts are off for the first Play release. The account
 * backend (`web/backend`) has no public HTTPS host yet, and the app has neither
 * in-app account deletion, which Play requires of any app that offers sign-up,
 * nor refresh-token handling. Before turning this on, ship all three and point
 * `AccountAuthRepositoryAdapter.DEFAULT_ACCOUNT_BASE_URL` at the new host.
 */
const val ACCOUNTS_ENABLED = false
