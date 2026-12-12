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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.benny882007.mptagrenamer.core.domain.MetadataField
import com.benny882007.mptagrenamer.core.domain.MetadataFieldState
import com.benny882007.mptagrenamer.core.metadata.LegacyCharsetCatalog
import com.benny882007.mptagrenamer.core.metadata.Id3v2ScanOutcome
import com.benny882007.mptagrenamer.core.metadata.MetadataReadResult
import com.benny882007.mptagrenamer.core.storage.Mp3Document
import com.benny882007.mptagrenamer.core.storage.Mp3DocumentFilter
import com.benny882007.mptagrenamer.core.storage.SafDocumentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SAF_SELECTION_PREFERENCES = "saf_selection"
private const val FILE_PREVIEW_LIMIT = 50
private const val DEFAULT_FILENAME_TEMPLATE = "{artist} - {title}[ ({album})]"

private data class FileMetadataResult(
    val uri: Uri,
    val displayName: String,
    val charsetNameUsed: String?,
    val result: SafMetadataReadResult
)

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
    val charsetSettingsStore = remember {
        LegacyCharsetSettingsStore(
            context.getSharedPreferences("legacy_charset_settings", Context.MODE_PRIVATE)
        )
    }
    val charsetChoices = remember { LegacyCharsetCatalog.preferred().map { it.name() } }
    val scope = rememberCoroutineScope()

    var selectedFiles by remember { mutableStateOf(selectionStore.loadSelectedFileUris()) }
    var profileCharsetName by remember {
        mutableStateOf(charsetSettingsStore.loadProfileDefaultCharsetName())
    }
    var fileCharsetOverrides by remember {
        mutableStateOf(
            selectionStore.loadSelectedFileUris().mapNotNull { uri ->
                charsetSettingsStore.loadFileOverride(uri)?.let { uri.toString() to it }
            }.toMap()
        )
    }
    var selectedTree by remember { mutableStateOf(selectionStore.loadTreeUri()) }
    var treeDocuments by remember { mutableStateOf(emptyList<Mp3Document>()) }
    var treeDocumentCount by remember { mutableStateOf(0) }
    var isScanning by remember { mutableStateOf(false) }
    var scanCancelled by remember { mutableStateOf(false) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var hasScanned by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var isReading by remember { mutableStateOf(false) }
    var readJob by remember { mutableStateOf<Job?>(null) }
    var readProgress by remember { mutableStateOf(0) }
    var readTotal by remember { mutableStateOf(0) }
    var readResultCount by remember { mutableStateOf(0) }
    var isReadingFolder by remember { mutableStateOf(false) }
    var readError by remember { mutableStateOf<String?>(null) }
    var readResults by remember { mutableStateOf(emptyList<FileMetadataResult>()) }
    var filenameTemplateText by remember { mutableStateOf(DEFAULT_FILENAME_TEMPLATE) }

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
                fileCharsetOverrides = acceptedUris.mapNotNull { uri ->
                    charsetSettingsStore.loadFileOverride(uri)?.let { uri.toString() to it }
                }.toMap()
                readResults = emptyList()
                readResultCount = 0
                readError = null
                readProgress = 0
                readTotal = 0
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
                    readResults = emptyList()
                    readResultCount = 0
                    readError = null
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

            CharsetSelector(
                label = stringResource(R.string.profile_charset_label),
                selectedName = profileCharsetName,
                nullOptionLabel = stringResource(R.string.charset_format_default),
                choices = charsetChoices,
                onSelected = { name ->
                    charsetSettingsStore.saveProfileDefaultCharsetName(name)
                    profileCharsetName = name
                    statusMessage = context.getString(R.string.charset_profile_saved)
                }
            )

            Button(enabled = !isReading && !isScanning, onClick = { filesPicker.launch(arrayOf("*/*")) }) {
                Text(stringResource(R.string.choose_mp3_files))
            }
            Text(stringResource(R.string.selected_files_count, selectedFiles.size))

            Button(
                enabled = selectedFiles.isNotEmpty() && !isReading && !isScanning,
                onClick = {
                    val filesToRead = selectedFiles.toList()
                    val overridesForRead = fileCharsetOverrides.toMap()
                    val profileCharsetForRead = profileCharsetName
                    readTotal = filesToRead.size
                    readProgress = 0
                    readResultCount = 0
                    readError = null
                    readResults = emptyList()
                    readJob = scope.launch {
                        isReading = true
                        isReadingFolder = false
                        try {
                            val service = SafMetadataReadService(contentResolver)
                            filesToRead.forEachIndexed { index, uri ->
                                currentCoroutineContext().ensureActive()
                                val fileResult = withContext(Dispatchers.IO) {
                                    val name = try {
                                        queryDisplayName(contentResolver, uri)
                                    } catch (_: Exception) {
                                        null
                                    } ?: uri.lastPathSegment ?: uri.toString()
                                    val charsetName = overridesForRead[uri.toString()] ?: profileCharsetForRead
                                    val charset = charsetName?.let(LegacyCharsetCatalog::resolve)
                                    FileMetadataResult(
                                        uri = uri,
                                        displayName = name,
                                        charsetNameUsed = charsetName,
                                        result = service.read(uri, charset)
                                    )
                                }
                                readResultCount = index + 1
                                if (readResults.size < FILE_PREVIEW_LIMIT) {
                                    readResults = readResults + fileResult
                                }
                                readProgress = index + 1
                            }
                            statusMessage = context.getString(
                                R.string.metadata_read_complete,
                                readProgress,
                                readTotal
                            )
                        } catch (cancelled: CancellationException) {
                            statusMessage = context.getString(
                                R.string.metadata_read_cancelled,
                                readProgress,
                                readTotal
                            )
                            throw cancelled
                        } finally {
                            isReading = false
                            isReadingFolder = false
                            readJob = null
                        }
                    }
                }
            ) {
                Text(stringResource(R.string.read_selected_files))
            }

            Button(enabled = !isScanning && !isReading, onClick = { treePicker.launch(null) }) {
                Text(stringResource(R.string.choose_folder))
            }
            Text(
                stringResource(
                    if (selectedTree == null) R.string.no_folder_selected else R.string.folder_selected
                )
            )

            Button(
                enabled = selectedTree != null && !isScanning && !isReading,
                onClick = {
                    val treeUri = selectedTree ?: return@Button
                    val overridesForRead = fileCharsetOverrides.toMap()
                    val profileCharsetForRead = profileCharsetName
                    readProgress = 0
                    readTotal = 0
                    readResultCount = 0
                    readResults = emptyList()
                    readError = null
                    readJob = scope.launch {
                        isReading = true
                        isReadingFolder = true
                        try {
                            val repository = SafDocumentRepository(contentResolver)
                            val fileReader = SafMetadataReadService(contentResolver)
                            val treeReader = SafTreeMetadataReadService(
                                forEachMp3 = { uri, onMp3 -> repository.forEachMp3(uri, onMp3) },
                                readDocument = fileReader::read
                            )
                            val processed = treeReader.read(
                                treeUri = treeUri,
                                charsetNameFor = { uri ->
                                    overridesForRead[uri.toString()] ?: profileCharsetForRead
                                },
                                charsetResolver = LegacyCharsetCatalog::resolve
                            ) { item ->
                                val fileResult = FileMetadataResult(
                                    uri = item.document.uri,
                                    displayName = item.document.displayName,
                                    charsetNameUsed = item.charsetNameUsed,
                                    result = item.result
                                )
                                withContext(Dispatchers.Main.immediate) {
                                    readResultCount += 1
                                    readProgress = readResultCount
                                    if (readResults.size < FILE_PREVIEW_LIMIT) {
                                        readResults = readResults + fileResult
                                    }
                                }
                            }
                            statusMessage = context.getString(
                                R.string.folder_metadata_read_complete,
                                processed
                            )
                        } catch (cancelled: CancellationException) {
                            statusMessage = context.getString(
                                R.string.folder_metadata_read_cancelled,
                                readProgress
                            )
                            throw cancelled
                        } catch (error: Exception) {
                            readError = context.getString(
                                R.string.folder_metadata_read_error,
                                readProgress,
                                error.message ?: context.getString(R.string.unknown_scan_error)
                            )
                        } finally {
                            isReading = false
                            isReadingFolder = false
                            readJob = null
                        }
                    }
                }
            ) {
                Text(stringResource(R.string.read_folder_files))
            }

            Button(
                enabled = selectedTree != null && !isScanning && !isReading,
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
                            var documentCount = 0
                            val preview = ArrayList<Mp3Document>(FILE_PREVIEW_LIMIT)
                            SafDocumentRepository(contentResolver).forEachMp3(treeUri) { document ->
                                documentCount += 1
                                if (preview.size < FILE_PREVIEW_LIMIT) {
                                    preview += document
                                }
                            }
                            treeDocumentCount = documentCount
                            treeDocuments = preview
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
            if (isReading) {
                Text(
                    if (isReadingFolder) {
                        stringResource(R.string.reading_folder_progress, readProgress)
                    } else {
                        stringResource(R.string.reading_progress, readProgress, readTotal)
                    }
                )
                CircularProgressIndicator()
                TextButton(onClick = { readJob?.cancel() }) {
                    Text(stringResource(R.string.cancel_reading))
                }
            }
            scanError?.let { error ->
                Text(
                    text = stringResource(R.string.folder_scan_error, error),
                    color = MaterialTheme.colorScheme.error
                )
            }
            readError?.let { error ->
                Text(text = error, color = MaterialTheme.colorScheme.error)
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
            if (readResultCount > 0) {
                Text(
                    text = stringResource(R.string.metadata_results_count, readResultCount),
                    style = MaterialTheme.typography.titleMedium
                )
                FilenameTemplatePreview(
                    items = readResults.take(FILE_PREVIEW_LIMIT).map { item ->
                        FilenamePreviewInput(item.displayName, item.result.metadata)
                    },
                    template = filenameTemplateText,
                    onTemplateChange = { filenameTemplateText = it }
                )
                readResults.take(FILE_PREVIEW_LIMIT).forEach { fileResult ->
                    Surface(tonalElevation = 1.dp) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(fileResult.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(
                                    R.string.charset_used,
                                    fileResult.charsetNameUsed ?: context.getString(R.string.charset_format_default)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            CharsetSelector(
                                label = stringResource(R.string.file_charset_label),
                                selectedName = fileCharsetOverrides[fileResult.uri.toString()],
                                nullOptionLabel = context.getString(
                                    R.string.charset_inherit_profile,
                                    profileCharsetName ?: context.getString(R.string.charset_format_default)
                                ),
                                choices = charsetChoices,
                                onSelected = { name ->
                                    charsetSettingsStore.saveFileOverride(fileResult.uri, name)
                                    fileCharsetOverrides = if (name == null) {
                                        fileCharsetOverrides - fileResult.uri.toString()
                                    } else {
                                        fileCharsetOverrides + (fileResult.uri.toString() to name)
                                    }
                                    statusMessage = context.getString(
                                        R.string.charset_file_saved,
                                        fileResult.displayName
                                    )
                                }
                            )
                            when (val raw = fileResult.result.raw) {
                                is MetadataReadResult.Failure -> Text(
                                    stringResource(R.string.metadata_read_failure, raw.reason.name),
                                    color = MaterialTheme.colorScheme.error
                                )
                                MetadataReadResult.UnsupportedFile -> Text(
                                    stringResource(R.string.metadata_unsupported_file),
                                    color = MaterialTheme.colorScheme.error
                                )
                                is MetadataReadResult.Success -> {
                                    when (val apeV2 = raw.apeV2) {
                                        is com.benny882007.mptagrenamer.core.metadata.ApeV2ScanOutcome.Malformed -> Text(
                                            stringResource(R.string.metadata_apev2_malformed, apeV2.reason),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        is com.benny882007.mptagrenamer.core.metadata.ApeV2ScanOutcome.Unsupported -> Text(
                                            stringResource(R.string.metadata_apev2_unsupported, apeV2.reason),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        else -> Unit
                                    }
                                    when (val id3v2 = raw.id3v2) {
                                        is Id3v2ScanOutcome.Unsupported -> Text(
                                            stringResource(R.string.metadata_id3v2_not_read, id3v2.reason),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        is Id3v2ScanOutcome.Rejected -> Text(
                                            stringResource(R.string.metadata_id3v2_rejected, id3v2.reason),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        else -> Unit
                                    }
                                    val metadata = fileResult.result.metadata
                                    if (metadata != null) {
                                        MetadataFieldText(stringResource(R.string.metadata_title), metadata.title)
                                        MetadataFieldText(stringResource(R.string.metadata_artist), metadata.artist)
                                        MetadataFieldText(stringResource(R.string.metadata_album), metadata.album)
                                        MetadataFieldText(stringResource(R.string.metadata_album_artist), metadata.albumArtist)
                                        MetadataFieldText(stringResource(R.string.metadata_track), metadata.track)
                                        MetadataFieldText(stringResource(R.string.metadata_disc), metadata.disc)
                                        MetadataFieldText(stringResource(R.string.metadata_year), metadata.year)
                                        MetadataFieldText(stringResource(R.string.metadata_genre), metadata.genre)
                                        MetadataFieldText(stringResource(R.string.metadata_composer), metadata.composer)
                                    }
                                }
                            }
                        }
                    }
                }
                if (readResultCount > FILE_PREVIEW_LIMIT) {
                    Text(stringResource(R.string.preview_limit, FILE_PREVIEW_LIMIT))
                }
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

@Composable
private fun CharsetSelector(
    label: String,
    selectedName: String?,
    nullOptionLabel: String,
    choices: List<String>,
    onSelected: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { expanded = true }) {
            Text("$label: ${selectedName ?: nullOptionLabel}")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(nullOptionLabel) },
                onClick = {
                    expanded = false
                    onSelected(null)
                }
            )
            choices.forEach { charsetName ->
                DropdownMenuItem(
                    text = { Text(charsetName) },
                    onClick = {
                        expanded = false
                        onSelected(charsetName)
                    }
                )
            }
        }
    }
}

@Composable
private fun MetadataFieldText(label: String, field: MetadataField) {
    val context = LocalContext.current
    Text(
        context.getString(
            R.string.metadata_field_value,
            label,
            formatMetadataState(context, field.selected)
        )
    )
    if (field.alternatives.isNotEmpty()) {
        val alternatives = field.alternatives.joinToString("; ") { state ->
            val source = metadataStateSource(state)?.let {
                context.getString(
                    R.string.metadata_source,
                    it.version.name,
                    it.frameId ?: "ID3v1",
                    it.byteOffset
                )
            }
            if (source == null) formatMetadataState(context, state)
            else "${formatMetadataState(context, state)} [${source}]"
        }
        Text(
            context.getString(R.string.metadata_alternatives, alternatives),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatMetadataState(context: Context, state: MetadataFieldState): String =
    when (state) {
        MetadataFieldState.Absent -> context.getString(R.string.metadata_absent)
        is MetadataFieldState.Empty -> context.getString(R.string.metadata_empty)
        is MetadataFieldState.Decoded -> state.values.joinToString(" / ")
        is MetadataFieldState.Invalid -> context.getString(R.string.metadata_invalid, state.reason)
        is MetadataFieldState.Unsupported -> context.getString(R.string.metadata_unsupported, state.reason)
        is MetadataFieldState.AmbiguousLegacy -> context.getString(
            R.string.metadata_ambiguous,
            state.charsetName,
            state.value
        )
    }

private fun metadataStateSource(state: MetadataFieldState) = when (state) {
    MetadataFieldState.Absent -> null
    is MetadataFieldState.Empty -> state.source
    is MetadataFieldState.Decoded -> state.source
    is MetadataFieldState.Invalid -> state.source
    is MetadataFieldState.Unsupported -> state.source
    is MetadataFieldState.AmbiguousLegacy -> state.source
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
