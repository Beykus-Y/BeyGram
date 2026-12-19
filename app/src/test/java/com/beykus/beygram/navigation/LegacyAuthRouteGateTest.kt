package com.beykus.beygram.navigation

import com.beykus.beygram.domain.model.AuthState
import org.junit.Assert.assertEquals
import org.junit.Test

class LegacyAuthRouteGateTest {
    @Test fun expiredPrimarySessionDoesNotKeepRestoredAccountContentMounted() {
        for (route in listOf(AppRoute.Chats, AppRoute.Chat, AppRoute.ChatInfo, AppRoute.Settings)) {
            assertEquals(LegacyAuthRouteGate.Allow, legacyAuthRouteGate(true, AuthState.Ready, route))
            assertEquals(LegacyAuthRouteGate.RequireSignIn, legacyAuthRouteGate(true, AuthState.WaitingForPhone, route))
        }
    }

    @Test fun restoredProtectedRouteWaitsForTdlibWithoutImmediatelyDiscardingIt() {
        val route = appRouteFromStored(AppRoute.ChatInfo.name)
        assertEquals(LegacyAuthRouteGate.WaitForSession, legacyAuthRouteGate(true, AuthState.Idle, route))
        assertEquals(LegacyAuthRouteGate.WaitForSession, legacyAuthRouteGate(true, AuthState.Loading, route))
        assertEquals(LegacyAuthRouteGate.Allow, legacyAuthRouteGate(true, AuthState.Ready, route))
        assertEquals(LegacyAuthRouteGate.RequireSignIn, legacyAuthRouteGate(true, AuthState.WaitingForPhone, route))
    }

    @Test fun cleanStartProxyBackAndAuthChallengeRemainReachable() {
        for (route in listOf(
            AppRoute.Start, AppRoute.LoginPhone, AppRoute.LoginCode, AppRoute.LoginPassword,
            AppRoute.Proxy, AppRoute.ProxyConnect,
        )) {
            assertEquals(LegacyAuthRouteGate.Allow, legacyAuthRouteGate(true, AuthState.Idle, route))
            assertEquals(LegacyAuthRouteGate.Allow, legacyAuthRouteGate(true, AuthState.WaitingForPhone, route))
        }
    }

    @Test fun secondaryAccountKeepsItsOwnRecoveryPolicy() {
        assertEquals(LegacyAuthRouteGate.Allow, legacyAuthRouteGate(false, AuthState.WaitingForPhone, AppRoute.Chat))
    }
}
