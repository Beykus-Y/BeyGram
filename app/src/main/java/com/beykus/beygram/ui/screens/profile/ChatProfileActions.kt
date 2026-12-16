package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.ui.components.Button
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.styledShape

/** The return action uses the same navigation as the profile's toolbar. */
@Composable
internal fun ChatProfileReturnAction(kind: ProfileKind, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = beyGramPalette()
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = styledShape(14.dp),
        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().heightIn(min = 48.dp).testTag("chat_profile_return"),
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
    ) {
        Text(
            text = stringResource(if (kind == ProfileKind.Channel) R.string.profile_action_return_channel else R.string.profile_action_return_chat),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

/** Counts from TDLib are optional; the preview size is never a substitute for the total. */
@Composable
internal fun ProfileMembersLink(memberCount: Int?, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat_profile_all_members")) {
        Text(
            text = if (memberCount != null) stringResource(R.string.profile_members_all, memberCount)
                else stringResource(R.string.profile_members_all_unknown),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}
