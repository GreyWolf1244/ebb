package com.greywolf.ebb.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.FocusPreset
import com.greywolf.ebb.data.Schedule
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.screens.*
import com.greywolf.ebb.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface Route {
    data object Main : Route
    /** [origin] is the list the app was opened from (see appSharedKey); null = no container transform. */
    data class App(val pkg: String, val origin: String? = null) : Route
    data class LockSetup(val pkg: String, val ruleId: Long) : Route
    data object AllApps : Route
    data object PickApp : Route
    data object Focus : Route
    data object Settings : Route
    data object Updates : Route
    data object Tracking : Route
    data object InsightTuning : Route
    data class FocusPresetEdit(val id: Long) : Route
    data class ScheduleEdit(val id: Long) : Route
}

object Deeplink { val route = MutableStateFlow<String?>(null) }

fun openPerm(ctx: Context, p: Perm) {
    val i = when (p) {
        Perm.USAGE -> Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)
        Perm.NOTIFICATIONS -> Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        Perm.OVERLAY -> Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        Perm.ACCESSIBILITY -> Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }.onFailure { runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

@Composable
fun EbbRoot(vm: EbbViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    if (!s.onboarded) {
        val ctx = LocalContext.current
        OnboardingScreen(perms, { openPerm(ctx, it) }, { vm.finishOnboarding() })
        return
    }
    Navigator(vm)
}

@Composable
private fun Navigator(vm: EbbViewModel) {
    val stack = remember { mutableStateListOf<Route>(Route.Main) }
    val current = stack.last()
    val seek = remember { SeekableTransitionState<Route>(Route.Main) }
    val transition = rememberTransition(seek, label = "nav")
    var backing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(current) { if (!backing && seek.targetState != current) seek.animateTo(current) }

    val nav = remember {
        object {
            fun push(r: Route) { stack.add(r) }
            fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
            fun replace(r: Route) { if (stack.size > 1) stack[stack.lastIndex] = r else stack.add(r) }
        }
    }

    val deeplink by Deeplink.route.collectAsStateWithLifecycle()
    LaunchedEffect(deeplink) {
        when (deeplink) {
            "insights" -> { while (stack.size > 1) nav.pop(); tab = 2 }
            "settings" -> nav.push(Route.Settings)
            "updates" -> nav.push(Route.Updates)
            "focus" -> if (vm.focus.value.active) nav.push(Route.Focus)
        }
        Deeplink.route.value = null
    }

    PredictiveBackHandler(enabled = stack.size > 1 && !backing) { progress ->
        val prev = stack[stack.size - 2]
        val cur = stack.last()
        backing = true
        try {
            progress.collect { e -> seek.seekTo(e.progress.coerceIn(0f, 1f), prev) }
            stack.removeAt(stack.lastIndex)
            seek.animateTo(prev)
        } catch (c: CancellationException) {
            scope.launch { seek.animateTo(cur) }
            throw c
        } finally {
            backing = false
        }
    }

    val snack = remember { mutableStateOf<Snack?>(null) }
    LaunchedEffect(Unit) { vm.snacks.collect { snack.value = it; delay(3500); if (snack.value == it) snack.value = null } }

    Box(Modifier.fillMaxSize().background(Ebb.Bg)) {
        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedScope provides this) {
                transition.AnimatedContent(
                    transitionSpec = {
                        val pop = stack.indexOf(initialState).let { it == -1 } || stack.indexOf(targetState) < stack.indexOf(initialState)
                        val shared = initialState is Route.App || targetState is Route.App
                        val spec = spring<IntOffset>(0.9f, 380f)
                        when {
                            shared -> fadeIn(tween(260, 60)) togetherWith fadeOut(tween(200))
                            !pop -> (slideInHorizontally(spec) { it / 3 } + fadeIn(tween(220))) togetherWith (scaleOut(targetScale = 0.94f) + fadeOut(tween(180)))
                            else -> (scaleIn(initialScale = 0.94f) + fadeIn(tween(220))) togetherWith (slideOutHorizontally(spec) { it / 3 } + fadeOut(tween(180)))
                        }.apply { targetContentZIndex = if (pop) 0f else 1f }
                    },
                    contentKey = { it },
                ) { route ->
                    CompositionLocalProvider(LocalNavAnimScope provides this) {
                        RouteContent(route, vm, tab, { tab = it }, nav::push, nav::pop, nav::replace)
                    }
                }
            }
        }
        SnackBar(snack.value, Modifier.align(Alignment.BottomCenter).padding(bottom = if (current == Route.Main) 96.dp else 24.dp).navigationBarsPadding()) { snack.value = null }
    }
}

private typealias IntOffset = androidx.compose.ui.unit.IntOffset

@Composable
private fun SnackBar(s: Snack?, modifier: Modifier, onHide: () -> Unit) {
    val ctx = LocalContext.current
    AnimatedVisibility(s != null, modifier, enter = slideInVertically(spring(0.75f, 400f)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        var last by remember { mutableStateOf(s) }
        if (s != null) last = s
        val v = last ?: return@AnimatedVisibility
        Row(Modifier.padding(horizontal = 18.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(androidx.compose.ui.graphics.Color(0xFF232838))
            .border(1.dp, Ebb.Border, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(v.text, style = T.body, modifier = Modifier.weight(1f))
            if (v.openNotifAccess) Text("Allow", style = T.label, color = Ebb.Teal, modifier = Modifier.clip(CircleShape).clickable { openPerm(ctx, Perm.NOTIFICATIONS); onHide() }.padding(6.dp))
        }
    }
}

@Composable
private fun RouteContent(
    route: Route, vm: EbbViewModel, tab: Int, onTab: (Int) -> Unit,
    push: (Route) -> Unit, pop: () -> Unit, replace: (Route) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    val snack: (String) -> Unit = { m -> scope.launch { vm.snacks.emit(Snack(m)) } }
    when (route) {
        Route.Main -> MainTabs(vm, tab, onTab, push)
        is Route.App -> {
            val rules by vm.rules.collectAsStateWithLifecycle()
            val ap by vm.appPrefs.collectAsStateWithLifecycle()
            val todayUi by vm.today.collectAsStateWithLifecycle()
            val ui by produceState<AppDetailUi?>(null, route.pkg, rules, ap, todayUi) { value = vm.appDetail(route.pkg) }
            var catDialog by remember { mutableStateOf(false) }
            val d = ui ?: AppDetailUi(route.pkg, vm.info.label(route.pkg), vm.info.category(route.pkg))
            AppDetailScreen(
                d, pop,
                sharedKey = route.origin?.let { appSharedKey(it, route.pkg) },
                onLimit = { on, m -> vm.setDailyLimit(route.pkg, on, m) },
                onNudge = { on, m -> vm.setNudge(route.pkg, on, m) },
                onBundle = { vm.setBundle(route.pkg, it) },
                onSetupLock = { push(Route.LockSetup(route.pkg, 0)) },
                onEditRule = { push(Route.LockSetup(route.pkg, it)) },
                onCategory = { catDialog = true },
                onIgnore = { vm.ignore(route.pkg); pop() },
            )
            if (catDialog) CategoryDialog(d.category, s.customCategoryName, { catDialog = false }) { vm.setCategory(route.pkg, it); catDialog = false }
        }
        is Route.LockSetup -> {
            val existing by produceState<LockRule?>(null, route.ruleId) { value = if (route.ruleId != 0L) vm.rule(route.ruleId) else null }
            if (route.ruleId != 0L && existing == null) { Box(Modifier.fillMaxSize().background(Ebb.Bg)); return }
            val initial = existing ?: LockRule(pkg = route.pkg)
            val label = vm.info.label(route.pkg)
            LockWizard(
                label, initial, existing != null,
                queuedNote = if (existing?.noEdit == true) "This lock has “changes take effect tomorrow” on, so your edits apply from tomorrow." else null,
                estimate = { vm.estimate(it) }, onClose = pop,
                onSave = { r -> scope.launch { snack(vm.saveRule(r)); pop() } },
                onDelete = existing?.let { e -> { scope.launch { snack(vm.deleteRule(e)); pop() } } },
            )
        }
        Route.AllApps -> AllAppsScreen("All apps", remember { vm.allApps() }, pop, sharedOrigin = "all") { push(Route.App(it, "all")) }
        Route.PickApp -> AllAppsScreen("Pick an app to limit", remember { vm.allApps() }, pop) { replace(Route.LockSetup(it, 0)) }
        Route.Focus -> {
            val f by vm.focus.collectAsStateWithLifecycle()
            val t by vm.tick.collectAsStateWithLifecycle()
            LaunchedEffect(f.active) { if (!f.active) pop() }
            FocusSessionScreen(f, remember(f.pausedPkgs, f.allowedPkgs) { vm.focusApps() }, System.currentTimeMillis().also { t.hashCode() }, vm::extendFocus, { vm.endFocus() }, pop)
        }
        Route.Settings -> SettingsScreen(
            s, perms, pop, { push(Route.Tracking) }, { push(Route.InsightTuning) },
            { push(Route.FocusPresetEdit(vm.limits.value.preset?.id ?: 0)) }, { openPerm(ctx, it) },
            { on -> vm.saveSettings { it.copy(enforcementOn = on) } }, { on -> vm.saveSettings { it.copy(nudgesOn = on) } },
            { on -> vm.saveSettings { it.copy(countNotifications = on) }; if (on && !perms.notifications) openPerm(ctx, Perm.NOTIFICATIONS) },
            { n -> vm.saveSettings { it.copy(displayName = n) } },
            { push(Route.Updates) },
        )
        Route.Updates -> UpdatesScreen(pop)
        Route.Tracking -> {
            val inst by vm.installed.collectAsStateWithLifecycle()
            val ap = vm.appPrefs.value
            TrackingWizard(
                s, inst, remember(inst) { vm.topInstalledForSorting() }, ap.filter { it.ignored }.map { it.pkg }.toSet(),
                ap.mapNotNull { p -> p.category?.let { c -> Category.entries.firstOrNull { it.name == c }?.let { p.pkg to it } } }.toMap(),
                perms.notifications, { openPerm(ctx, Perm.NOTIFICATIONS) }, pop,
            ) { ns, ign, ov -> vm.saveTracking(ns, ign, ov); pop() }
        }
        Route.InsightTuning -> InsightWizard(s, pop) { ns -> vm.saveSettings { ns }; snack("Insights tuned"); pop() }
        is Route.FocusPresetEdit -> {
            val inst by vm.installed.collectAsStateWithLifecycle()
            val existing by produceState<FocusPreset?>(null, route.id) { value = if (route.id != 0L) vm.preset(route.id) else null }
            if (route.id != 0L && existing == null) { Box(Modifier.fillMaxSize().background(Ebb.Bg)); return }
            FocusWizard(existing ?: FocusPreset(name = "", minutes = s.lastFocusMinutes, pausedPkgs = vm.defaultFocusApps(inst).joinToString(",")), inst, pop,
                { p -> vm.savePreset(p); snack("Preset saved"); pop() }, existing?.let { e -> { vm.deletePreset(e); pop() } })
        }
        is Route.ScheduleEdit -> {
            val sch by vm.schedules.collectAsStateWithLifecycle()
            val existing = sch.firstOrNull { it.id == route.id }
            ScheduleWizard(existing ?: Schedule(name = "", days = Days.ALL, fromMin = 22 * 60 + 30, untilMin = 7 * 60, categories = "VIDEO,SOCIAL,GAMES"), s.customCategoryName, pop,
                { sc -> vm.saveSchedule(sc); snack("Schedule saved"); pop() }, existing?.let { e -> { vm.deleteSchedule(e); pop() } })
        }
    }
}

private data class TabSpec(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val tabs = listOf(TabSpec("Today", EbbIcons.Today), TabSpec("Trends", EbbIcons.Trends), TabSpec("Insights", EbbIcons.Insights), TabSpec("Limits", EbbIcons.Limits))

@Composable
private fun MainTabs(vm: EbbViewModel, tab: Int, onTab: (Int) -> Unit, push: (Route) -> Unit) {
    val ctx = LocalContext.current
    val today by vm.today.collectAsStateWithLifecycle()
    val trends by vm.trends.collectAsStateWithLifecycle()
    val insights by vm.insights.collectAsStateWithLifecycle()
    val limits by vm.limits.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    var customFocus by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Ebb.Bg)) {
        Box(Modifier.weight(1f).statusBarsPadding()) {
            if (!perms.usage) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
                    Text("Ebb needs usage access", style = T.h1)
                    Text("It's how Ebb sees which apps you use and for how long. Your usage data never leaves your phone.", style = T.body, color = Ebb.Sub, modifier = Modifier.padding(vertical = 12.dp))
                    PillButton("Open settings", { openPerm(ctx, Perm.USAGE) }, height = 50.dp)
                }
            } else AnimatedContent(tab, transitionSpec = {
                val d = if (targetState > initialState) 1 else -1
                (fadeIn(tween(220, 60)) + slideInHorizontally(spring(0.9f, 500f)) { d * it / 12 }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(spring(0.9f, 500f)) { -d * it / 12 })
            }, label = "tabs") { t ->
                when (t) {
                    0 -> TodayScreen(today, insights.cards.filter { it.type != InsightType.WINS }, s.displayName.take(1).uppercase().ifEmpty { "E" },
                        { push(Route.App(it, "today")) }, { push(Route.AllApps) }, { vm.applyInsight(it) }, { vm.dismissInsight(it) }, { push(Route.Settings) },
                        { push(Route.Updates) })
                    1 -> TrendsScreen(trends, vm::setPeriod)
                    2 -> InsightsScreen(insights, { vm.applyInsight(it) }, { vm.dismissInsight(it) }, { push(Route.InsightTuning) })
                    else -> LimitsScreen(
                        limits, vm::setFocusMinutes, { customFocus = true }, { vm.startFocus(); push(Route.Focus) }, { push(Route.Focus) },
                        { push(Route.FocusPresetEdit(limits.preset?.id ?: 0)) }, { push(Route.PickApp) }, { push(Route.App(it, "timer")) },
                        { id -> vm.rules.value.firstOrNull { it.id == id }?.let { r -> push(Route.LockSetup(r.pkg, id)) } },
                        vm::toggleSchedule, { push(Route.ScheduleEdit(it)) }, { push(Route.ScheduleEdit(0)) }, { openPerm(ctx, Perm.OVERLAY) },
                    )
                }
            }
        }
        BottomNav(tab, onTab)
    }
    if (customFocus) MinutesDialog("Focus length", s.lastFocusMinutes, 5, 180, 5, { customFocus = false }) { vm.setFocusMinutes(it); customFocus = false }
}

@Composable
fun BottomNav(selected: Int, onSelect: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().background(Ebb.NavBg)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ebb.NavBorder))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp).padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { i, t ->
                val on = i == selected
                val pill by animateFloatAsState(if (on) 1f else 0f, Motion.spring(Spring.StiffnessMedium, 0.6f), label = "pill")
                val color by animateColorAsState(if (on) Ebb.Text else Ebb.NavOff, label = "navc")
                Column(
                    Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, null) { if (!on) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(60.dp, 32.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = 0.5f + 0.5f * pill; alpha = pill.coerceIn(0f, 1f) }.clip(CircleShape).background(Ebb.Teal.copy(alpha = 0.16f)))
                        Icon(t.icon, t.label, tint = color, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(t.label, style = T.tiny.copy(fontSize = 12.sp, fontWeight = FontWeight(if (on) 650 else 550)), color = color)
                }
            }
        }
    }
}
