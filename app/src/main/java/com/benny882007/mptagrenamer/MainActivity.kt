package com.benny882007.mptagrenamer

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.benny882007.mptagrenamer.core.storage.Mp3Document
import com.benny882007.mptagrenamer.core.storage.Mp3DocumentFilter
import com.benny882007.mptagrenamer.core.storage.SafDocumentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SAF_SELECTION_PREFERENCES = "saf_selection"
private const val FILE_PREVIEW_LIMIT = 50

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val contentResolver = context.contentResolver
    val selectionStore = remember {
        SafSelectionStore(
            context.getSharedPreferences(SAF_SELECTION_PREFERENCES, Context.MODE_PRIVATE)
        )
    }
    val scope = rememberCoroutineScope()

    var selectedFiles by remember { mutableStateOf(selectionStore.loadSelectedFileUris()) }
    var selectedTree by remember { mutableStateOf(selectionStore.loadTreeUri()) }
    var treeDocuments by remember { mutableStateOf(emptyList<Mp3Document>()) }
    var treeDocumentCount by remember { mutableStateOf(0) }
    var isScanning by remember { mutableStateOf(false) }
    var scanCancelled by remember { mutableStateOf(false) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var hasScanned by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var scanError by remember { mutableStateOf<String?>(null) }

    val filesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { pickedUris ->
        if (pickedUris.isNotEmpty()) {
            scope.launch {
                val acceptedUris = withContext(Dispatchers.IO) {
                    pickedUris.distinct().mapNotNull { uri ->
                        try {
                            val displayName = queryDisplayName(contentResolver, uri)
                            val mimeType = contentResolver.getType(uri)
                            if (
                                Mp3DocumentFilter.accepts(displayName, mimeType) &&
                                takePersistableReadPermission(contentResolver, uri)
                            ) {
                                uri
                            } else {
                                null
                            }
                        } catch (_: SecurityException) {
                            null
                        } catch (_: Exception) {
                            null
                        }
                    }
                }

                val previousUris = selectedFiles + listOfNotNull(selectedTree)
                val retainedUris = (acceptedUris + listOfNotNull(selectedTree)).toSet()
                releaseUnusedReadPermissions(contentResolver, previousUris, retainedUris)

                selectedFiles = acceptedUris
                selectionStore.saveSelectedFileUris(acceptedUris)
                statusMessage = when {
                    acceptedUris.isEmpty() -> context.getString(R.string.no_mp3_files_selected)
                    acceptedUris.size < pickedUris.size -> context.getString(
                        R.string.selection_partial,
                        acceptedUris.size,
                        pickedUris.size
                    )
                    else -> context.getString(R.string.selection_saved, acceptedUris.size)
                }
            }
        }
    }

    val treePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val permissionSaved = withContext(Dispatchers.IO) {
                    takePersistableReadPermission(contentResolver, uri)
                }
                if (permissionSaved) {
                    val previousUris = selectedFiles + listOfNotNull(selectedTree)
                    val retainedUris = (selectedFiles + uri).toSet()
                    releaseUnusedReadPermissions(contentResolver, previousUris, retainedUris)

                    selectedTree = uri
                    selectionStore.saveTreeUri(uri)
                    treeDocuments = emptyList()
                    treeDocumentCount = 0
                    hasScanned = false
                    scanCancelled = false
                    scanError = null
                    statusMessage = context.getString(R.string.folder_selection_saved)
                } else {
                    statusMessage = context.getString(R.string.persist_permission_failed)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.screen_title)) })
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.screen_description),
                style = MaterialTheme.typography.bodyLarge
            )

            Button(onClick = { filesPicker.launch(arrayOf("*/*")) }) {
                Text(stringResource(R.string.choose_mp3_files))
            }
            Text(stringResource(R.string.selected_files_count, selectedFiles.size))

            Button(enabled = !isScanning, onClick = { treePicker.launch(null) }) {
                Text(stringResource(R.string.choose_folder))
            }
            Text(
                stringResource(
                    if (selectedTree == null) R.string.no_folder_selected else R.string.folder_selected
                )
            )

            Button(
                enabled = selectedTree != null && !isScanning,
                onClick = {
                    val treeUri = selectedTree ?: return@Button
                    scanJob = scope.launch {
                        isScanning = true
                        hasScanned = true
                        scanCancelled = false
                        treeDocuments = emptyList()
                        treeDocumentCount = 0
                        scanError = null
                        try {
                            val documents = SafDocumentRepository(contentResolver).listMp3(treeUri)
                            treeDocumentCount = documents.size
                            treeDocuments = documents.take(FILE_PREVIEW_LIMIT)
                        } catch (cancelled: CancellationException) {
                            scanCancelled = true
                            statusMessage = context.getString(R.string.scan_cancelled)
                            throw cancelled
                        } catch (error: Exception) {
                            scanError = error.message ?: context.getString(R.string.unknown_scan_error)
                            treeDocuments = emptyList()
                            treeDocumentCount = 0
                        } finally {
                            isScanning = false
                            scanJob = null
                        }
                    }
                }
            ) {
                Text(
                    stringResource(
                        if (isScanning) R.string.scanning else R.string.scan_folder
                    )
                )
            }

            if (isScanning) {
                CircularProgressIndicator()
                TextButton(onClick = { scanJob?.cancel() }) {
                    Text(stringResource(R.string.cancel_scan))
                }
            }
            scanError?.let { error ->
                Text(
                    text = stringResource(R.string.folder_scan_error, error),
                    color = MaterialTheme.colorScheme.error
                )
            }
            statusMessage?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (hasScanned && !isScanning && !scanCancelled && scanError == null && treeDocumentCount == 0) {
                Text(stringResource(R.string.no_mp3_in_folder))
            }
            if (treeDocuments.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.tree_files_count, treeDocumentCount),
                    style = MaterialTheme.typography.titleMedium
                )
                treeDocuments.forEach { document ->
                    Text(document.displayName, style = MaterialTheme.typography.bodyMedium)
                }
                if (treeDocumentCount > FILE_PREVIEW_LIMIT) {
                    Text(stringResource(R.string.preview_limit, FILE_PREVIEW_LIMIT))
                }
            }
        }
    }
}

private fun queryDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
    val cursor = contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    ) ?: return uri.lastPathSegment

    return cursor.use {
        val nameColumn = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameColumn >= 0 && it.moveToFirst()) {
            it.getString(nameColumn)
        } else {
            uri.lastPathSegment
        }
    }
}

private fun takePersistableReadPermission(contentResolver: ContentResolver, uri: Uri): Boolean {
    if (
        contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
    ) {
        return true
    }

    return try {
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        true
    } catch (_: SecurityException) {
        false
    }
}

private fun releaseUnusedReadPermissions(
    contentResolver: ContentResolver,
    previousUris: List<Uri>,
    retainedUris: Set<Uri>
) {
    previousUris.distinct().filterNot { it in retainedUris }.forEach { uri ->
        try {
            contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // The grant may already have been revoked by the provider or the user.
        }
    }
}
