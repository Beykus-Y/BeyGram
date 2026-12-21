package com.beykus.beygram.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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

/** One public entry; an unavailable total is never inferred from cached members. */
@Composable
internal fun ProfileMembersLink(memberCount: Int?, onClick: () -> Unit) {
    val label = if (memberCount != null) stringResource(R.string.profile_members_all, memberCount)
        else stringResource(R.string.profile_members_all_unknown)
    ProfileShortcut(label, "chat_profile_all_members", onClick, leading = {
        Icon(Icons.Rounded.Groups, null, Modifier.size(19.dp), tint = beyGramPalette().accent)
    }) {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp))
    }
}

@Composable
internal fun ProfileMembersHidden() {
    Text(
        stringResource(R.string.profile_members_hidden), color = beyGramPalette().textSecondary, fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
    )
}

@Composable
internal fun ProfileDetailsLink(expanded: Boolean, onClick: () -> Unit) {
    ProfileShortcut(
        stringResource(if (expanded) R.string.profile_group_hide_details else R.string.profile_group_about),
        "chat_profile_group_about", onClick,
    ) {
        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(22.dp))
    }
}

@Composable
private fun ProfileShortcut(
    label: String,
    tag: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    indicator: @Composable () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().profileCardSurface().heightIn(min = 48.dp).testTag(tag),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            leading?.invoke()
            Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            indicator()
        }
    }
}
