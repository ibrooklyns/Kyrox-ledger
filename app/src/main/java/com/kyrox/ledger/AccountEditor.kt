package com.kyrox.ledger

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// ---------------------------------------------------------------------------------------------
// Add / edit account
//
// One short form: photo, nickname and email in a single grouped card, the AI service as one row
// that opens a picker, and the optional Group / Model fields folded into "More details".
// "Add account" is pinned at the bottom and, while it is disabled, says why.
// ---------------------------------------------------------------------------------------------


/** Quiet suggestion chip: outline only, filled when picked. Tap again to clear. */
@Composable
private fun SuggestionChip(text: String, selected: Boolean, description: String? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = RoundedCornerShape(50)
    Text(
        text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (selected) p.onSel else p.sub,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .widthIn(max = 240.dp)
            .clip(shape)
            .background(if (selected) p.insetSurface else Color.Transparent)
            .hairlineBorder(shape, active = selected)
            .pressable(Role.Button) { haptic(Haptic.SELECT); onClick() }
            .semantics {
                this.selected = selected
                if (description != null) contentDescription = description
            }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

/** Wrapping chips for names already used on other accounts. Nothing is shown until there are some. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionRow(items: List<String>, current: String, onPick: (String) -> Unit) {
    if (items.isEmpty()) return
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { s ->
            val picked = nameKey(s) == nameKey(current)
            SuggestionChip(s, picked) { onPick(if (picked) "" else s) }
        }
    }
}

/** Name ideas built from the email on a new account. Tap one to use it. Nothing is shown until there are some. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameIdeasRow(items: List<String>, current: String, onPick: (String) -> Unit) {
    if (items.isEmpty()) return
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { s ->
            val picked = nameKey(s) == nameKey(current)
            SuggestionChip(s, picked, description = "Suggested nickname $s") { onPick(if (picked) "" else s) }
        }
    }
}

@Composable
private fun ProviderTile(
    provider: Provider,
    selected: Boolean,
    modifier: Modifier,
    locked: Boolean = false,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) p.insetSurface else Color.Transparent)
            .hairlineBorder(shape, active = selected)
            .pressable(Role.Button) { haptic(Haptic.SELECT); onClick() }
            .semantics { this.selected = selected }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            ProviderBadge(provider, 34.dp)
            if (locked) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(p.insetSurface),
                    contentAlignment = Alignment.Center
                ) { LockGlyph(p.sub, 10.dp) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            provider.label, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = if (selected) p.onSel else p.sub,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun ProviderPicker(
    selected: Provider,
    locked: (Provider) -> Boolean,
    onPick: (Provider) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    GlassDialogShell(onDismissRequest = onDismiss, width = 340.dp) {
        Column(Modifier.padding(14.dp)) {
            Text(
                "AI service", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
            )
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Provider.entries.chunked(4).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { pr ->
                            ProviderTile(pr, selected == pr, Modifier.weight(1f), locked = locked(pr)) { onPick(pr) }
                        }
                        repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorSheet(
    id: Long?,
    accounts: List<Account>,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    GlassFloatingCard(onDismiss = onDismiss) { close ->
        val p = LocalPalette.current
        val ctx = LocalContext.current
        val haptic = rememberHaptic()
        val existing = if (id == null) null else accounts.firstOrNull { it.id == id }

        var name by remember { mutableStateOf(existing?.name ?: "") }
        var email by remember { mutableStateOf(existing?.email ?: "") }
        var group by remember { mutableStateOf(existing?.group ?: "") }
        var provider by remember { mutableStateOf(existing?.provider ?: Provider.CLAUDE) }
        var model by remember { mutableStateOf(existing?.model ?: "") }
        var quietAlerts by remember { mutableStateOf(existing?.quietAlerts ?: false) }
        var bestFor by remember { mutableStateOf(existing?.bestFor ?: emptySet()) }
        // "More details" starts folded; it opens by itself when editing an account that uses it.
        var showDetails by remember {
            mutableStateOf(!existing?.group.isNullOrBlank() || !existing?.model.isNullOrBlank() || existing?.bestFor?.isNotEmpty() == true)
        }
        var pickProvider by remember { mutableStateOf(false) }
        var pending by remember { mutableStateOf<Uri?>(null) }
        var removed by remember { mutableStateOf(false) }
        var pickedAnimal by remember { mutableStateOf<String?>(if (id == null) randomAvatarValue() else null) }
        var showAvatarPicker by remember { mutableStateOf(false) }
        val catalog by vm.models.collectAsState()

        // New accounts only: name ideas taken from the email, updated as it is typed.
        val nameIdeas = remember(email, accounts) {
            if (id == null) nameIdeasFromEmail(email, accounts.map { it.name }) else emptyList()
        }

        val groupSuggestions = remember(accounts) {
            accounts.map { it.group.trim() }.filter { it.isNotEmpty() }
                .distinctBy { nameKey(it) }.sortedBy { nameKey(it) }
        }
        // Only names the user has typed before (on accounts, or left in the old catalog). No presets.
        val modelSuggestions = remember(accounts, catalog) {
            (accounts.map { it.model } + catalog).map { it.trim() }.filter { it.isNotEmpty() }
                .distinctBy { nameKey(it) }.sortedBy { nameKey(it) }
        }

        val picked = pending
        val preview = remember(picked, removed, existing?.photo) {
            when {
                picked != null -> PhotoStore.preview(ctx, picked)
                removed -> null
                else -> PhotoCache.load(existing?.photo ?: "")
            }
        }
        // The animal on show: the one just chosen, else the one already saved on the account.
        val shownGenerated: String? = when {
            picked != null -> null
            pickedAnimal != null -> pickedAnimal
            removed -> null
            else -> existing?.photo?.takeIf { isGeneratedPhoto(it) }
        }
        val hasPhoto = picked != null || pickedAnimal != null || (!removed && !existing?.photo.isNullOrEmpty())
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                pending = uri
                pickedAnimal = null
                removed = false
            }
        }
        if (showAvatarPicker) {
            AvatarPickerDialog(
                onAnimal = { pickedAnimal = ANIMAL_PREFIX + it; pending = null; removed = false; showAvatarPicker = false },
                onOrb = { pickedAnimal = ORB_PREFIX + it; pending = null; removed = false; showAvatarPicker = false },
                onGallery = { showAvatarPicker = false; pick.launch("image/*") },
                onDismiss = { showAvatarPicker = false },
                onRemove = if (hasPhoto) {
                    {
                        showAvatarPicker = false
                        pending = null
                        pickedAnimal = null
                        removed = true
                    }
                } else null
            )
        }

        // Names must be unique (case, outer spaces and repeated inner spaces ignored). An existing
        // account keeps its own current name even if an older version let two share it.
        val nameTaken = remember(name, accounts, existing) {
            val key = nameKey(name)
            key.isNotEmpty() && key != nameKey(existing?.name ?: "") &&
                accounts.any { it.id != id && nameKey(it.name) == key }
        }
        val groupTooLong = cleanName(group).length > GROUP_NAME_MAX &&
            cleanName(group) != cleanName(existing?.group ?: "")
        val emailOk = email.isBlank() || isEmailShape(email.trim())
        val duplicateEmail = duplicateEmailAccount(accounts, email, provider, id)
        val valid = name.isNotBlank() && !nameTaken && !groupTooLong && email.isNotBlank() && emailOk && duplicateEmail == null
        // Free version limits (Pro removes them). Demo data is never limited; keeping an account's own service is always fine.
        val isPro by vm.isPro.collectAsState()
        val limitFor: (Provider) -> String? = { pr ->
            if (LedgerRepository.isDemoActive() || (existing != null && pr == existing.provider)) null
            else ProLimits.blockReason(accounts, pr, isPro, movingId = id)
        }
        val limitReason = limitFor(provider)

        // Why the button is disabled, in plain words.
        val hint: String? = when {
            name.isBlank() && email.isBlank() -> "Enter an email and a nickname to continue"
            email.isBlank() -> "Enter an email to continue"
            !emailOk -> "Check the email address"
            duplicateEmail != null -> "An account with this email already exists on ${provider.label} (${duplicateEmail.name})"
            name.isBlank() -> "Enter a nickname to continue"
            nameTaken -> "An account with this nickname already exists"
            groupTooLong -> "Use $GROUP_NAME_MAX characters or fewer for the group"
            else -> limitReason
        }
        val hintIsError = nameTaken || groupTooLong || (email.isNotBlank() && (!emailOk || duplicateEmail != null))

        // ---- header -------------------------------------------------------------------------
        SheetHeader(if (id == null) "New account" else "Edit account", onCancel = close)

        // ---- form ---------------------------------------------------------------------------
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 12.dp)
        ) {
            Column(Modifier.fillMaxWidth().cardSurface(FormCardShape)) {
                TapRow(
                    label = "Photo",
                    value = if (hasPhoto) "Change" else "Add",
                    chevronRotation = 0f,
                    onClick = { showAvatarPicker = true },
                    leading = { AvatarImage(preview, 36.dp, if (emailOk) email.trim() else "", shownGenerated?.let { animalIdOf(it) }, shownGenerated?.let { orbSeedOf(it) }) }
                )
                CardDivider()
                // Email first: the name ideas below the Nickname row are built from it.
                RowField(
                    "Email", email, { email = it }, "name@gmail.com",
                    keyboardType = KeyboardType.Email,
                    capitalization = KeyboardCapitalization.None
                )
                if (email.isNotBlank() && !emailOk) Text("Check the email address", color = p.red, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
                else if (duplicateEmail != null) Text("An account with this email already exists on ${provider.label} (${duplicateEmail.name})", color = p.red, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
                CardDivider()
                RowField(
                    "Nickname", name, { name = it }, "e.g. David Singleton",
                    capitalization = KeyboardCapitalization.Words,
                    last = !showDetails
                )
            }

            if (id == null) NameIdeasRow(nameIdeas, name) { name = it }

            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().cardSurface(FormCardShape)) {
                TapRow(
                    label = "AI service",
                    value = provider.label,
                    chevronRotation = 0f,
                    onClick = { pickProvider = true },
                    leading = { ProviderBadge(provider, 28.dp) }
                )
            }

            // Alerts are set on the account's profile later; a new account starts on Normal.
            if (id != null) {
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().cardSurface(FormCardShape).padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text("Alerts", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Segmented(
                    items = listOf(false, true),
                    selected = quietAlerts,
                    onSelect = { haptic(Haptic.SELECT); quietAlerts = it },
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp,
                    optionDescription = { if (it) "Quiet alerts" else "Normal alerts" }
                ) { quiet, selected ->
                    Text(if (quiet) "Quiet" else "Normal", color = if (selected) p.onSel else p.sub, fontSize = 14.sp)
                }
                Text("Quiet alerts are silent and lower priority.", color = p.faint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
            }

            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().cardSurface(FormCardShape)) {
                val summary = if (showDetails) "" else
                    listOf(cleanName(group), model.trim()).filter { it.isNotEmpty() }
                        .joinToString(" · ").ifEmpty { "Group, model" }
                TapRow(
                    label = "More details",
                    value = summary,
                    chevronRotation = if (showDetails) -90f else 90f,
                    onClick = { showDetails = !showDetails }
                )
                AnimatedVisibility(visible = showDetails) {
                    Column {
                        CardDivider()
                        RowField(
                            "Group", group, { group = it }, "e.g. Work",
                            capitalization = KeyboardCapitalization.Words,
                            maxLength = GROUP_NAME_MAX
                        )
                        SuggestionRow(groupSuggestions, group) { group = it }
                        CardDivider()
                        RowField(
                            "Model", model, { model = it }, "Any name you like",
                            capitalization = KeyboardCapitalization.None,
                            last = true
                        )
                        SuggestionRow(modelSuggestions, model) { model = it }
                        CardDivider()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text("Best for", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("What this account is especially useful for.", color = p.faint, fontSize = 12.sp)
                            FlowRow(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Skill.values().forEach { skill ->
                                    SuggestionChip(skill.label, skill in bestFor) {
                                        bestFor = if (skill in bestFor) bestFor - skill else bestFor + skill
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- pinned action ------------------------------------------------------------------
        PinnedAction(
            text = if (id == null) "Add account" else "Save",
            onClick = onClick@{
                if (limitReason != null) {
                    haptic(Haptic.ERROR)
                    vm.push(Sheet.Pro)
                    return@onClick
                }
                // Typing "work " for an existing "Work" joins that group instead of making a twin.
                val groupToSave = groupSuggestions.firstOrNull { nameKey(it) == nameKey(group) } ?: group
                if (id == null) vm.addAccount(name, email, groupToSave, provider, pending, model, pickedAnimal, quietAlerts, bestFor)
                else vm.editAccount(id, name, email, groupToSave, provider, pending, removed, model, pickedAnimal, quietAlerts, bestFor)
                close()
            },
            enabled = valid,
            hint = hint,
            hintIsError = hintIsError
        )

        if (pickProvider) {
            ProviderPicker(
                selected = provider,
                locked = { limitFor(it) != null },
                onPick = {
                    provider = it
                    pickProvider = false
                },
                onDismiss = { pickProvider = false }
            )
        }
    }
}
