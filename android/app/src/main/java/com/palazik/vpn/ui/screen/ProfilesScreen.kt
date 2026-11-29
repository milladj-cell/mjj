package com.palazik.vpn.ui.screen

import android.content.Context
import android.content.Intent // ⚠️ این خط برای اشتراک‌گذاری اضافه شده
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.palazik.vpn.data.codec.ProfileCodec
import com.palazik.vpn.data.codec.QrCodec
import com.palazik.vpn.data.model.*
import com.palazik.vpn.ui.theme.miuixSpringScroll
import com.palazik.vpn.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfilesScreen(vm: MainViewModel) {
    val ui        by vm.ui.collectAsState()
    val context   = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keyboard  = LocalSoftwareKeyboardController.current
    val scope     = rememberCoroutineScope()

    var showImport    by remember { mutableStateOf(false) }
    var showManual    by remember { mutableStateOf(false) }
    var editProfile   by remember { mutableStateOf<VpnProfile?>(null) }
    var deleteProfile by remember { mutableStateOf<VpnProfile?>(null) }
    var showShareLink by remember { mutableStateOf(false) }
    var showQr        by remember { mutableStateOf(false) }
    var qrBitmap      by remember { mutableStateOf<Bitmap?>(null) }
    var importText    by remember { mutableStateOf("") }
    var previewProfile by remember { mutableStateOf<VpnProfile?>(null) }
    var previewErrors by remember { mutableStateOf<List<String>>(emptyList()) }
    var importMenuExpanded by remember { mutableStateOf(false) }
    var topMenuExpanded by remember { mutableStateOf(false) }
    
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    
    var bulkPreviewProfiles by remember { mutableStateOf<List<VpnProfile>>(emptyList()) }

    // ذخیره سازی محلی برای حالت مرتب‌سازی
    val sortPrefs = remember { context.getSharedPreferences("palazik_sort_prefs", Context.MODE_PRIVATE) }
    var currentSortMode by remember { 
        mutableStateOf(ProfileSortMode.values().firstOrNull { it.label == sortPrefs.getString("sort_mode", "Default order") } ?: ProfileSortMode.DEFAULT) 
    }

    val visibleProfiles = remember(ui.profiles, searchQuery, currentSortMode) {
        ui.profiles
            .filter {
                searchQuery.isBlank() ||
                    it.name.contains(searchQuery, true) ||
                    it.address.contains(searchQuery, true) ||
                    it.protocol.name.contains(searchQuery, true)
            }
            .let { list ->
                when (currentSortMode) {
                    ProfileSortMode.DEFAULT -> list
                    ProfileSortMode.NAME    -> list.sortedBy { it.name.lowercase() }
                    ProfileSortMode.LATENCY -> list.sortedBy { if (it.latencyMs < 0) Long.MAX_VALUE else it.latencyMs }
                }
            }
    }

    fun handleImport(raw: String) {
        val trimmed = raw.trim()
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotBlank() }

        if (lines.size > 1) {
            val validProfiles = mutableListOf<VpnProfile>()
            lines.forEach { line ->
                val profile = ProfileCodec.decode(line)
                if (profile != null && ProfileValidator.validate(profile).isEmpty()) {
                    validProfiles.add(profile)
                }
            }
            if (validProfiles.isNotEmpty()) {
                bulkPreviewProfiles = validProfiles
                showImport = false
                importText = ""
            } else {
                vm.showSnack("هیچ کانفیگ معتبری پیدا نشد!")
            }
        } else {
            val profile = ProfileCodec.decode(trimmed)
            if (profile == null) {
                vm.importProfileFromLink(trimmed)
                showImport = false
            } else {
                previewProfile = profile
                previewErrors = ProfileValidator.validate(profile)
                showImport = false
            }
        }
    }

    val qrImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    QrCodec.decodeFromUri(context.applicationContext, uri)
                }
                if (decoded != null) {
                    importText = decoded
                    handleImport(decoded)
                } else {
                    vm.showSnack("No QR code found in image")
                }
            }
        }
    }

    val cameraQrLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.Default) {
                    QrCodec.decodeFromBitmap(bitmap)
                }
                if (decoded != null) {
                    importText = decoded
                    handleImport(decoded)
                } else {
                    vm.showSnack("No QR code found in photo")
                }
            }
        }
    }

    fun importFromClipboard() {
        val text = clipboard.getText()?.text?.trim().orEmpty()
        if (text.isBlank()) {
            vm.showSnack("Clipboard is empty")
            return
        }
        importText = text
        handleImport(text)
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {

        if (ui.isSelectionMode) {
            // ⚠️ اینجا تغییر کرده: دکمه‌های کپی و اشتراک‌گذاری اضافه شدند
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.clearSelection() }) {
                    Icon(Icons.Rounded.Close, "Cancel selection")
                }
                Text(
                    "${ui.selectedProfileIds.size} selected",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                
                // دکمه کپی لینک‌ها
                IconButton(onClick = {
                    val selectedProfiles = ui.profiles.filter { ui.selectedProfileIds.contains(it.id) }
                    if (selectedProfiles.isNotEmpty()) {
                        val text = selectedProfiles.joinToString("\n") { ProfileCodec.encodeNative(it) }
                        clipboard.setText(AnnotatedString(text))
                        vm.showSnack("Copied ${selectedProfiles.size} links")
                    }
                }) {
                    Icon(Icons.Rounded.ContentCopy, "Copy selected links")
                }

                // دکمه اشتراک‌گذاری
                IconButton(onClick = {
                    val selectedProfiles = ui.profiles.filter { ui.selectedProfileIds.contains(it.id) }
                    if (selectedProfiles.isNotEmpty()) {
                        val text = selectedProfiles.joinToString("\n") { ProfileCodec.encodeNative(it) }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Profiles"))
                    }
                }) {
                    Icon(Icons.Rounded.Share, "Share selected")
                }

                // دکمه حذف
                IconButton(onClick = { vm.deleteSelectedProfiles() }) {
                    Icon(Icons.Rounded.Delete, "Delete selected", tint = MaterialTheme.colorScheme.error)
                }
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                Text("Profiles", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                AnimatedVisibility(visible = ui.profiles.isNotEmpty()) {
                    Text(
                        "${ui.profiles.size} profiles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showSearchBar = !showSearchBar }) {
                        Icon(Icons.Rounded.Search, "Search")
                    }

                    AnimatedVisibility(visible = ui.profiles.isNotEmpty()) {
                        IconButton(onClick = { vm.pingAll() }) {
                            Icon(Icons.Rounded.NetworkCheck, "Ping all")
                        }
                    }

                    AnimatedVisibility(visible = ui.activeProfile != null) {
                        IconButton(onClick = { vm.generateShareLink(); showShareLink = true }) {
                            Icon(Icons.Rounded.Share, "Share active")
                        }
                    }

                    Box {
                        FilledTonalButton(
                            onClick = { importMenuExpanded = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import", color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                        ImportMenu(
                            expanded = importMenuExpanded,
                            onDismiss = { importMenuExpanded = false },
                            onLink = { importMenuExpanded = false; showImport = true },
                            onClipboard = { importMenuExpanded = false; importFromClipboard() },
                            onCameraQr = { importMenuExpanded = false; cameraQrLauncher.launch(null) },
                            onImageQr = { importMenuExpanded = false; qrImportLauncher.launch("image/*") },
                            onManual = { importMenuExpanded = false; showManual = true },
                            onWarp = { importMenuExpanded = false; vm.generateWarpProfile() },
                        )
                    }

                    Box {
                        IconButton(onClick = { topMenuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, "More options")
                        }
                        DropdownMenu(
                            expanded = topMenuExpanded,
                            onDismissRequest = { topMenuExpanded = false },
                        ) {
                            Text("Sort profiles", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            ProfileSortMode.values().forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.label) },
                                    trailingIcon = if (currentSortMode == mode) {
                                        { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }
                                    } else null,
                                    onClick = {
                                        currentSortMode = mode
                                        sortPrefs.edit().putString("sort_mode", mode.label).apply()
                                        vm.updateAppSettings(ui.settings.copy(profileSortOrder = mode.label))
                                        topMenuExpanded = false
                                    },
                                )
                            }
                            HorizontalDivider()
                            
                            DropdownMenuItem(
                                text = { Text("Select all visible") },
                                leadingIcon = { Icon(Icons.Rounded.Checklist, null) },
                                onClick = {
                                    topMenuExpanded = false
                                    vm.selectAllVisible(visibleProfiles.map { it.id })
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy visible links") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = {
                                    topMenuExpanded = false
                                    if (visibleProfiles.isNotEmpty()) {
                                        val text = visibleProfiles.joinToString("\n") { ProfileCodec.encodeNative(it) }
                                        clipboard.setText(AnnotatedString(text))
                                        vm.showSnack("Copied ${visibleProfiles.size} links")
                                    } else {
                                        vm.showSnack("No profiles to copy")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete failed (-1)") },
                                leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) },
                                onClick = {
                                    topMenuExpanded = false
                                    vm.deleteFailedProfiles()
                                }
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = showSearchBar && !ui.isSelectionMode) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search name, address...") },
                leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Rounded.Clear, null) }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }

        ui.pingProgress?.let { (completed, total) ->
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Pinging profiles...", style = MaterialTheme.typography.labelMedium)
                    Text("$completed / $total", style = MaterialTheme.typography.labelMedium)
                }
                LinearProgressIndicator(
                    progress = { completed.toFloat() / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        AnimatedContent(
            targetState = ui.profiles.isEmpty(),
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
            label = "profiles_content",
        ) { isEmpty ->
            if (isEmpty) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Rounded.VpnKey, null,
                            Modifier.size(72.dp),
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "No profiles yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Import via link or add manually",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Spacer(Modifier.height(24.dp))
                        FilledTonalButton(onClick = { importMenuExpanded = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import Profile", color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
            } else {
                GroupedProfilesList(
                    profiles      = visibleProfiles,
                    subscriptions = ui.subscriptions,
                    isSelectionMode = ui.isSelectionMode,
                    selectedIds = ui.selectedProfileIds,
                    onToggleSelection = { vm.toggleSelection(it) },
                    onSelect      = { vm.selectProfile(it) },
                    onDelete      = { profile -> deleteProfile = profile },
                    onPing        = { vm.pingProfile(it) },
                    onEdit        = { editProfile = it },
                    onDuplicate   = { vm.duplicateProfile(it) },
                    onExportNative = { vm.generateNativeLink(it); showShareLink = true },
                    onExportJson  = { vm.generateJsonConfig(it); showShareLink = true },
                    onRefreshSub  = { sub -> vm.updateSubscription(sub) },
                    onChooseBest  = { sub -> vm.chooseBestProfileForSubscription(sub) },
                )
            }
        }
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false; importText = "" },
            title = { Text("Import via Link") },
            icon  = { Icon(Icons.Rounded.Link, null) },
            text = {
                OutlinedTextField(
                    value         = importText,
                    onValueChange = { importText = it },
                    label         = { Text("Share link") },
                    placeholder   = { Text("vmess://, vless://, ss://…", style = MaterialTheme.typography.bodySmall) },
                    modifier      = Modifier.fillMaxWidth(),
                    minLines      = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                )
            },
            confirmButton = {
                Button(
                    onClick  = { handleImport(importText.trim()) },
                    enabled  = importText.isNotBlank(),
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImport = false; importText = "" }) { Text("Cancel") }
            },
        )
    }

    if (bulkPreviewProfiles.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { bulkPreviewProfiles = emptyList() },
            title = { Text("Bulk Import Preview (${bulkPreviewProfiles.size})") },
            icon = { Icon(Icons.Rounded.Preview, null) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    bulkPreviewProfiles.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                Text("${p.protocol.name} • ${p.address}:${p.port}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    var successCount = 0
                    bulkPreviewProfiles.forEach { p ->
                        if (vm.addManualProfile(p)) successCount++
                    }
                    vm.showSnack("$successCount پروفایل اضافه شد!")
                    bulkPreviewProfiles = emptyList()
                }) { Text("Import All") }
            },
            dismissButton = {
                TextButton(onClick = { bulkPreviewProfiles = emptyList() }) { Text("Cancel") }
            },
        )
    }

    previewProfile?.let { profile ->
        ImportPreviewDialog(
            profile = profile,
            errors = previewErrors,
            onDismiss = { previewProfile = null },
            onImport = {
                if (vm.addManualProfile(profile)) {
                    previewProfile = null
                    importText = ""
                }
            },
        )
    }

    if (showManual) {
        ManualProfileDialog(
            initial   = null,
            onSave    = { if (vm.addManualProfile(it)) showManual = false },
            onDismiss = { showManual = false },
        )
    }

    editProfile?.let { toEdit ->
        ManualProfileDialog(
            initial   = toEdit,
            onSave    = { if (vm.updateProfile(it)) editProfile = null },
            onDismiss = { editProfile = null },
        )
    }

    deleteProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteProfile = null },
            title = { Text("Delete Profile") },
            icon = { Icon(Icons.Rounded.Delete, null) },
            text = { Text("Delete \"${profile.name}\"?") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.removeProfile(profile.id)
                        deleteProfile = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteProfile = null }) { Text("Cancel") }
            },
        )
    }

    if (showShareLink && ui.shareLink != null) {
        AlertDialog(
            onDismissRequest = { showShareLink = false; vm.clearShareLink() },
            title = { Text("Share Profile") },
            icon  = { Icon(Icons.Rounded.Share, null) },
            text = {
                Column {
                    Text(
                        "Send this link to another MJ device:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        SelectionContainer {
                            Text(
                                ui.shareLink!!,
                                modifier = Modifier
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp),
                                style    = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    clipboard.setText(AnnotatedString(ui.shareLink!!))
                    showShareLink = false; vm.clearShareLink()
                }) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        qrBitmap = QrCodec.encode(ui.shareLink!!)
                        showShareLink = false
                        showQr = true
                    }) { Text("QR") }
                    TextButton(onClick = { showShareLink = false; vm.clearShareLink() }) { Text("Close") }
                }
            },
        )
    }

    if (showQr && qrBitmap != null) {
        AlertDialog(
            onDismissRequest = { showQr = false; vm.clearShareLink() },
            title = { Text("Profile QR") },
            icon = { Icon(Icons.Rounded.QrCode, null) },
            text = {
                Image(
                    bitmap = qrBitmap!!.asImageBitmap(),
                    contentDescription = "Profile QR",
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .aspectRatio(1f),
                )
            },
            confirmButton = {
                Button(onClick = { showQr = false; vm.clearShareLink() }) { Text("Done") }
            },
        )
    }
}

@Composable
private fun ImportMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onLink: () -> Unit,
    onClipboard: () -> Unit,
    onCameraQr: () -> Unit,
    onImageQr: () -> Unit,
    onManual: () -> Unit,
    onWarp: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        DropdownMenuItem(
            text = { Text("Paste link") },
            leadingIcon = { Icon(Icons.Rounded.Link, null) },
            onClick = onLink,
        )
        DropdownMenuItem(
            text = { Text("Clipboard") },
            leadingIcon = { Icon(Icons.Rounded.ContentPaste, null) },
            onClick = onClipboard,
        )
        DropdownMenuItem(
            text = { Text("Camera QR") },
            leadingIcon = { Icon(Icons.Rounded.PhotoCamera, null) },
            onClick = onCameraQr,
        )
        DropdownMenuItem(
            text = { Text("QR image") },
            leadingIcon = { Icon(Icons.Rounded.ImageSearch, null) },
            onClick = onImageQr,
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Manual profile") },
            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
            onClick = onManual,
        )
        DropdownMenuItem(
            text = { Text("Generate WARP") },
            leadingIcon = { Icon(Icons.Rounded.Cloud, null) },
            onClick = onWarp,
        )
    }
}

@Composable
private fun ImportPreviewDialog(
    profile: VpnProfile,
    errors: List<String>,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Preview") },
        icon = { Icon(if (errors.isEmpty()) Icons.Rounded.Preview else Icons.Rounded.Warning, null) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewRow("Name", profile.name)
                PreviewRow("Protocol", profile.protocol.name)
                PreviewRow("Server", "${profile.address}:${profile.port}")
                PreviewRow("Transport", profile.transport.name)
                PreviewRow("Security", profile.security.name)
                if (profile.sni.isNotBlank()) PreviewRow("SNI", profile.sni)
                if (errors.isNotEmpty()) {
                    HorizontalDivider()
                    errors.forEach { error ->
                        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onImport, enabled = errors.isEmpty()) { Text("Import") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun PreviewRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "-" }, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GroupedProfilesList(
    profiles: List<VpnProfile>,
    subscriptions: List<Subscription>,
    isSelectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (VpnProfile) -> Unit,
    onPing: (VpnProfile) -> Unit,
    onEdit: (VpnProfile) -> Unit,
    onDuplicate: (VpnProfile) -> Unit,
    onExportNative: (VpnProfile) -> Unit,
    onExportJson: (VpnProfile) -> Unit,
    onRefreshSub: (Subscription) -> Unit,
    onChooseBest: (Subscription) -> Unit,
) {
    val manualProfiles = remember(profiles) { profiles.filter { it.subscriptionId == null } }
    val subGroups = remember(profiles, subscriptions) {
        subscriptions.map { sub -> sub to profiles.filter { it.subscriptionId == sub.id } }
    }

    val allGroups = remember(manualProfiles, subGroups) {
        val list = mutableListOf<Triple<String, String, List<VpnProfile>>>()
        if (manualProfiles.isNotEmpty()) list.add(Triple("manual", "Manual", manualProfiles))
        subGroups.forEach { (sub, p) -> 
            if (p.isNotEmpty()) list.add(Triple(sub.id, sub.name, p)) 
        }
        list
    }

    var selectedGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    
    val currentSelectedId = if (allGroups.any { it.first == selectedGroupId }) {
        selectedGroupId
    } else {
        allGroups.firstOrNull()?.first
    }
    
    val selectedGroup = allGroups.firstOrNull { it.first == currentSelectedId }

    Column(modifier = Modifier.fillMaxSize()) {
        
        if (allGroups.size > 1) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                items(allGroups, key = { it.first }) { (id, name, list) ->
                    val isSelected = currentSelectedId == id
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedGroupId = id },
                        label = { 
                            Text(
                                "$name (${list.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            ) 
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }

        LazyColumn(modifier = Modifier.miuixSpringScroll(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val currentSub = if (selectedGroup?.first != "manual") {
                subscriptions.firstOrNull { it.id == selectedGroup?.first }
            } else null
            
            if (currentSub != null) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, 
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onChooseBest(currentSub) },
                            enabled = currentSub.profileCount > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Speed, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Best Ping", style = MaterialTheme.typography.labelSmall)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Update Subscription", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = { onRefreshSub(currentSub) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Refresh, "Refresh", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            val itemsToShow = selectedGroup?.third ?: emptyList()
            
            items(items = itemsToShow, key = { it.id }) { profile ->
                ProfileCard(
                    profile = profile,
                    subName = null,
                    isActive = profile.isActive,
                    isSelectionMode = isSelectionMode,
                    isSelected = selectedIds.contains(profile.id),
                    onToggleSelection = { onToggleSelection(profile.id) },
                    onSelect = { onSelect(profile.id) },
                    onDelete = { onDelete(profile) },
                    onPing = { onPing(profile) },
                    onEdit = { onEdit(profile) },
                    onDuplicate = { onDuplicate(profile) },
                    onExportNative = { onExportNative(profile) },
                    onExportJson = { onExportJson(profile) },
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ProfileCard(
    profile: VpnProfile,
    subName: String?,
    isActive: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelection: () -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    onPing: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onExportNative: () -> Unit,
    onExportJson: () -> Unit,
) {
    var actionsExpanded by remember { mutableStateOf(false) }
    val containerColor by animateColorAsState(
        targetValue   = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        else if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        animationSpec = tween(350),
        label         = "card_bg",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) onToggleSelection() else onSelect()
                },
                onLongClick = {
                    if (!isSelectionMode) onToggleSelection()
                }
            ),
        colors   = CardDefaults.cardColors(containerColor = containerColor),
        shape    = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelection() },
                    modifier = Modifier.padding(end = 8.dp)
                )
            }

            Column(Modifier.weight(1f)) {
                
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Badge(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)) {
                        Text(
                            profile.protocol.name,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                    
                    if (profile.transport != Transport.TCP && profile.protocol != Protocol.MASQUE) {
                        Badge(containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)) {
                            Text(
                                profile.transport.name,
                                color = MaterialTheme.colorScheme.secondary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    } else if (profile.protocol == Protocol.MASQUE) {
                        Badge(containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)) {
                            Text(
                                if (profile.transport == Transport.QUIC) "H3" else "H2",
                                color = MaterialTheme.colorScheme.secondary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    
                    if (profile.security != Security.NONE && profile.protocol != Protocol.MASQUE) {
                        Badge(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)) {
                            Text(
                                profile.security.name,
                                color = MaterialTheme.colorScheme.tertiary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }

                    if (isActive) {
                        Badge(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)) {
                            Text(
                                "ACTIVE",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    
                    if (profile.latencyMs >= 0) {
                        val latColor = when {
                            profile.latencyMs < 150 -> MaterialTheme.colorScheme.primary
                            profile.latencyMs < 400 -> MaterialTheme.colorScheme.secondary
                            else                    -> MaterialTheme.colorScheme.error
                        }
                        Badge(containerColor = latColor.copy(alpha = 0.15f)) {
                            Text(
                                "${profile.latencyMs}ms",
                                color = latColor,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    } else if (profile.lastTested > 0L) { 
                        Badge(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.15f)) {
                            Text(
                                "! -1",
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        profile.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (profile.protocol != Protocol.WIREGUARD && profile.protocol != Protocol.MASQUE) {
                        TextButton(
                            onClick = onPing,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(Icons.Rounded.NetworkCheck, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("Ping", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Box {
                        IconButton(onClick = { actionsExpanded = true }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.MoreVert, null, Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = actionsExpanded,
                            onDismissRequest = { actionsExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Duplicate") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = { actionsExpanded = false; onDuplicate() },
                            )
                            DropdownMenuItem(
                                text = { Text("Export native link") },
                                leadingIcon = { Icon(Icons.Rounded.Link, null) },
                                onClick = { actionsExpanded = false; onExportNative() },
                            )
                            DropdownMenuItem(
                                text = { Text("Export JSON") },
                                leadingIcon = { Icon(Icons.Rounded.DataObject, null) },
                                onClick = { actionsExpanded = false; onExportJson() },
                            )
                            DropdownMenuItem(
                                text = { Text("Edit") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                onClick = { actionsExpanded = false; onEdit() },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { actionsExpanded = false; onDelete() },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${profile.address}:${profile.port}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    
                    if (profile.lastTested > 0L) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Tested ${relativeTime(profile.lastTested)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                            maxLines = 1
                        )
                    }
                }
                
                AnimatedVisibility(visible = subName != null) {
                    Column {
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Subscriptions, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(4.dp))
                            Text(subName ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualProfileDialog(
    initial: VpnProfile?,
    onSave: (VpnProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    val isEdit = initial != null

    var name        by remember { mutableStateOf(initial?.name        ?: "") }
    var protocol    by remember { mutableStateOf(initial?.protocol    ?: Protocol.VLESS) }
    var address     by remember { mutableStateOf(initial?.address     ?: "") }
    var port        by remember { mutableStateOf(initial?.port?.toString() ?: "443") }
    var uuid        by remember { mutableStateOf(initial?.uuid        ?: "") }
    var transport   by remember { mutableStateOf(initial?.transport   ?: Transport.TCP) }
    var path        by remember { mutableStateOf(initial?.path        ?: "/") }
    var host        by remember { mutableStateOf(initial?.host        ?: "") }
    var security    by remember { mutableStateOf(initial?.security    ?: Security.TLS) }
    var sni         by remember { mutableStateOf(initial?.sni         ?: "") }
    var fingerprint by remember { mutableStateOf(initial?.fingerprint ?: "chrome") }
    var publicKey   by remember { mutableStateOf(initial?.publicKey   ?: "") }
    var shortId     by remember { mutableStateOf(initial?.shortId     ?: "") }
    
    var pinnedCert  by remember { mutableStateOf(initial?.pinnedPeerCertSha256 ?: "") }
    
    var vlessEncryption by remember { mutableStateOf(initial?.vlessEncryption ?: "none") }
    var vmessSecurity by remember { mutableStateOf(initial?.vmessSecurity ?: "auto") }
    var vmessExperiments by remember { mutableStateOf(initial?.vmessExperiments ?: "") }
    
    var ssMethod    by remember { mutableStateOf(initial?.ssMethod    ?: "chacha20-ietf-poly1305") }
    var ssPassword  by remember { mutableStateOf(initial?.ssPassword  ?: "") }
    var ssUot       by remember { mutableStateOf(initial?.ssUot ?: false) }
    var ssUotVersion by remember { mutableStateOf(initial?.ssUotVersion ?: 2) }
    
    var shadowTlsPassword by remember { mutableStateOf(initial?.shadowTlsPassword ?: "") }
    var shadowTlsVersion by remember { mutableStateOf(initial?.shadowTlsVersion ?: 3) }
    
    var hystPwd     by remember { mutableStateOf(initial?.hystPassword ?: "") }
    var hystObfs    by remember { mutableStateOf(initial?.hystObfs ?: "") }
    var hystObfsPwd by remember { mutableStateOf(initial?.hystObfsPassword ?: "") }
    
    var wgPrivKey   by remember { mutableStateOf(initial?.wgPrivateKey    ?: "") }
    var wgPubKey    by remember { mutableStateOf(initial?.wgPeerPublicKey  ?: "") }
    var wgPsk       by remember { mutableStateOf(initial?.wgPreSharedKey  ?: "") }
    var wgEndpoint  by remember { mutableStateOf(initial?.wgEndpoint ?: "") }
    var wgDns       by remember { mutableStateOf(initial?.wgDns       ?: "1.1.1.1") }
    var wgMtu       by remember { mutableStateOf(initial?.wgMtu?.toString() ?: "1280") }
    var wgReserved  by remember { mutableStateOf(initial?.wgReserved  ?: "") }

    var masqueTunnelIp by remember { mutableStateOf(initial?.masqueTunnelIp ?: "") }

    var echConfig   by remember { mutableStateOf(initial?.echConfig ?: "") }

    var protoExpanded     by remember { mutableStateOf(false) }
    var transportExpanded by remember { mutableStateOf(false) }
    var securityExpanded  by remember { mutableStateOf(false) }
    var vmessCipherExpanded by remember { mutableStateOf(false) }

    var muxEnabled  by remember { mutableStateOf(initial?.muxEnabled ?: true) }
    var fragmentEnabled by remember { mutableStateOf(initial?.fragmentEnabled ?: false) }

    val noTransportProtos = remember {
        listOf(Protocol.WIREGUARD, Protocol.SHADOWSOCKS, Protocol.HYSTERIA2, Protocol.SOCKS5, Protocol.HTTP, Protocol.SHADOWTLS)
    }
    val noSecurityProtos = remember {
        listOf(Protocol.WIREGUARD, Protocol.SHADOWSOCKS, Protocol.SOCKS5, Protocol.HTTP, Protocol.MASQUE)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "Edit Profile" else "Add Profile") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)

                ExposedDropdownMenuBox(expanded = protoExpanded, onExpandedChange = { protoExpanded = it }) {
                    OutlinedTextField(
                        value = protocol.name, onValueChange = {}, readOnly = true,
                        label = { Text("Protocol") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(protoExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(expanded = protoExpanded, onDismissRequest = { protoExpanded = false }) {
                        listOf(Protocol.VLESS, Protocol.VMESS, Protocol.SHADOWSOCKS, Protocol.TROJAN,
                            Protocol.HYSTERIA2, Protocol.WIREGUARD, Protocol.SOCKS5, Protocol.HTTP, Protocol.TUIC,
                            Protocol.SHADOWTLS, Protocol.MASQUE).forEach { p ->
                            DropdownMenuItem(text = { Text(p.name) }, onClick = { protocol = p; protoExpanded = false })
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, modifier = Modifier.width(88.dp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }

                when (protocol) {
                    Protocol.VMESS, Protocol.VLESS, Protocol.TROJAN, Protocol.SOCKS5, Protocol.HTTP, Protocol.TUIC -> {
                        if (protocol == Protocol.TROJAN) {
                            SecretTextField(value = uuid, onValueChange = { uuid = it }, label = "Password")
                        } else if (protocol == Protocol.SOCKS5 || protocol == Protocol.HTTP) {
                            OutlinedTextField(
                                value = uuid,
                                onValueChange = { uuid = it },
                                label = { Text("Username:password (optional)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        } else {
                            OutlinedTextField(
                                value = uuid, onValueChange = { uuid = it },
                                label = { Text("UUID") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                trailingIcon = {
                                    IconButton(onClick = { uuid = UUID.randomUUID().toString() }) {
                                        Icon(Icons.Rounded.Refresh, "Generate", Modifier.size(18.dp))
                                    }
                                },
                            )
                        }
                        if (protocol == Protocol.TUIC) {
                            SecretTextField(value = ssPassword, onValueChange = { ssPassword = it }, label = "Password")
                        }
                        if (protocol == Protocol.VLESS) {
                            OutlinedTextField(
                                value = vlessEncryption,
                                onValueChange = { vlessEncryption = it },
                                label = { Text("VLESS Encryption") },
                                placeholder = { Text("e.g. none") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                    }
                    Protocol.SHADOWSOCKS -> {
                        OutlinedTextField(value = ssMethod,   onValueChange = { ssMethod   = it }, label = { Text("Cipher")   }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        SecretTextField(value = ssPassword, onValueChange = { ssPassword = it }, label = "Password")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = ssUot, onCheckedChange = { ssUot = it })
                            Text("Enable UDP over TCP (UoT)", style = MaterialTheme.typography.bodyMedium)
                        }
                        AnimatedVisibility(visible = ssUot) {
                            OutlinedTextField(
                                value = ssUotVersion.toString(),
                                onValueChange = { ssUotVersion = it.toIntOrNull() ?: 2 },
                                label = { Text("UoT Version (1 or 2)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                    }
                    Protocol.SHADOWTLS -> {
                        SecretTextField(value = shadowTlsPassword, onValueChange = { shadowTlsPassword = it }, label = "ShadowTLS Password")
                        OutlinedTextField(
                            value = shadowTlsVersion.toString(),
                            onValueChange = { shadowTlsVersion = it.toIntOrNull() ?: 3 },
                            label = { Text("Version (1, 2, or 3)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                    Protocol.HYSTERIA2 -> {
                        SecretTextField(value = hystPwd, onValueChange = { hystPwd = it }, label = "Password")
                        OutlinedTextField(value = hystObfs, onValueChange = { hystObfs = it }, label = { Text("Obfs (e.g. salamander)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        SecretTextField(value = hystObfsPwd, onValueChange = { hystObfsPwd = it }, label = "Obfs Password")
                    }
                    Protocol.WIREGUARD -> {
                        SecretTextField(value = wgPrivKey, onValueChange = { wgPrivKey = it }, label = "Private Key")
                        OutlinedTextField(value = wgPubKey,  onValueChange = { wgPubKey  = it }, label = { Text("Peer Public Key") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        SecretTextField(value = wgPsk, onValueChange = { wgPsk = it }, label = "Pre-Shared Key (optional)")
                        OutlinedTextField(value = wgEndpoint, onValueChange = { wgEndpoint = it }, label = { Text("Endpoint") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = wgDns, onValueChange = { wgDns = it }, label = { Text("DNS") }, modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(value = wgMtu, onValueChange = { wgMtu = it }, label = { Text("MTU") }, modifier = Modifier.width(88.dp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                        OutlinedTextField(
                            value = wgReserved,
                            onValueChange = { wgReserved = it },
                            label = { Text("Reserved (WARP, optional)") },
                            placeholder = { Text("e.g. 12,34,56") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                    Protocol.MASQUE -> {
                        SecretTextField(value = wgPrivKey, onValueChange = { wgPrivKey = it }, label = "Private Key")
                        OutlinedTextField(value = wgPubKey,  onValueChange = { wgPubKey  = it }, label = { Text("Peer Public Key") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = masqueTunnelIp,  onValueChange = { masqueTunnelIp  = it }, label = { Text("Tunnel IP (e.g. 172.16.0.2)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = wgDns, onValueChange = { wgDns = it }, label = { Text("DNS (comma separated)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = sni, onValueChange = { sni = it }, label = { Text("SNI (e.g. www.cloudflare.com)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    }
                    else -> {}
                }

                AnimatedVisibility(visible = protocol !in noTransportProtos) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExposedDropdownMenuBox(expanded = transportExpanded, onExpandedChange = { transportExpanded = it }) {
                            OutlinedTextField(
                                value = transport.name, onValueChange = {}, readOnly = true,
                                label = { Text("Transport") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(transportExpanded) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(),
                            )
                            ExposedDropdownMenu(expanded = transportExpanded, onDismissRequest = { transportExpanded = false }) {
                                Transport.values().forEach { t ->
                                    DropdownMenuItem(text = { Text(t.name) }, onClick = { transport = t; transportExpanded = false })
                                }
                            }
                        }
                        AnimatedVisibility(visible = transport in listOf(Transport.WS, Transport.H2, Transport.XHTTP, Transport.GRPC, Transport.HTTPUPGRADE)) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text(if (transport == Transport.GRPC) "Service Name" else "Path") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = protocol !in noSecurityProtos) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExposedDropdownMenuBox(expanded = securityExpanded, onExpandedChange = { securityExpanded = it }) {
                            OutlinedTextField(
                                value = security.name, onValueChange = {}, readOnly = true,
                                label = { Text("Security") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(securityExpanded) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(),
                            )
                            ExposedDropdownMenu(expanded = securityExpanded, onDismissRequest = { securityExpanded = false }) {
                                Security.values().forEach { s ->
                                    DropdownMenuItem(text = { Text(s.name) }, onClick = { security = s; securityExpanded = false })
                                }
                            }
                        }
                        AnimatedVisibility(visible = security != Security.NONE) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(value = sni,         onValueChange = { sni         = it }, label = { Text("SNI") },         modifier = Modifier.fillMaxWidth(), singleLine = true)
                                OutlinedTextField(value = fingerprint, onValueChange = { fingerprint = it }, label = { Text("Fingerprint") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                
                                if (security == Security.TLS) {
                                    OutlinedTextField(
                                        value = echConfig, 
                                        onValueChange = { echConfig = it }, 
                                        label = { Text("ECH Config (Optional)") }, 
                                        supportingText = { Text("Base64 string for Encrypted Client Hello") },
                                        modifier = Modifier.fillMaxWidth(), 
                                        singleLine = true
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(visible = security == Security.REALITY) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(value = publicKey, onValueChange = { publicKey = it }, label = { Text("Public Key (pbk)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                OutlinedTextField(value = shortId,   onValueChange = { shortId   = it }, label = { Text("Short ID (sid)") },  modifier = Modifier.fillMaxWidth(), singleLine = true)
                            }
                        }
                        
                        AnimatedVisibility(visible = security == Security.TLS || security == Security.XTLS) {
                            OutlinedTextField(
                                value = pinnedCert,
                                onValueChange = { pinnedCert = it },
                                label = { Text("Pinned Certificate SHA256") },
                                supportingText = { Text("Optional: For self-signed servers. Enter 64-char hex hash.") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = protocol == Protocol.VMESS) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExposedDropdownMenuBox(expanded = vmessCipherExpanded, onExpandedChange = { vmessCipherExpanded = it }) {
                            OutlinedTextField(
                                value = vmessSecurity, onValueChange = {}, readOnly = true,
                                label = { Text("VMess Cipher") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(vmessCipherExpanded) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(),
                            )
                            ExposedDropdownMenu(expanded = vmessCipherExpanded, onDismissRequest = { vmessCipherExpanded = false }) {
                                listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero").forEach { c ->
                                    DropdownMenuItem(text = { Text(c) }, onClick = { vmessSecurity = c; vmessCipherExpanded = false })
                                }
                            }
                        }
                        OutlinedTextField(
                            value = vmessExperiments,
                            onValueChange = { vmessExperiments = it },
                            label = { Text("VMess Experiments") },
                            placeholder = { Text("e.g. AuthenticatedLength|NoTerminationSignal") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                }

                HorizontalDivider()
                ProfileToggleRow(
                    title = "Multiplexing (mux)",
                    subtitle = "Reuse one connection for many streams. Ignored for protocols that don't support it.",
                    checked = muxEnabled,
                    onChange = { muxEnabled = it },
                )
                ProfileToggleRow(
                    title = "TLS fragment (anti-DPI)",
                    subtitle = "Split the TLS handshake to bypass DPI. Configure sizes in Routing & Privacy.",
                    checked = fragmentEnabled,
                    onChange = { fragmentEnabled = it },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave((initial ?: VpnProfile()).copy(
                        name            = name.ifBlank { "Unnamed" },
                        protocol        = protocol,
                        address         = address.trim(),
                        port            = port.toIntOrNull() ?: 443,
                        uuid            = uuid.trim(),
                        transport       = transport,
                        path            = path.ifBlank { "/" },
                        host            = host.trim(),
                        security        = security,
                        sni             = sni.trim(),
                        fingerprint     = fingerprint.trim(),
                        publicKey       = publicKey.trim(),
                        shortId         = shortId.trim(),
                        pinnedPeerCertSha256 = pinnedCert.trim(),
                        vlessEncryption = vlessEncryption.trim(),
                        vmessSecurity   = vmessSecurity,
                        vmessExperiments = vmessExperiments.trim(),
                        ssMethod        = ssMethod.trim(),
                        ssPassword      = ssPassword.trim(),
                        ssUot           = ssUot,
                        ssUotVersion    = ssUotVersion,
                        shadowTlsPassword = shadowTlsPassword.trim(),
                        shadowTlsVersion = shadowTlsVersion,
                        hystPassword    = hystPwd.trim(),
                        hystObfs        = hystObfs.trim(),
                        hystObfsPassword = hystObfsPwd.trim(),
                        wgPrivateKey    = wgPrivKey.trim(),
                        wgPeerPublicKey = wgPubKey.trim(),
                        wgPreSharedKey  = wgPsk.trim(),
                        wgEndpoint      = wgEndpoint.trim(),
                        wgDns           = wgDns.trim(),
                        wgMtu           = wgMtu.toIntOrNull() ?: 1280,
                        wgReserved      = wgReserved.trim(),
                        masqueTunnelIp  = masqueTunnelIp.trim(),
                        muxEnabled      = muxEnabled,
                        fragmentEnabled = fragmentEnabled,
                        echConfig       = echConfig.trim(),
                    ))
                },
                enabled = address.isNotBlank(),
            ) { Text(if (isEdit) "Save" else "Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ProfileToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide" else "Show",
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    )
}

private enum class ProfileSortMode(val label: String) {
    DEFAULT("Default order"),
    NAME("Name (A–Z)"),
    LATENCY("Latency (fastest)"),
}

private fun relativeTime(epochMs: Long): String {
    val diff = System.currentTimeMillis() - epochMs
    return when {
        diff < 60_000      -> "just now"
        diff < 3_600_000   -> "${diff / 60_000}m ago"
        diff < 86_400_000  -> "${diff / 3_600_000}h ago"
        else               -> "${diff / 86_400_000}d ago"
    }
}
