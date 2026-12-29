package com.openring.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openring.skills.InstalledSkillStore
import com.openring.skills.SkillAllowedSourcesStore
import com.openring.skills.SkillEnabledStore
import com.openring.skills.SkillInstall
import com.openring.skills.SkillTemplateCatalog
import com.openring.settings.HttpRequestHostsStore
import com.openring.R
import com.openring.settings.AiPromptStore
import com.openring.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allowedStore = remember { SkillAllowedSourcesStore(context) }
    var allowedUrls by remember { mutableStateOf(allowedStore.getAllowedUrls()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var newUrl by remember { mutableStateOf("") }

    val httpHostsStore = remember { HttpRequestHostsStore(context) }
    var httpAllowedHosts by remember { mutableStateOf(httpHostsStore.getAllowedHosts()) }
    var showAddHttpHostDialog by remember { mutableStateOf(false) }
    var newHttpHost by remember { mutableStateOf("") }

    val installedStore = remember { InstalledSkillStore(context) }
    val enabledStore = remember { SkillEnabledStore(context) }
    val aiPromptStore = remember { AiPromptStore(context) }
    var allowAiCreateSkill by remember { mutableStateOf(aiPromptStore.getAllowAiToCreateSkill()) }
    var installedIds by remember { mutableStateOf(installedStore.getInstalledIds()) }
    var enabledIds by remember { mutableStateOf(enabledStore.getEnabledIds().toSet()) }

    var statusLine by remember { mutableStateOf<String?>(null) }
    var showUrlInstallDialog by remember { mutableStateOf(false) }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var urlToInstall by remember { mutableStateOf("") }
    val templateCatalog = remember { SkillTemplateCatalog.templates }

    fun refreshSkillLists() {
        installedIds = installedStore.getInstalledIds()
        enabledIds = enabledStore.getEnabledIds().toSet()
    }

    fun loadSkillInstructionSummary(skillId: String): String? {
        val file = File(context.filesDir, "skills/$skillId/SKILL.md")
        if (!file.isFile) return null
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val normalized = raw.replace("\r\n", "\n")
        val body = if (normalized.startsWith("---\n")) {
            val end = normalized.indexOf("\n---\n", startIndex = 4)
            if (end >= 0) normalized.substring(end + 5) else normalized
        } else normalized
        val oneLine = body
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("-") }
            ?: body.trim().lines().firstOrNull { it.isNotBlank() }
        return oneLine?.let { if (it.length > 120) it.take(120) + "..." else it }
    }

    fun installHint(skillId: String): String {
        val hasSkillMd = File(context.filesDir, "skills/$skillId/SKILL.md").isFile
        return if (hasSkillMd) "Installed: $skillId" else "Installed: $skillId (add SKILL.md so the model knows when to use it)"
    }

    fun uninstallSkill(skillId: String) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                enabledStore.setEnabled(skillId, false)
                installedStore.getSkillDir(context, skillId)?.deleteRecursively()
                installedStore.removeInstalled(skillId)
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    statusLine = "Removed: $skillId"
                    refreshSkillLists()
                }
            }.onFailure { e ->
                withContext(Dispatchers.Main) {
                    statusLine = "Remove failed: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshSkillLists()
    }

    val pickZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val result = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    SkillInstall.installFromZipInputStream(context, stream)
                } ?: SkillInstall.Result.Err("READ_FAILED", "Cannot open file")
            } catch (e: Exception) {
                SkillInstall.Result.Err("READ_FAILED", e.message ?: e.javaClass.simpleName)
            }
            withContext(Dispatchers.Main) {
                when (result) {
                    is SkillInstall.Result.Ok -> {
                        statusLine = installHint(result.skillId)
                        refreshSkillLists()
                    }
                    is SkillInstall.Result.Err ->
                        statusLine = "Error [${result.code}] ${result.message}"
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Skills") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            Surface(shadowElevation = Spacing.xs) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        FilledTonalButton(
                            onClick = { pickZipLauncher.launch("application/zip") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Import ZIP")
                        }
                        OutlinedButton(
                            onClick = { showUrlInstallDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Install from URL")
                        }
                    }
                    statusLine?.let { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                    ) {
                        Text(
                            "Skills Management",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "Manage allowed sources, official templates, and installed skills.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.92f)
                        )
                        Text(
                            "Installed ${installedIds.size} · Enabled ${enabledIds.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.skills_allow_ai_create_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    stringResource(R.string.skills_allow_ai_create_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.92f)
                                )
                            }
                            Switch(
                                checked = allowAiCreateSkill,
                                onCheckedChange = {
                                    allowAiCreateSkill = it
                                    aiPromptStore.setAllowAiToCreateSkill(it)
                                }
                            )
                        }
                        Text(
                            stringResource(R.string.skills_allow_ai_create_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                        )
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Allowed Sources",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "Only allow installing from allowlisted URL prefixes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = { showAddDialog = true }) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.padding(end = Spacing.xs)
                            )
                            Text("Add")
                        }
                    }
                }
            }
            items(allowedUrls) { url ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(url, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        IconButton(
                            onClick = {
                                allowedStore.removeAllowedUrl(url)
                                allowedUrls = allowedStore.getAllowedUrls()
                            }
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove")
                        }
                    }
                }
            }
            item {
                if (allowedUrls.isEmpty()) {
                    Text(
                        "No allowed sources added yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.md)
                    )
                }
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "HTTP Request Allowlist",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "The global http_request tool can only connect to hosts listed here (HTTPS). Use an exact hostname or *.example.com.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = { showAddHttpHostDialog = true }) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.padding(end = Spacing.xs)
                            )
                            Text("Add")
                        }
                    }
                }
            }
            items(httpAllowedHosts) { host ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(host, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        IconButton(
                            onClick = {
                                httpHostsStore.removeAllowedHost(host)
                                httpAllowedHosts = httpHostsStore.getAllowedHosts()
                            }
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove")
                        }
                    }
                }
            }
            item {
                if (httpAllowedHosts.isEmpty()) {
                    Text(
                        "No HTTP hosts added yet; http_request will return HTTP_HOSTS_NOT_CONFIGURED.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.md)
                    )
                }
            }
            item {
                Text(
                    "Official Skill Templates",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.md)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Downloaded on demand; not preloaded locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { showTemplateDialog = true }) {
                        Text("Browse templates")
                    }
                }
            }
            item {
                Text(
                    "Installed Skills (${installedIds.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.md)
                )
                if (installedIds.isEmpty()) {
                    Text(
                        "No skills installed yet. Install one from templates, a ZIP file, or a URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.md)
                    )
                }
            }

            if (installedIds.isNotEmpty()) {
                items(installedIds) { skillId ->
                    val displayName = when (skillId.lowercase()) {
                        "threads" -> "Threads"
                        else -> skillId
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.md),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = Spacing.sm)
                                ) {
                                    Text(displayName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        skillId,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            val summary = loadSkillInstructionSummary(skillId)
                            Text(
                                if (summary != null) "Description: $summary" else "No SKILL.md provided (recommended)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val next = !enabledIds.contains(skillId)
                                        enabledStore.setEnabled(skillId, next)
                                        enabledIds = enabledStore.getEnabledIds().toSet()
                                    }
                                ) {
                                    Text(if (enabledIds.contains(skillId)) "Disable" else "Enable")
                                }
                                TextButton(onClick = { uninstallSkill(skillId) }) {
                                    Text("Remove")
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Spacing.xl)) }
        }
        if (showAddDialog) {
            AlertDialog(
                onDismissRequest = { showAddDialog = false; newUrl = "" },
                title = { Text("Add allowed source") },
                text = {
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = { Text("URL (https://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (newUrl.isNotBlank()) {
                                allowedStore.addAllowedUrl(newUrl.trim())
                                allowedUrls = allowedStore.getAllowedUrls()
                                newUrl = ""
                                showAddDialog = false
                            }
                        }
                    ) { Text("Add") }
                },
                dismissButton = {
                    TextButton(onClick = { showAddDialog = false; newUrl = "" }) { Text("Cancel") }
                }
            )
        }
        if (showAddHttpHostDialog) {
            AlertDialog(
                onDismissRequest = { showAddHttpHostDialog = false; newHttpHost = "" },
                title = { Text("Add HTTP host") },
                text = {
                    Column {
                        Text(
                            "For example: api.example.com or *.example.com. HTTPS requests only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        OutlinedTextField(
                            value = newHttpHost,
                            onValueChange = { newHttpHost = it },
                            label = { Text("Hostname") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (newHttpHost.isNotBlank()) {
                                httpHostsStore.addAllowedHost(newHttpHost.trim())
                                httpAllowedHosts = httpHostsStore.getAllowedHosts()
                                newHttpHost = ""
                                showAddHttpHostDialog = false
                            }
                        }
                    ) { Text("Add") }
                },
                dismissButton = {
                    TextButton(onClick = { showAddHttpHostDialog = false; newHttpHost = "" }) { Text("Cancel") }
                }
            )
        }
        if (showUrlInstallDialog) {
            AlertDialog(
                onDismissRequest = { showUrlInstallDialog = false; urlToInstall = "" },
                title = { Text("Install from URL") },
                text = {
                    Column {
                        Text(
                            "Paste an HTTPS link to a .zip file (e.g. a GitHub Releases asset URL). The URL must start with one of your allowed source prefixes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        OutlinedTextField(
                            value = urlToInstall,
                            onValueChange = { urlToInstall = it },
                            label = { Text("ZIP URL") },
                            singleLine = false,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val u = urlToInstall.trim()
                            if (u.isNotBlank()) {
                                scope.launch(Dispatchers.IO) {
                                    val result = SkillInstall.installFromUrl(context, u, allowedStore)
                                    withContext(Dispatchers.Main) {
                                        showUrlInstallDialog = false
                                        urlToInstall = ""
                                        when (result) {
                                            is SkillInstall.Result.Ok -> {
                                                statusLine = installHint(result.skillId)
                                                refreshSkillLists()
                                            }
                                            is SkillInstall.Result.Err ->
                                                statusLine = "Error [${result.code}] ${result.message}"
                                        }
                                    }
                                }
                            }
                        }
                    ) { Text("Install") }
                },
                dismissButton = {
                    TextButton(onClick = { showUrlInstallDialog = false; urlToInstall = "" }) {
                        Text("Cancel")
                    }
                }
            )
        }
        if (showTemplateDialog) {
            AlertDialog(
                onDismissRequest = { showTemplateDialog = false },
                title = { Text("Official Skill Templates") },
                text = {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        items(templateCatalog) { template ->
                            val installed = installedIds.contains(template.id)
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(Spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = Spacing.sm)
                                    ) {
                                        Text(template.title, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            template.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            template.id,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                when (val result = SkillTemplateCatalog.installTemplate(context, template)) {
                                                    is SkillInstall.Result.Ok -> {
                                                        statusLine = installHint(result.skillId)
                                                        refreshSkillLists()
                                                    }
                                                    is SkillInstall.Result.Err -> {
                                                        statusLine = "Error [${result.code}] ${result.message}"
                                                    }
                                                }
                                            }
                                        }
                                    ) {
                                        Text(if (installed) "Reinstall" else "Install")
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showTemplateDialog = false }) { Text("Close") }
                }
            )
        }
        }
    }
}
