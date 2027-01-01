package com.tgai.app

import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgai.app.data.AppSettings
import com.tgai.app.data.ChatRef
import com.tgai.app.data.t
import com.tgai.app.ui.AgentScreen
import com.tgai.app.ui.AiScreen
import com.tgai.app.ui.AppViewModel
import com.tgai.app.ui.BotScreen
import com.tgai.app.ui.ChatThreadScreen
import com.tgai.app.ui.ChatsScreen
import com.tgai.app.ui.GlassBackground
import com.tgai.app.ui.GuideScreen
import com.tgai.app.ui.LogScreen
import com.tgai.app.ui.LoginScreen
import com.tgai.app.ui.MoreScreen
import com.tgai.app.ui.StyleScreen
import com.tgai.app.ui.WelcomeScreen
import com.tgai.app.ui.rememberPressScale
import com.tgai.app.ui.theme.LocalGlassColors
import com.tgai.app.ui.theme.TgAiTheme
import kotlin.math.roundToInt

private enum class MainTab {
    BOT, CHATS, AI, STYLE, MORE
}

class MainActivity : AppCompatActivity() {

    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val vm = appViewModel
            val settings = vm.settings
            TgAiTheme(settings) {
                OnboardingHost(vm, settings)
            }
        }
    }
}

@Composable
private fun OnboardingHost(vm: AppViewModel, settings: AppSettings) {
    var showGuide by rememberSaveable { mutableStateOf(false) }
    if (!settings.onboarded) {
        if (!showGuide) {
            WelcomeScreen(
                settings = settings,
                onLanguageChange = { vm.setLanguage(it) },
                onStyleSelected = { vm.setStyle(it) },
                onContinue = { showGuide = true },
            )
        } else {
            GuideScreen(
                onboarding = true,
                onBack = { showGuide = false },
                onDone = { vm.completeOnboarding() },
            )
        }
    } else {
        MainApp(vm)
    }
}

@Composable
private fun MainApp(vm: AppViewModel) {
    val c = LocalGlassColors.current
    var tabName by rememberSaveable { mutableStateOf(MainTab.BOT.name) }
    val tab = MainTab.entries.firstOrNull { it.name == tabName } ?: MainTab.BOT
    var showLogin by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var showLog by rememberSaveable { mutableStateOf(false) }
    var showAgent by rememberSaveable { mutableStateOf(false) }
    var threadChat by remember { mutableStateOf<ChatRef?>(null) }

    val root = when {
        showLogin -> "login"
        showGuide -> "guide"
        showLog -> "log"
        showAgent -> "agent"
        threadChat != null -> "thread"
        else -> "tabs"
    }

    AnimatedContent(
        targetState = root,
        transitionSpec = {
            if (targetState == "tabs") {
                (slideInHorizontally(tween(320)) { -it / 4 } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(300)) { it / 3 } + fadeOut(tween(200)))
            } else {
                (slideInHorizontally(tween(320)) { it / 3 } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(300)) { -it / 5 } + fadeOut(tween(200)))
            }
        },
        label = "rootScreens",
    ) { screen ->
        when (screen) {
            "login" -> {
                BackHandler { showLogin = false }
                LoginScreen(vm = vm, onBack = { showLogin = false })
            }
            "guide" -> {
                BackHandler { showGuide = false }
                GuideScreen(onboarding = false, onBack = { showGuide = false }, onDone = { showGuide = false })
            }
            "log" -> {
                BackHandler { showLog = false }
                LogScreen(onBack = { showLog = false })
            }
            "agent" -> {
                BackHandler { showAgent = false }
                AgentScreen(vm = vm, onBack = { showAgent = false })
            }
            "thread" -> {
                val chat = threadChat
                BackHandler { threadChat = null }
                if (chat != null) {
                    ChatThreadScreen(
                        vm = vm,
                        chatId = chat.id,
                        chatTitle = chat.title,
                        isGroup = chat.isGroup,
                        onBack = { threadChat = null },
                    )
                }
            }
            else -> {
                GlassBackground {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .statusBarsPadding(),
                        ) {
                            AnimatedContent(
                                targetState = tab,
                                transitionSpec = {
                                    val forward = targetState.ordinal > initialState.ordinal
                                    (
                                        fadeIn(tween(220)) +
                                            slideInHorizontally(
                                                animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                                            ) { if (forward) it / 8 else -it / 8 } +
                                            scaleIn(initialScale = 0.97f, animationSpec = tween(260))
                                        ) togetherWith (
                                        fadeOut(tween(140)) +
                                            slideOutHorizontally(tween(180)) { if (forward) -it / 14 else it / 14 } +
                                            scaleOut(targetScale = 0.985f, animationSpec = tween(180))
                                        )
                                },
                                label = "tabs",
                            ) { currentTab ->
                                when (currentTab) {
                                    MainTab.BOT -> BotScreen(
                                        vm = vm,
                                        onOpenLogin = { showLogin = true },
                                        onOpenGuide = { showGuide = true },
                                        onOpenLog = { showLog = true },
                                        onOpenAiTab = { tabName = MainTab.AI.name },
                                        onOpenChatsTab = { tabName = MainTab.CHATS.name },
                                    )
                                    MainTab.CHATS -> ChatsScreen(
                                        vm = vm,
                                        onOpenThread = { ref -> threadChat = ref },
                                        onOpenAgent = { showAgent = true },
                                    )
                                    MainTab.AI -> AiScreen(vm)
                                    MainTab.STYLE -> StyleScreen(vm)
                                    MainTab.MORE -> MoreScreen(
                                        vm = vm,
                                        onOpenGuide = { showGuide = true },
                                        onOpenLog = { showLog = true },
                                        onOpenLogin = { showLogin = true },
                                    )
                                }
                            }
                        }
                        GlassBottomBar(
                            selected = tab,
                            onSelect = { next -> tabName = next.name },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassBottomBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    val c = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val items = listOf(
        Triple(MainTab.BOT, Icons.Rounded.SmartToy, "nav_bot"),
        Triple(MainTab.CHATS, Icons.Rounded.Forum, "nav_chats"),
        Triple(MainTab.AI, Icons.Rounded.AutoAwesome, "nav_ai"),
        Triple(MainTab.STYLE, Icons.Rounded.Palette, "nav_style"),
        Triple(MainTab.MORE, Icons.Rounded.MoreHoriz, "nav_more"),
    )
    val selectedIndex = items.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "dockIndex",
    )
    val indicatorColor by animateColorAsState(
        targetValue = when {
            c.isFrosted -> c.accent.copy(alpha = 0.13f)
            c.isGlass -> c.accent.copy(alpha = 0.16f)
            else -> Color.White.copy(alpha = 0.08f)
        },
        animationSpec = tween(260),
        label = "dockIndicator",
    )
    val shape = RoundedCornerShape(30.dp)
    val indicatorShape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, c.bgBottom.copy(alpha = 0.34f)),
                ),
            )
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .shadow(10.dp, shape, clip = false)
                .clip(shape)
                .background(c.navBackground)
                .border(0.8.dp, c.cardBorderStrong, shape)
                .padding(4.dp),
        ) {
            val density = LocalDensity.current
            val itemWidth = maxWidth / items.size
            val itemWidthPx = with(density) { itemWidth.toPx() }

            Box(
                modifier = Modifier
                    .offset { IntOffset((animatedIndex * itemWidthPx).roundToInt(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 1.5.dp)
                    .clip(indicatorShape)
                    .background(indicatorColor)
                    .then(
                        if (c.isGlass) {
                            Modifier.border(0.8.dp, c.accent.copy(alpha = 0.35f), indicatorShape)
                        } else {
                            Modifier
                        },
                    ),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, (tab, icon, labelKey) ->
                    val isSelected = selected == tab
                    val iconColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            if (c.isLight) c.accent else c.accentSecondary
                        } else {
                            c.textTertiary
                        },
                        animationSpec = tween(220),
                        label = "dockIconColor$index",
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) c.textPrimary else c.textTertiary,
                        animationSpec = tween(220),
                        label = "dockTextColor$index",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.14f else 1f,
                        animationSpec = spring(dampingRatio = 0.45f, stiffness = 480f),
                        label = "dockIconScale$index",
                    )
                    val iconLift by animateFloatAsState(
                        targetValue = if (isSelected) -1.5f else 0f,
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                        label = "dockIconLift$index",
                    )
                    val labelAlpha by animateFloatAsState(
                        targetValue = if (isSelected) 1f else 0.70f,
                        animationSpec = tween(220),
                        label = "dockLabelAlpha$index",
                    )
                    val interaction = remember { MutableInteractionSource() }
                    val pressScale = rememberPressScale(interaction)
                    val label = t(labelKey)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                            .clip(indicatorShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                            ) {
                                if (!isSelected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onSelect(tab)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.weight(1f))
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = iconColor,
                            modifier = Modifier
                                .size(21.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                    translationY = iconLift.dp.toPx()
                                },
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.2.sp),
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer { alpha = labelAlpha },
                        )
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
