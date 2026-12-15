package dev.arnv.bluke

import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.arnv.bluke.sound.MouseSoundButton
import dev.arnv.bluke.sound.MouseSoundImportResult
import dev.arnv.bluke.sound.MouseSoundPack
import dev.arnv.bluke.sound.MouseSoundPackRepository
import dev.arnv.bluke.sound.MouseSoundPlayer
import dev.arnv.bluke.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MouseSoundsActivity : BlukeActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = MouseSoundPackRepository(applicationContext)

        setContent {
            val resourceContext = LocalContext.current
            MyApplicationTheme {
                var packs by remember { mutableStateOf(repository.listPacks()) }
                var selectedId by remember { mutableStateOf(repository.selectedPackId()) }
                var enabled by remember { mutableStateOf(repository.isEnabled()) }
                var importing by remember { mutableStateOf(false) }
                var pendingDeletion by remember { mutableStateOf<MouseSoundPack?>(null) }
                val previewPlayer = remember { MouseSoundPlayer(applicationContext) }
                val scope = rememberCoroutineScope()
                val snackbarHostState = remember { SnackbarHostState() }

                DisposableEffect(Unit) {
                    previewPlayer.reloadSelectedPack()
                    onDispose { previewPlayer.release() }
                }

                fun refreshPlayer() {
                    previewPlayer.reloadSelectedPack()
                }

                fun selectPack(pack: MouseSoundPack) {
                    repository.select(pack.id)
                    selectedId = pack.id
                    if (!enabled) {
                        enabled = true
                        repository.setEnabled(true)
                    }
                    refreshPlayer()
                }

                val importer = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument(),
                ) { uri: Uri? ->
                    if (uri != null) {
                        importing = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                contentResolver.openInputStream(uri)?.use(repository::importZip)
                                    ?: MouseSoundImportResult.Failure(
                                        resourceContext.getString(R.string.ui_could_not_read_the_selected_file)
                                    )
                            }
                            importing = false
                            when (result) {
                                is MouseSoundImportResult.Success -> {
                                    packs = repository.listPacks()
                                    selectedId = result.pack.id
                                    enabled = true
                                    refreshPlayer()
                                    snackbarHostState.showSnackbar(
                                        resourceContext.getString(R.string.ui_imported_and_selected_s, result.pack.name)
                                    )
                                }
                                is MouseSoundImportResult.Duplicate -> {
                                    snackbarHostState.showSnackbar(
                                        resourceContext.getString(R.string.ui_s_is_already_imported, result.pack.name)
                                    )
                                }
                                is MouseSoundImportResult.Failure -> {
                                    snackbarHostState.showSnackbar(result.message)
                                }
                            }
                        }
                    }
                }
                val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

                pendingDeletion?.let { pack ->
                    AlertDialog(
                        onDismissRequest = { pendingDeletion = null },
                        title = { Text(stringResource(R.string.ui_delete_s, pack.name)) },
                        text = { Text(stringResource(R.string.ui_this_removes_the_imported_pack_from_bluke_built_in_sounds_are_not_affect)) },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    pendingDeletion = null
                                    scope.launch {
                                        val deleted = withContext(Dispatchers.IO) {
                                            repository.deletePack(pack.id)
                                        }
                                        if (deleted) {
                                            packs = repository.listPacks()
                                            selectedId = repository.selectedPackId()
                                            refreshPlayer()
                                            snackbarHostState.showSnackbar(
                                                resourceContext.getString(R.string.ui_deleted_s, pack.name)
                                            )
                                        } else {
                                            snackbarHostState.showSnackbar(
                                                resourceContext.getString(R.string.ui_could_not_delete_s, pack.name)
                                            )
                                        }
                                    }
                                },
                            ) { Text(stringResource(R.string.ui_delete)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingDeletion = null }) { Text(stringResource(R.string.ui_cancel)) }
                        },
                    )
                }

                Scaffold(
                    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                    topBar = {
                        LargeTopAppBar(
                            title = { Text(stringResource(R.string.ui_mouse_sounds)) },
                            navigationIcon = {
                                IconButton(onClick = ::finish) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = resourceContext.getString(R.string.ui_back))
                                }
                            },
                            scrollBehavior = scrollBehavior,
                        )
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        ExtendedFloatingActionButton(
                            onClick = {
                                if (!importing) {
                                    importer.launch(arrayOf("application/zip", "application/octet-stream"))
                                }
                            },
                            icon = {
                                if (importing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                }
                            },
                            text = {
                                Text(
                                    if (importing) resourceContext.getString(R.string.ui_importing)
                                    else resourceContext.getString(R.string.ui_import_mouse_pack)
                                )
                            },
                        )
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(R.string.ui_mouse_sounds_description),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.Mouse,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 16.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.ui_mouse_sounds_enabled),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        stringResource(R.string.ui_mouse_sounds_enabled_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = enabled,
                                    onCheckedChange = { next ->
                                        enabled = next
                                        repository.setEnabled(next)
                                        if (next && selectedId == null && packs.isNotEmpty()) {
                                            selectPack(packs.first())
                                        } else {
                                            refreshPlayer()
                                        }
                                    },
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.ui_mouse_sound_packs),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        packs.forEachIndexed { index, pack ->
                            MouseSoundPackRow(
                                pack = pack,
                                selected = pack.id == selectedId && enabled,
                                first = index == 0,
                                last = index == packs.lastIndex,
                                onSelect = { selectPack(pack) },
                                onDelete = { pendingDeletion = pack },
                            )
                        }
                        if (packs.isEmpty()) {
                            Text(
                                stringResource(R.string.ui_no_mouse_sound_packs),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selectedId != null) {
                            Text(
                                stringResource(R.string.ui_mouse_sounds_preview),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        previewPlayer.playButton(MouseSoundButton.LEFT, true)
                                        previewPlayer.playButton(MouseSoundButton.LEFT, false)
                                    },
                                    enabled = enabled,
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.ui_mouse_left_click)) }
                                OutlinedButton(
                                    onClick = {
                                        previewPlayer.playButton(MouseSoundButton.RIGHT, true)
                                        previewPlayer.playButton(MouseSoundButton.RIGHT, false)
                                    },
                                    enabled = enabled,
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.ui_mouse_right_click)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { previewPlayer.playWheel(up = true) },
                                    enabled = enabled,
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.ui_mouse_wheel_up)) }
                                OutlinedButton(
                                    onClick = { previewPlayer.playWheel(up = false) },
                                    enabled = enabled,
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.ui_mouse_wheel_down)) }
                            }
                        }
                        Spacer(Modifier.height(96.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MouseSoundPackRow(
    pack: MouseSoundPack,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val resourceContext = LocalContext.current
    Surface(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            topStart = if (first) 28.dp else 4.dp,
            topEnd = if (first) 28.dp else 4.dp,
            bottomStart = if (last) 28.dp else 4.dp,
            bottomEnd = if (last) 28.dp else 4.dp,
        ),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = onSelect)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(pack.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    resourceContext.getString(R.string.ui_imported_mouse_pack),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = resourceContext.getString(R.string.ui_delete_named_item, pack.name),
                )
            }
        }
    }
}
