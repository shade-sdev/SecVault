package ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import core.ProfileState
import core.models.UiState
import core.security.SecurityContext
import ui.components.design.*
import ui.theme.*
import viewmodel.ProfileScreenModel
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/** Profile: display name, email (also the backup share address), profile picture and window background. */
class ProfileScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val model = koinScreenModel<ProfileScreenModel>()
        val state by model.state.collectAsState()
        val toaster = rememberToasterState()

        LaunchedEffect(state) {
            when (val s = state) {
                is UiState.Success -> { toaster.show(s.message ?: "Saved", type = ToastType.Success, duration = 3.seconds); model.clearState() }
                is UiState.Error -> { toaster.show(s.message, type = ToastType.Error, duration = 5.seconds); model.clearState() }
                else -> {}
            }
        }

        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(SvColors.panel).padding(horizontal = SvSpace.xl, vertical = SvSpace.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
                ) {
                    SvIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = { navigator?.pop() })
                    Column {
                        Text("Profile", style = SvType.headline.copy(color = SvColors.textPrimary))
                        Text("Your name, picture and how SecVault looks", style = SvType.caption.copy(color = SvColors.textMuted))
                    }
                }
                SvDivider()

                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(SvSpace.xl),
                        verticalArrangement = Arrangement.spacedBy(SvSpace.xl)
                    ) {
                        Column(Modifier.fillMaxWidth().svEnter(0)) { DetailsSection(model) }
                        Column(Modifier.fillMaxWidth().svEnter(1)) { BackgroundSection(model) }
                    }
                }
            }
            Toaster(state = toaster, alignment = Alignment.BottomEnd, darkTheme = true, showCloseButton = true, richColors = true)
        }
    }
}

@Composable
private fun Section(title: String, description: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SvSpace.md)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
            Icon(icon, null, tint = SvColors.highlight, modifier = Modifier.size(20.dp))
            Column {
                Text(title, style = SvType.title.copy(color = SvColors.textPrimary))
                Text(description, style = SvType.caption.copy(color = SvColors.textMuted))
            }
        }
        SvCard(Modifier.fillMaxWidth(), padding = SvSpace.xl) {
            Column(verticalArrangement = Arrangement.spacedBy(SvSpace.lg), content = content)
        }
    }
}

@Composable
private fun DetailsSection(model: ProfileScreenModel) {
    val name by model.name.collectAsState()
    val email by model.email.collectAsState()
    val state by model.state.collectAsState()
    val working by model.working.collectAsState()
    val user = SecurityContext.authenticatedUser
    val shownName = name.ifBlank { user?.userName.orEmpty() }

    Section("Profile", "Shown in the sidebar and on the welcome screen", Icons.Default.Person) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.xl)) {
            ProfilePicture(shownName, onChoose = { pickImage("Choose a profile picture")?.let(model::setAvatar) })
            Column(verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                Text(shownName, style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 20.sp))
                Text(email, style = SvType.bodySmall.copy(color = SvColors.highlight))
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                    SvButton(
                        if (ProfileState.avatar == null) "Add picture" else "Change picture",
                        icon = Icons.Default.AddAPhoto, style = SvButtonStyle.Secondary, loading = working,
                        onClick = { pickImage("Choose a profile picture")?.let(model::setAvatar) }
                    )
                    if (ProfileState.avatar != null) {
                        SvButton("Remove", icon = Icons.Default.Delete, style = SvButtonStyle.Ghost, onClick = model::removeAvatar)
                    }
                }
            }
        }
        SvDivider()
        SvTextField(
            name, model::onNameChange, "Name", leadingIcon = Icons.Default.Badge,
            placeholder = user?.userName.orEmpty(),
            helper = "Leave empty to use your ${core.platform.Platform.name} user name.",
            modifier = Modifier.fillMaxWidth()
        )
        SvTextField(
            user?.userName.orEmpty(), {}, "${core.platform.Platform.name} account", leadingIcon = Icons.Default.AccountCircle,
            enabled = false, helper = "You sign in with this account. It can't be changed here.",
            modifier = Modifier.fillMaxWidth()
        )
        SvTextField(
            email, model::onEmailChange, "Email", leadingIcon = Icons.Default.Email,
            helper = "Also the address Google Drive backups are shared with (Settings → Google Drive backup).",
            modifier = Modifier.fillMaxWidth(), onSubmit = model::saveDetails
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SvButton(
                "Save", icon = Icons.Default.Check, onClick = model::saveDetails,
                enabled = model.detailsChanged && email.isNotBlank(), loading = state is UiState.Loading
            )
        }
    }
}

/** Round picture (or initial) with a camera overlay on hover; click to choose a new one. */
@Composable
private fun ProfilePicture(name: String, onChoose: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val overlay by animateFloatAsState(if (hovered) 1f else 0f)
    val avatar = ProfileState.avatar
    SvTooltip("Change picture") {
        Box(
            Modifier.svPress(interaction, pressed = 0.95f, hovered = 1.03f).size(96.dp).clip(CircleShape)
                .background(SvColors.elevated).border(2.dp, SvColors.accent.copy(alpha = 0.6f), CircleShape)
                .hoverable(interaction).clickable(interaction, indication = null, onClick = onChoose)
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center
        ) {
            if (avatar != null) {
                Image(avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(name.trim().firstOrNull()?.uppercase() ?: "?", style = SvType.display.copy(color = SvColors.textPrimary, fontSize = 38.sp))
            }
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = overlay }.background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.PhotoCamera, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
        }
    }
}

@Composable
private fun BackgroundSection(model: ProfileScreenModel) {
    val profile = ProfileState.profile
    val background = ProfileState.background
    val working by model.working.collectAsState()

    Section("Background", "A picture behind the whole app, seen through its glass panels", Icons.Default.Wallpaper) {
        Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xl), verticalAlignment = Alignment.CenterVertically) {
            // Small preview of the window: the image as the app draws it, with a glass panel over it.
            Box(
                Modifier.width(240.dp).height(135.dp).clip(SvShapes.lg).background(SvBrushes.window)
                    .border(1.dp, SvColors.borderStrong, SvShapes.lg)
            ) {
                if (background != null) {
                    Image(
                        background, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                            .graphicsLayer { alpha = profile.backgroundOpacity; scaleX = 1.06f; scaleY = 1.06f }
                            .blur((profile.backgroundBlur * 0.35f).dp, BlurredEdgeTreatment.Rectangle)
                    )
                } else {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Image, null, tint = SvColors.textMuted, modifier = Modifier.size(28.dp).svFloat())
                        Text("No image", style = SvType.caption.copy(color = SvColors.textMuted))
                    }
                }
                Box(Modifier.width(64.dp).fillMaxHeight().background(SvColors.sidebar))
                Box(Modifier.padding(start = 76.dp, top = 14.dp, end = 12.dp).fillMaxWidth().height(22.dp).clip(SvShapes.sm).background(SvColors.card))
                Box(Modifier.padding(start = 76.dp, top = 44.dp, end = 12.dp).fillMaxWidth().height(78.dp).clip(SvShapes.sm).background(SvColors.card).border(1.dp, SvColors.border, SvShapes.sm))
            }
            Column(verticalArrangement = Arrangement.spacedBy(SvSpace.sm)) {
                SvButton(
                    if (background == null) "Choose image…" else "Change image…", icon = Icons.Default.Image, loading = working,
                    onClick = { pickImage("Choose a background image")?.let(model::setBackground) }
                )
                if (background != null) {
                    SvButton("Remove", icon = Icons.Default.HideImage, style = SvButtonStyle.Ghost, onClick = model::removeBackground)
                }
                Text(
                    "Large images are scaled down to 2560 px.",
                    style = SvType.caption.copy(color = SvColors.textMuted)
                )
            }
        }

        if (background != null) {
            SvDivider()
            LookSlider(
                "Visibility", "${(profile.backgroundOpacity * 100).roundToInt()}%",
                profile.backgroundOpacity, 0.1f..0.8f,
                onChange = { model.previewLook(it, profile.backgroundBlur) }, onDone = model::saveLook
            )
            LookSlider(
                "Frosted glass blur", if (profile.backgroundBlur == 0) "Off" else "${profile.backgroundBlur}",
                profile.backgroundBlur.toFloat(), 0f..40f,
                onChange = { model.previewLook(profile.backgroundOpacity, it.roundToInt()) }, onDone = model::saveLook
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SvButton("Reset look", icon = Icons.Default.RestartAlt, style = SvButtonStyle.Ghost, onClick = model::resetLook)
            }
        }
    }
}

@Composable
private fun LookSlider(label: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = SvType.label.copy(color = SvColors.textSecondary), modifier = Modifier.weight(1f))
            Text(value, style = SvType.label.copy(color = SvColors.textPrimary))
        }
        SvSlider(value = current, onValueChange = onChange, valueRange = range, onValueChangeFinished = onDone)
    }
}

/** Native file chooser for pictures; null when cancelled or unreadable. */
private fun pickImage(title: String): ByteArray? {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, title, java.awt.FileDialog.LOAD)
    dialog.file = "*.png;*.jpg;*.jpeg;*.webp;*.gif;*.bmp"
    dialog.setFilenameFilter { _, name -> name.lowercase().substringAfterLast('.') in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp") }
    dialog.isVisible = true
    val dir = dialog.directory ?: return null
    val name = dialog.file ?: return null
    return runCatching { java.io.File(dir, name).readBytes() }.getOrNull()
}
