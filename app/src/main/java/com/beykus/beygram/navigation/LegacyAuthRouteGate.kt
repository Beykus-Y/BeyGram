package com.beykus.beygram.navigation

import com.beykus.beygram.domain.model.AuthState

internal enum class LegacyAuthRouteGate { Allow, WaitForSession, RequireSignIn }

/** A restored screen is not proof of an authorized TDLib session. Pre-login proxy setup remains usable. */
internal fun legacyAuthRouteGate(
    primaryAccountSelected: Boolean,
    authState: AuthState,
    requestedRoute: AppRoute,
): LegacyAuthRouteGate {
    if (!primaryAccountSelected || authState == AuthState.Ready) return LegacyAuthRouteGate.Allow
    return when (requestedRoute) {
        AppRoute.Start, AppRoute.LoginPhone, AppRoute.LoginCode, AppRoute.LoginPassword,
        AppRoute.Proxy, AppRoute.ProxyConnect -> LegacyAuthRouteGate.Allow
        else -> if (authState == AuthState.WaitingForPhone) LegacyAuthRouteGate.RequireSignIn
        else LegacyAuthRouteGate.WaitForSession
    }
}
