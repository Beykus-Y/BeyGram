package com.beykus.beygram.ui.screens.profile

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.deeplink.MessageEntityLink
import com.beykus.beygram.domain.model.*
import com.beykus.beygram.ui.components.*
import java.time.DayOfWeek
import java.time.format.TextStyle

internal data class ProfileDetailRow(
    val label: String,
    val value: String = "",
    val usernames: List<ProfilePublicUsername> = emptyList()
)

internal fun businessHoursText(context: Context, hours: ProfileBusinessHours): String? {
    val days = hours.dailyIntervals() ?: return null
    val locale = context.resources.configuration.locales[0]
    fun time(minute: Int) = String.format(locale, "%02d:%02d", minute / 60, minute % 60)
    return buildString {
        append(context.getString(R.string.profile_hours_zone, hours.timeZoneId))
        days.forEachIndexed { index, intervals ->
            append('\n')
            append(DayOfWeek.of(index + 1).getDisplayName(TextStyle.FULL, locale))
            append(": ")
            append(when {
                intervals.isEmpty() -> context.getString(R.string.profile_hours_closed)
                intervals.size == 1 && intervals[0] == ProfileBusinessInterval(0, 1440) ->
                    context.getString(R.string.profile_hours_all_day)
                else -> intervals.joinToString(", ") { "${time(it.startMinute)}–${time(it.endMinute)}" }
            })
        }
    }
}

@Composable
internal fun ProfileUsernameRow(row: ProfileDetailRow, onOpen: ((MessageEntityLink) -> Unit)?) {
    val palette = beyGramPalette()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(row.label, color = palette.accentInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        for ((index, username) in row.usernames.withIndex()) {
            if (index > 0) Spacer(Modifier.height(8.dp))
            val valid = normalizedPublicUsername(username.name)
            val modifier = if (valid != null && onOpen != null) {
                Modifier.fillMaxWidth().clickable { onOpen(MessageEntityLink.PublicChat(valid)) }
            } else Modifier.fillMaxWidth()
            Column(modifier) {
                SelectionContainer {
                    Text("@${username.name}", color = palette.textPrimary, fontSize = 16.sp, lineHeight = 22.sp)
                }
                if (username.collectible) {
                    Text(stringResource(R.string.profile_username_collectible), color = palette.textPrimary, fontSize = 13.sp)
                }
            }
            if (username.collectible && valid != null && onOpen != null) {
                Text("Fragment", color = palette.accentInk, fontSize = 14.sp,
                    modifier = Modifier.clickable { onOpen(MessageEntityLink.ExternalUrl("https://fragment.com/username/$valid")) }
                        .padding(vertical = 8.dp))
            }
        }
    }
}
