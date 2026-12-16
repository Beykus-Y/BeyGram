package com.beykus.beygram

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MessageReply
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfilePresence
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.accessibility.rememberSystemReducedMotion
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.screens.chat.ChatEditorialDateLabel
import com.beykus.beygram.ui.screens.chat.ChatTopBar
import com.beykus.beygram.ui.screens.chat.ChatWallpaperLayer
import com.beykus.beygram.ui.screens.chat.ComposerCursor
import com.beykus.beygram.ui.screens.chat.FormattingTextField
import com.beykus.beygram.ui.screens.chat.LocalBubbleMetrics
import com.beykus.beygram.ui.screens.chat.LocalChatWallpaper
import com.beykus.beygram.ui.screens.chat.MessageBubble
import com.beykus.beygram.ui.screens.chat.SendControlFace
import com.beykus.beygram.ui.screens.chat.bubbleMetricsFor
import com.beykus.beygram.ui.screens.chat.chatBottomInsets
import com.beykus.beygram.ui.screens.chat.chatEditorialGap
import com.beykus.beygram.ui.screens.chat.chatEditorialSameTurn
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.tokensFor
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Debug-only dense chat evidence. Real app components and real system IME, but local samples and no login.
 * "baseline" is a matched geometry/control fixture (not the older APK; shared metadata colors remain current).
 * "atmosphere" is a rejected direction offered only in this fixture, not a feature or app preference.
 */
class ChatEditorialPreviewHarnessActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val ru = Configuration(newBase.resources.configuration).apply { setLocale(Locale.forLanguageTag("ru-RU")) }
        super.attachBaseContext(newBase.createConfigurationContext(ru))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = ThemeMode.entries.firstOrNull { it.name == intent.getStringExtra("mode") } ?: ThemeMode.Light
        val dark = mode.isDark(false)
        val bars = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val style = DesignStyle.entries.firstOrNull { it.name == intent.getStringExtra("style") } ?: DesignStyle.Default
        val wallpaper = when (intent.getStringExtra("wallpaper")) {
            "none" -> ChatWallpaper.None
            "aurora" -> ChatWallpaper.Preset("polar-lights")
            "lagoon" -> ChatWallpaper.Preset("lagoon")
            else -> ChatWallpaper.Preset("first-light")
        }
        val variant = intent.getStringExtra("variant") ?: "editorial"
        val keyboard = intent.getBooleanExtra("keyboard", false)
        val config = AppearanceConfig(mode = mode, wallpaper = wallpaper)
        val design = designFor(style, GlassQuality.Balanced)
        val illustration = sampleImage()
        setContent {
            BeyGramTheme(darkTheme = dark, tokens = tokensFor(config, systemDark = false), design = design) {
                CompositionLocalProvider(
                    LocalSystemReducedMotion provides rememberSystemReducedMotion(),
                    LocalChatWallpaper provides wallpaper,
                    LocalBubbleMetrics provides bubbleMetricsFor(config.bubbleStyle, config.density, config.bubbleCornerRadiusDp, design.bubbles),
                ) {
                    PreviewConversation(wallpaper, variant, keyboard, illustration)
                }
            }
        }
    }

    @Composable
    private fun PreviewConversation(wallpaper: ChatWallpaper, variant: String, keyboard: Boolean, photo: File) {
        val palette = beyGramPalette()
        val metrics = LocalBubbleMetrics.current
        val design = LocalDesignSystem.current
        val glass = if (design.recordsGlassBackdrop) rememberGlassBackdrop() else null
        val defaultBackdrop = LocalGlassBackdrop.current
        var draft by rememberSaveable { mutableStateOf(if (keyboard) "Скину ещё пару вариантов" else "") }
        val cursor = remember { ComposerCursor() }
        val emptyMedia = remember { MutableStateFlow(MediaFileState(0)) }
        val media = remember(photo) {
            MutableStateFlow(MediaFileState(81, size = photo.length(), localPath = photo.path, downloadedBytes = photo.length()))
        }
        val noEmoji = remember { MutableStateFlow<CustomEmoji?>(null) }
        val rows = remember { messages.asReversed() }
        CompositionLocalProvider(LocalGlassBackdrop provides (glass ?: defaultBackdrop)) {
            Box(Modifier.fillMaxSize().background(palette.screen)) {
                Box(Modifier.fillMaxSize().let { if (glass != null) it.glassBackdropSource(glass) else it }) {
                    ChatWallpaperLayer(wallpaper)
                    if (variant == "atmosphere") {
                        // This rival adds an ambient tint; the final editorial design avoids that extra layer.
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                            palette.accent.copy(alpha = 0.18f), Color.Transparent, palette.accent.copy(alpha = 0.22f)
                        ))))
                    }
                }
                Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
                    ChatTopBar(
                        chat = chat, info = profile, lastSeenStyle = LastSeenStyle.Relative,
                        onBack = ::finish, onInfo = {}, onSearch = {}, observeFile = { emptyMedia }, downloadFile = {},
                    )
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().padding(vertical = metrics.listPadding),
                        reverseLayout = true,
                    ) {
                        itemsIndexed(rows, key = { _, row -> row.id }) { index, message ->
                            val older = rows.getOrNull(index + 1)
                            val marker = when (message.id) {
                                1L -> "Вчера"
                                4L -> "Сегодня"
                                else -> null
                            }
                            val gap = if (older == null) 0.dp else chatEditorialGap(
                                metrics.itemSpacing,
                                variant == "editorial" && marker == null && chatEditorialSameTurn(message, older),
                            )
                            Column(Modifier.fillMaxWidth().padding(top = gap)) {
                                if (marker != null) {
                                    if (variant == "editorial") ChatEditorialDateLabel(marker)
                                    else LegacyDateFixture(marker)
                                }
                                MessageBubble(
                                    message = message, observeFile = { if (it == 81) media else emptyMedia }, onDownloadFile = {},
                                    isRead = message.isOutgoing, onOpen = {}, onReaction = { _, _ -> },
                                    observeCustomEmoji = { noEmoji }, showSenderHeader = false,
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().background(palette.surface).chatBottomInsets(WindowInsets.safeDrawing)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        IconButton({}) { Icon(Icons.Rounded.AttachFile, contentDescription = "Вложения") }
                        FormattingTextField(
                            value = draft, entities = emptyList(), onChange = { draft = it }, onEntitiesChange = {},
                            placeholder = "Сообщение", locked = false, isError = false, modifier = Modifier.weight(1f),
                            cursor = cursor, focusOnMount = keyboard,
                        )
                        Box(Modifier.padding(start = 8.dp), contentAlignment = Alignment.Center) {
                            SendControlFace(busy = false, canSend = draft.isNotBlank(), editing = false)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun LegacyDateFixture(label: String) {
        val palette = beyGramPalette()
        val shape = RoundedCornerShape(percent = 50)
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
            Text(
                label, color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(shape).background(palette.surface)
                    .border(1.dp, palette.divider, shape).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }

    private fun sampleImage(): File {
        val file = File(cacheDir, "editorial-preview-coast.jpg")
        if (file.isFile && file.length() > 0) return file
        val w = 760
        val h = 420
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun color(value: String) = AndroidColor.parseColor(value)
        fun poly(tint: String, vararg xy: Float) {
            val path = Path().apply {
                moveTo(xy[0], xy[1])
                for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
                close()
            }
            paint.color = color(tint)
            canvas.drawPath(path, paint)
        }
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), color("#739EC5"), color("#F5C98F"), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        paint.color = color("#FFE7AC")
        canvas.drawCircle(566f, 102f, 36f, paint)
        poly("#677E91", 0f, 220f, 121f, 142f, 249f, 198f, 336f, 118f, 453f, 197f, 612f, 157f, 760f, 216f, 760f, 420f, 0f, 420f)
        poly("#3F6272", 0f, 249f, 156f, 190f, 272f, 246f, 409f, 196f, 520f, 261f, 640f, 222f, 760f, 256f, 760f, 420f, 0f, 420f)
        poly("#3B776D", 0f, 322f, 176f, 295f, 332f, 323f, 485f, 267f, 760f, 295f, 760f, 420f, 0f, 420f)
        poly("#344F4D", 0f, 361f, 150f, 347f, 286f, 383f, 464f, 330f, 760f, 380f, 760f, 420f, 0f, 420f)
        paint.color = color("#80A99B")
        paint.strokeWidth = 2f
        listOf(272f, 278f, 313f, 319f, 337f).forEachIndexed { index, y ->
            canvas.drawLine(505f + 16 * index, y, 676f - 19 * index, y, paint)
        }
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        bitmap.recycle()
        return file
    }

    private val chat = ChatPreview(
        id = 100L, title = "Лена", initials = "Л", lastMessage = UiText.Raw("Свет на закате точно пригодится."),
        lastMessageTime = "10:28", unreadCount = 0, avatarColorArgb = 0xff7560ce,
    )
    private val profile = ProfileInfo(id = chat.id, title = chat.title, firstName = chat.title, status = ProfilePresence.Online)
    private fun row(id: Long, text: String, outgoing: Boolean, date: Long): ChatMessage = ChatMessage(
        id = id, chatId = chat.id, text = text, time = "10:${20 + id}", isOutgoing = outgoing,
        dateSeconds = date, senderId = if (outgoing) 1L else 2L,
    )
    private val messages = listOf(
        row(1, "Оставим площадку над бухтой?", false, 1_700_000_000L),
        row(2, "Да, и камеру лучше поставить чуть левее.", true, 1_700_000_032L),
        row(3, "Тогда в кадр целиком войдёт берег.", true, 1_700_000_070L),
        row(4, "Глянь этот ракурс. В тихую погоду цвет воды видно даже после заката.", false, 1_700_086_410L)
            .copy(media = MessageMedia(MediaKind.Photo, 81, width = 760, height = 420)),
        row(5, "Хорошо, сниму в таком же свете.", true, 1_700_086_452L)
            .copy(reply = MessageReply(chat.id, 4L, UiText.Raw("Глянь этот ракурс."), senderName = "Лена")),
        row(6, "На верхней тропе есть место для штатива.", false, 1_700_086_510L),
        row(7, "И дорожку к воде тоже оставим 🌊", false, 1_700_086_547L),
        row(8, "Свет на закате точно пригодится.", true, 1_700_086_600L),
    )
}
