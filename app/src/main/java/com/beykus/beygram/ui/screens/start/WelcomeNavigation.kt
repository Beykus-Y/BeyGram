package com.beykus.beygram.ui.screens.start

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.beykus.beygram.data.appearance.WelcomeHistory
import com.beykus.beygram.navigation.AppRoute

/** Back is a navigation choice, not a way to make an existing install new again. */
internal class WelcomeNavigation(
    private val history: WelcomeHistory,
    private val hold: MutableState<Boolean>
) {
    fun redirectToPhone(route: AppRoute) = route == AppRoute.Start && !hold.value

    fun continueToPhone(): AppRoute {
        finish()
        return AppRoute.LoginPhone
    }

    fun backToStart(): AppRoute {
        hold.value = true
        return AppRoute.Start
    }

    fun finish() {
        hold.value = false
        history.finishIntroduction()
    }
}

@Composable
internal fun rememberWelcomeNavigation(history: WelcomeHistory, account: String): WelcomeNavigation {
    val hold = rememberSaveable(account) { mutableStateOf(history.needsIntroduction) }
    return remember(history, hold) { WelcomeNavigation(history, hold) }
}
