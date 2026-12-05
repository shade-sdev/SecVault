package ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import core.models.FormType
import core.security.PasswordHealth
import ui.components.design.*
import ui.theme.*
import viewmodel.HealthScreenModel
import kotlin.math.roundToInt

class HealthScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val model = koinScreenModel<HealthScreenModel>()
        val report by model.report.collectAsState()
        val checking by model.checking.collectAsState()
        val error by model.error.collectAsState()

        // Reload when coming back from fixing an entry.
        LaunchedEffect(Unit) { model.load() }

        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(SvColors.panel).padding(horizontal = SvSpace.xl, vertical = SvSpace.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
            ) {
                SvIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = { navigator?.pop() })
                Column(Modifier.weight(1f)) {
                    Text("Password health", style = SvType.headline.copy(color = SvColors.textPrimary))
                    Text("Weak, reused, old, expired and breached logins", style = SvType.caption.copy(color = SvColors.textMuted))
                }
                SvButton(
                    if (report?.breachesChecked == true) "Check again" else "Check for breaches",
                    icon = Icons.Default.TravelExplore,
                    loading = checking,
                    onClick = model::checkBreaches
                )
            }
            SvDivider()

            val current = report
            if (current == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SvColors.highlight)
                }
                return@Column
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth(),
                    contentPadding = PaddingValues(SvSpace.xl),
                    verticalArrangement = Arrangement.spacedBy(SvSpace.lg)
                ) {
                    item { Summary(current) }
                    item {
                        Text(
                            if (current.breachesChecked) "Breach check done with Have I Been Pwned."
                            else "Breach check is optional. It sends only the first 5 characters of each password's SHA-1 hash " +
                                    "to Have I Been Pwned, never the password itself.",
                            style = SvType.caption.copy(color = SvColors.textMuted)
                        )
                    }
                    error?.let { message ->
                        item { SvBadge(message, SvColors.danger, SvColors.dangerContainer, Icons.Default.ErrorOutline) }
                    }

                    if (current.issues.isEmpty()) {
                        item {
                            SvEmptyState(
                                Icons.Default.VerifiedUser, "All good",
                                if (current.total == 0) "Add some logins to see their health." else "No weak, reused or old passwords found.",
                                modifier = Modifier.height(260.dp)
                            )
                        }
                    } else {
                        item { SvSectionTitle("Needs attention (${current.issues.size})") }
                        itemsIndexed(current.issues, key = { _, it -> it.entry.id }) { index, issue ->
                            IssueRow(issue, Modifier.svEnter(index + 6, play = index < 12)) {
                                navigator?.push(PasswordMgntScreen(issue.entry, FormType.MODIFIATION))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Summary(report: PasswordHealth.Report) {
    Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.md), verticalAlignment = Alignment.CenterVertically) {
        // The ring fills and the score counts up to the result.
        val filled = remember(report) { Animatable(0f) }
        LaunchedEffect(report) { filled.animateTo(1f, tween(svDuration(1100), easing = SvEasing.Emphasized)) }
        SvCard(Modifier.width(180.dp).height(132.dp).svEnter(0)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val color = when {
                    report.score >= 80 -> SvColors.success
                    report.score >= 50 -> SvColors.warning
                    else -> SvColors.danger
                }
                CircularProgressIndicator(
                    progress = { report.score / 100f * filled.value }, color = color, trackColor = SvColors.elevated,
                    strokeWidth = 8.dp, strokeCap = StrokeCap.Round, modifier = Modifier.size(96.dp)
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(report.score * filled.value).roundToInt()}", style = SvType.display.copy(color = SvColors.textPrimary))
                    Text("score", style = SvType.caption.copy(color = SvColors.textMuted))
                }
            }
        }
        Stat(Modifier.weight(1f).svEnter(1), Icons.Default.GppBad, "Breached",
            if (report.breachesChecked) report.count(PasswordHealth.Kind.BREACHED).toString() else "–", SvColors.danger)
        Stat(Modifier.weight(1f).svEnter(2), Icons.Default.ContentCopy, "Reused", report.count(PasswordHealth.Kind.REUSED).toString(), SvColors.warning)
        Stat(Modifier.weight(1f).svEnter(3), Icons.Default.GppMaybe, "Weak", report.count(PasswordHealth.Kind.WEAK).toString(), SvColors.warning)
        Stat(Modifier.weight(1f).svEnter(4), Icons.Default.EventBusy, "Expired", report.count(PasswordHealth.Kind.EXPIRED).toString(), SvColors.danger)
        Stat(Modifier.weight(1f).svEnter(5), Icons.Default.History, "Old", report.count(PasswordHealth.Kind.OLD).toString(), SvColors.textSecondary)
    }
}

@Composable
private fun Stat(modifier: Modifier, icon: ImageVector, label: String, value: String, color: Color) {
    SvCard(modifier.height(132.dp)) {
        Icon(icon, color)
        Spacer(Modifier.weight(1f))
        Text(value, style = SvType.display.copy(color = SvColors.textPrimary))
        Text(label, style = SvType.caption.copy(color = SvColors.textMuted))
    }
}

@Composable
private fun Icon(icon: ImageVector, color: Color) =
    androidx.compose.material3.Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))

@Composable
private fun IssueRow(issue: PasswordHealth.Issue, modifier: Modifier = Modifier, onFix: () -> Unit) {
    SvCard(modifier.fillMaxWidth(), padding = SvSpace.md) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.md)) {
            SvAvatar(issue.entry.name, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                Text(issue.entry.name, style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 15.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                    issue.kinds.forEach { kind ->
                        val (color, container) = when (kind) {
                            PasswordHealth.Kind.BREACHED, PasswordHealth.Kind.EXPIRED -> SvColors.danger to SvColors.dangerContainer
                            PasswordHealth.Kind.OLD -> SvColors.textSecondary to SvColors.hover
                            else -> SvColors.warning to SvColors.warningContainer
                        }
                        val text = when (kind) {
                            PasswordHealth.Kind.BREACHED -> "Breached ${"%,d".format(issue.breachCount ?: 0)}×"
                            PasswordHealth.Kind.REUSED -> "Reused in ${issue.reusedWith} other${if (issue.reusedWith == 1) "" else "s"}"
                            PasswordHealth.Kind.WEAK -> "Weak (${issue.strength}%)"
                            PasswordHealth.Kind.EXPIRED -> "Expired ${issue.entry.expires}"
                            PasswordHealth.Kind.OLD -> kind.label
                        }
                        SvBadge(text, color, container)
                    }
                }
            }
            SvButton("Fix", onClick = onFix, icon = Icons.Default.Edit, style = SvButtonStyle.Secondary)
        }
    }
}
