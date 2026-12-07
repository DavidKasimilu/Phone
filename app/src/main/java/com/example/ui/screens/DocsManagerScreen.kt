package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DocFileType
import com.example.data.DocFormatFilter
import com.example.data.DocumentFileItem
import com.example.data.DocumentFolderItem
import com.example.data.DocumentRepository
import com.example.data.LoadedDocumentContent
import com.example.data.StructuredDocBlock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocsManagerScreen(
    folders: List<DocumentFolderItem>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onOpenDocumentContent: suspend (DocumentFileItem) -> LoadedDocumentContent,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var hasFullStorageAccess by remember {
        mutableStateOf(DocumentRepository.hasAllFilesPermission(context))
    }
    var hasReadPermission by remember {
        mutableStateOf(DocumentRepository.hasReadStoragePermission(context))
    }

    val readStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasReadPermission = granted || DocumentRepository.hasReadStoragePermission(context)
        hasFullStorageAccess = DocumentRepository.hasAllFilesPermission(context)
        onRefresh()
    }

    val manageStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasFullStorageAccess = DocumentRepository.hasAllFilesPermission(context)
        hasReadPermission = DocumentRepository.hasReadStoragePermission(context)
        onRefresh()
    }

    var selectedFolderPath by remember { mutableStateOf<String?>(null) }
    var selectedDocument by remember { mutableStateOf<DocumentFileItem?>(null) }
    var formatFilter by remember { mutableStateOf(DocFormatFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    // Resolve active folder from current folders list
    val selectedFolder = remember(folders, selectedFolderPath) {
        selectedFolderPath?.let { path -> folders.find { it.folderPath == path } }
    }

    // Handle system Back button across the 3 internal levels
    BackHandler {
        when {
            selectedDocument != null -> selectedDocument = null
            selectedFolderPath != null -> {
                selectedFolderPath = null
                searchQuery = ""
            }
            else -> onClose()
        }
    }

    // Filter helper for DocumentFileItem
    fun matchesFilterAndQuery(doc: DocumentFileItem): Boolean {
        val matchesType = when (formatFilter) {
            DocFormatFilter.ALL -> true
            DocFormatFilter.PDF -> doc.fileType == DocFileType.PDF
            DocFormatFilter.WORD -> doc.fileType == DocFileType.DOCX || doc.fileType == DocFileType.DOC
            DocFormatFilter.TXT -> doc.fileType == DocFileType.TXT
        }
        val matchesSearch = searchQuery.isBlank() ||
                doc.name.contains(searchQuery, ignoreCase = true) ||
                doc.folderName.contains(searchQuery, ignoreCase = true)
        return matchesType && matchesSearch
    }

    val filteredFolders = remember(folders, formatFilter, searchQuery) {
        folders.mapNotNull { folder ->
            val matchingDocs = folder.documents.filter { matchesFilterAndQuery(it) }
            if (matchingDocs.isNotEmpty() || (searchQuery.isNotBlank() && folder.folderName.contains(searchQuery, ignoreCase = true))) {
                folder.copy(documents = if (matchingDocs.isNotEmpty()) matchingDocs else folder.documents)
            } else {
                null
            }
        }
    }

    val activeDocument = selectedDocument
    if (activeDocument != null) {
        InAppReadOnlyDocumentViewer(
            document = activeDocument,
            onLoadContent = onOpenDocumentContent,
            onBack = { selectedDocument = null },
            modifier = modifier.fillMaxSize()
        )
        return
    }

    var showDrawer by remember { mutableStateOf(false) }
    var gridMode by remember { mutableStateOf(true) }
    BackHandler(enabled = showDrawer) { showDrawer = false }

    val dateSdf = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    // Unified list: "Recent" (all folders) or the documents of the chosen folder
    val visibleDocs = remember(filteredFolders, selectedFolder, formatFilter, searchQuery) {
        val source = if (selectedFolder == null) {
            filteredFolders.flatMap { it.documents }
        } else {
            selectedFolder.documents.filter { matchesFilterAndQuery(it) }
        }
        source.distinctBy { it.id }.sortedByDescending { it.lastModified }
    }

    Box(modifier = modifier.fillMaxSize().background(Color(0xFF131313))) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Google Docs style search pill: menu, search, refresh
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .statusBarsPadding()
                    .clip(RoundedCornerShape(32.dp))
                    .background(Color(0xFF2A2A2A))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { showDrawer = true },
                    modifier = Modifier.testTag("docs_menu_button")
                ) {
                    Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = Color(0xFFE2E2E2))
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color(0xFFE2E2E2), fontSize = 17.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color(0xFFA8C7FA)),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                        .testTag("docs_search_input"),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = selectedFolder?.let { "Search in ${it.folderName}" } ?: "Search Docs",
                                    color = Color(0xFFC6C6C6),
                                    fontSize = 17.sp
                                )
                            }
                            inner()
                        }
                    }
                )
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search", tint = Color(0xFFE2E2E2))
                    }
                }
                IconButton(
                    onClick = {
                        hasFullStorageAccess = DocumentRepository.hasAllFilesPermission(context)
                        hasReadPermission = DocumentRepository.hasReadStoragePermission(context)
                        onRefresh()
                    },
                    modifier = Modifier.testTag("docs_refresh_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Scan device folders", tint = Color(0xFFE2E2E2))
                }
            }

            AnimatedVisibility(visible = !hasFullStorageAccess) {
                StoragePermissionCard(
                    hasBasicRead = hasReadPermission,
                    onGrantPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            DocumentRepository.createManageAllFilesIntent(context)?.let { intent ->
                                manageStorageLauncher.launch(intent)
                            }
                        } else {
                            readStorageLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                    }
                )
            }

            // Format chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                DocFormatFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = formatFilter == filter,
                        onClick = { formatFilter = filter },
                        label = { Text(filter.label) },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("docs_filter_${filter.name.lowercase(Locale.ROOT)}")
                    )
                }
            }

            // Sort label + list/grid toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF2A2A2A))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = (selectedFolder?.folderName ?: "Recent") + " \u2022 Date modified",
                        color = Color(0xFFE2E2E2),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        tint = Color(0xFFE2E2E2),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF2A2A2A))
                ) {
                    IconButton(
                        onClick = { gridMode = false },
                        modifier = Modifier
                            .size(44.dp)
                            .background(if (!gridMode) Color(0xFF474747) else Color.Transparent)
                    ) {
                        Icon(Icons.Filled.ViewList, contentDescription = "List view", tint = Color(0xFFE2E2E2))
                    }
                    IconButton(
                        onClick = { gridMode = true },
                        modifier = Modifier
                            .size(44.dp)
                            .background(if (gridMode) Color(0xFF474747) else Color.Transparent)
                    ) {
                        Icon(Icons.Filled.GridView, contentDescription = "Grid view", tint = Color(0xFFE2E2E2))
                    }
                }
            }

            if (isLoading && folders.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Scanning device folders for PDF, Word & TXT files...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFC6C6C6)
                        )
                    }
                }
            } else if (visibleDocs.isEmpty()) {
                EmptyDocsPlaceholder(
                    title = "No matching documents",
                    subtitle = "Change the format filter, clear your search, or tap Refresh to rescan your device folders."
                )
            } else if (gridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 170.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("docs_files_list")
                ) {
                    items(items = visibleDocs, key = { it.id }) { docItem ->
                        DocGridCard(
                            item = docItem,
                            dateSdf = dateSdf,
                            onOpen = { selectedDocument = docItem },
                            onShowFolder = {
                                folders.find { it.folderName == docItem.folderName }?.let {
                                    selectedFolderPath = it.folderPath
                                    searchQuery = ""
                                }
                            }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("docs_files_list")
                ) {
                    items(items = visibleDocs, key = { it.id }) { docItem ->
                        DocumentFileRowCard(
                            item = docItem,
                            dateSdf = dateSdf,
                            onClick = { selectedDocument = docItem }
                        )
                    }
                }
            }
        }

        // Side drawer: Recent + device folders
        if (showDrawer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { showDrawer = false }
            )
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(300.dp)
                    .background(Color(0xFF1F1F1F))
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 20.dp)
                    .testTag("docs_drawer")
            ) {
                Text(
                    text = "Docs",
                    fontSize = 24.sp,
                    color = Color(0xFFE2E2E2),
                    modifier = Modifier.padding(start = 16.dp, bottom = 20.dp)
                )
                DocsDrawerItem(
                    icon = Icons.Filled.Schedule,
                    label = "Recent",
                    selected = selectedFolder == null,
                    trailing = null
                ) {
                    selectedFolderPath = null
                    searchQuery = ""
                    showDrawer = false
                }
                Text(
                    text = "Folders",
                    fontSize = 14.sp,
                    color = Color(0xFFC6C6C6),
                    modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp)
                )
                folders.forEach { folder ->
                    DocsDrawerItem(
                        icon = Icons.Filled.Folder,
                        label = folder.folderName,
                        selected = selectedFolderPath == folder.folderPath,
                        trailing = folder.documents.size.toString()
                    ) {
                        selectedFolderPath = folder.folderPath
                        searchQuery = ""
                        showDrawer = false
                    }
                }
                DocsDrawerItem(
                    icon = Icons.Filled.Refresh,
                    label = "Scan device folders",
                    selected = false,
                    trailing = null
                ) {
                    showDrawer = false
                    onRefresh()
                }
            }
        }
    }
}

@Composable
private fun DocsDrawerItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    trailing: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(if (selected) Color(0xFF474747) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color(0xFFE2E2E2), modifier = Modifier.size(24.dp))
        Text(
            text = label,
            fontSize = 16.sp,
            color = Color(0xFFE2E2E2),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(text = trailing, fontSize = 14.sp, color = Color(0xFFC6C6C6))
        }
    }
}

/** Google Docs style grid card: type icon + title + menu on top, page preview below. */
@Composable
private fun DocGridCard(
    item: DocumentFileItem,
    dateSdf: SimpleDateFormat,
    onOpen: () -> Unit,
    onShowFolder: () -> Unit
) {
    val badgeColor = when (item.fileType) {
        DocFileType.PDF -> Color(0xFFEA4335)
        DocFileType.DOCX, DocFileType.DOC -> Color(0xFF4285F4)
        DocFileType.TXT -> Color(0xFF34A853)
    }
    var menuOpen by remember { mutableStateOf(false) }
    val dateFormatted = remember(item.lastModified, dateSdf) { dateSdf.format(Date(item.lastModified)) }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF2A2A2A))
            .clickable(onClick = onOpen)
            .padding(10.dp)
            .testTag("docs_file_card_${item.name}")
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(22.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Description,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = item.name,
                fontSize = 15.sp,
                color = Color(0xFFE2E2E2),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More",
                    tint = Color(0xFFC6C6C6),
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { menuOpen = true }
                        .padding(4.dp)
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = Color(0xFF2A2A2A)
                ) {
                    DropdownMenuItem(
                        text = { Text("Open") },
                        onClick = {
                            menuOpen = false
                            onOpen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Show folder") },
                        onClick = {
                            menuOpen = false
                            onShowFolder()
                        }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF1F3F4)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = item.fileType.badge,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor
                )
                Text(
                    text = "${item.formattedSize} \u2022 $dateFormatted",
                    fontSize = 12.sp,
                    color = Color(0xFF5F6368)
                )
            }
        }
    }
}

@Composable
private fun ReadOnlyBadge() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Read Only",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(11.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "READ ONLY",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun StoragePermissionCard(
    hasBasicRead: Boolean,
    onGrantPermission: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = "File Access Permission",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Device File Access Permission",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasBasicRead) {
                        "Allow full file access to discover PDF, Word, and TXT folders across all device directories."
                    } else {
                        "Grant storage permission so Docs can list all folders on your device containing PDF, DOC, DOCX, and TXT files."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onGrantPermission,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.testTag("docs_grant_storage_permission_btn")
            ) {
                Text("Allow", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DocumentFolderCard(
    folder: DocumentFolderItem,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("docs_folder_card_${folder.folderName}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF2563EB),
                                Color(0xFF1D4ED8)
                            )
                        )
                    )
            ) {
                Icon(
                    imageVector = Icons.Filled.Folder,
                    contentDescription = folder.folderName,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.folderName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = folder.displaySubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (folder.pdfCount > 0) {
                        FormatCountPill(label = "${folder.pdfCount} PDF", color = Color(0xFFDC2626))
                    }
                    if (folder.wordCount > 0) {
                        FormatCountPill(label = "${folder.wordCount} WORD", color = Color(0xFF2563EB))
                    }
                    if (folder.txtCount > 0) {
                        FormatCountPill(label = "${folder.txtCount} TXT", color = Color(0xFF059669))
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${folder.totalCount}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Open folder",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FormatCountPill(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun DocumentFileRowCard(
    item: DocumentFileItem,
    dateSdf: SimpleDateFormat,
    onClick: () -> Unit
) {
    val badgeColor = when (item.fileType) {
        DocFileType.PDF -> Color(0xFFDC2626)
        DocFileType.DOCX, DocFileType.DOC -> Color(0xFF2563EB)
        DocFileType.TXT -> Color(0xFF059669)
    }
    val dateFormatted = remember(item.lastModified, dateSdf) {
        dateSdf.format(Date(item.lastModified))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("docs_file_card_${item.name}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(badgeColor.copy(alpha = 0.15f))
                    .border(1.dp, badgeColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            ) {
                Text(
                    text = item.fileType.badge,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = badgeColor
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${item.fileType.label} • ${item.formattedSize} • $dateFormatted",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            ReadOnlyBadge()
        }
    }
}

@Composable
private fun EmptyDocsPlaceholder(
    title: String,
    subtitle: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Filled.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * In-App Read-Only Document Viewer supporting PDF pages, Word (.docx/.doc) structured pages,
 * and Text (.txt) files with zoom/font controls and in-document keyword search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InAppReadOnlyDocumentViewer(
    document: DocumentFileItem,
    onLoadContent: suspend (DocumentFileItem) -> LoadedDocumentContent,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var loadedContent by remember(document.id) { mutableStateOf<LoadedDocumentContent?>(null) }
    var textFontSizeSp by remember { mutableIntStateOf(15) }
    var pdfZoomPercent by remember { mutableIntStateOf(100) }
    var showLineNumbers by remember { mutableStateOf(true) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }

    LaunchedEffect(document.id) {
        loadedContent = null
        loadedContent = onLoadContent(document)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = document.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ReadOnlyBadge()
                        }
                        Text(
                            text = "${document.fileType.label} • ${document.formattedSize} • ${document.folderName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("doc_viewer_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to folder"
                        )
                    }
                },
                actions = {
                    if (document.fileType == DocFileType.PDF) {
                        IconButton(
                            onClick = { pdfZoomPercent = (pdfZoomPercent - 25).coerceAtLeast(100) },
                            enabled = pdfZoomPercent > 100
                        ) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom Out")
                        }
                        Text(
                            text = "$pdfZoomPercent%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { pdfZoomPercent = (pdfZoomPercent + 25).coerceAtMost(225) },
                            enabled = pdfZoomPercent < 225
                        ) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom In")
                        }
                    } else {
                        IconButton(
                            onClick = { showFindBar = !showFindBar }
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Find in document")
                        }
                        IconButton(
                            onClick = { textFontSizeSp = (textFontSizeSp - 2).coerceAtLeast(11) }
                        ) {
                            Icon(Icons.Filled.TextDecrease, contentDescription = "Decrease font size")
                        }
                        IconButton(
                            onClick = { textFontSizeSp = (textFontSizeSp + 2).coerceAtMost(26) }
                        ) {
                            Icon(Icons.Filled.TextIncrease, contentDescription = "Increase font size")
                        }
                        if (document.fileType == DocFileType.TXT) {
                            IconButton(
                                onClick = { showLineNumbers = !showLineNumbers }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FormatListNumbered,
                                    contentDescription = "Toggle line numbers"
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = showFindBar && document.fileType != DocFileType.PDF) {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = { findQuery = it },
                    placeholder = { Text("Find text in document...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (findQuery.isNotEmpty()) {
                            IconButton(onClick = { findQuery = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            when (val content = loadedContent) {
                null -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Opening ${document.name} (Read-Only)...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is LoadedDocumentContent.ErrorContent -> {
                    EmptyDocsPlaceholder(
                        title = "Cannot Open Document",
                        subtitle = content.message
                    )
                }

                is LoadedDocumentContent.PdfContent -> {
                    PdfReadOnlyPagesView(
                        pdfContent = content,
                        zoomPercent = pdfZoomPercent
                    )
                }

                is LoadedDocumentContent.WordContent -> {
                    WordReadOnlyDocumentView(
                        wordContent = content,
                        fontSizeSp = textFontSizeSp,
                        findQuery = findQuery
                    )
                }

                is LoadedDocumentContent.TextContent -> {
                    TextReadOnlyDocumentView(
                        textContent = content,
                        fontSizeSp = textFontSizeSp,
                        showLineNumbers = showLineNumbers,
                        findQuery = findQuery
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfReadOnlyPagesView(
    pdfContent: LoadedDocumentContent.PdfContent,
    zoomPercent: Int
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1E2430))
    ) {
        Surface(
            color = Color(0xFF111827),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "PDF Reader • ${pdfContent.pageCount} Page(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
                Text(
                    text = "Zoom: $zoomPercent% • Read-Only Mode",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9CA3AF)
                )
            }
        }

        val horizontalScroll = rememberScrollState()
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (zoomPercent > 100) Modifier.horizontalScroll(horizontalScroll)
                    else Modifier
                )
                .testTag("pdf_viewer_pages_list")
        ) {
            itemsIndexed(pdfContent.pages) { index, bitmap ->
                val baseWidthDp = 360.dp
                val scaledWidth = baseWidthDp * (zoomPercent / 100f)

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Card(
                        shape = RoundedCornerShape(8.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "PDF Page ${index + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = if (zoomPercent > 100) {
                                Modifier.width(scaledWidth)
                            } else {
                                Modifier.fillMaxWidth()
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Page ${index + 1} of ${pdfContent.pageCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD1D5DB)
                    )
                }
            }
        }
    }
}

@Composable
private fun WordReadOnlyDocumentView(
    wordContent: LoadedDocumentContent.WordContent,
    fontSizeSp: Int,
    findQuery: String
) {
    val filteredBlocks = remember(wordContent.blocks, findQuery) {
        if (findQuery.isBlank()) {
            wordContent.blocks
        } else {
            wordContent.blocks.filter { block ->
                when (block) {
                    is StructuredDocBlock.Heading -> block.text.contains(findQuery, ignoreCase = true)
                    is StructuredDocBlock.Paragraph -> block.text.contains(findQuery, ignoreCase = true)
                    is StructuredDocBlock.BulletItem -> block.text.contains(findQuery, ignoreCase = true)
                    is StructuredDocBlock.TableRowBlock -> block.cells.any { it.contains(findQuery, ignoreCase = true) }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    ) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Word Document Reader • ${wordContent.wordCount} words",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Font: ${fontSizeSp}sp • Read-Only",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("word_viewer_content_list")
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                    ) {
                        if (filteredBlocks.isEmpty()) {
                            Text(
                                text = wordContent.plainTextFallback.ifBlank { "No matching text found." },
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp + 7).sp
                            )
                        } else {
                            filteredBlocks.forEach { block ->
                                when (block) {
                                    is StructuredDocBlock.Heading -> {
                                        Text(
                                            text = block.text,
                                            fontSize = if (block.level == 1) (fontSizeSp + 6).sp else (fontSizeSp + 3).sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            lineHeight = (fontSizeSp + 10).sp
                                        )
                                        if (block.level == 1) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                                modifier = Modifier.padding(top = 4.dp)
                                            )
                                        }
                                    }

                                    is StructuredDocBlock.Paragraph -> {
                                        Text(
                                            text = block.text,
                                            fontSize = fontSizeSp.sp,
                                            lineHeight = (fontSizeSp + 7).sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    is StructuredDocBlock.BulletItem -> {
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            modifier = Modifier.padding(start = 8.dp)
                                        ) {
                                            Text(
                                                text = "•  ",
                                                fontSize = fontSizeSp.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = block.text,
                                                fontSize = fontSizeSp.sp,
                                                lineHeight = (fontSizeSp + 6).sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }

                                    is StructuredDocBlock.TableRowBlock -> {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (block.isHeader)
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                                    else
                                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.outlineVariant,
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .padding(10.dp)
                                        ) {
                                            block.cells.forEach { cell ->
                                                Text(
                                                    text = cell,
                                                    fontSize = (fontSizeSp - 1).sp,
                                                    fontWeight = if (block.isHeader) FontWeight.Bold else FontWeight.Normal,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextReadOnlyDocumentView(
    textContent: LoadedDocumentContent.TextContent,
    fontSizeSp: Int,
    showLineNumbers: Boolean,
    findQuery: String
) {
    val displayedLines = remember(textContent.lines, findQuery) {
        val indexed = textContent.lines.mapIndexed { idx, line -> (idx + 1) to line }
        if (findQuery.isBlank()) {
            indexed
        } else {
            indexed.filter { (_, line) -> line.contains(findQuery, ignoreCase = true) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "${textContent.lineCount} lines • ${textContent.wordCount} words • ${textContent.charCount} chars",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "UTF-8 • Read-Only",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("txt_viewer_lines_list")
        ) {
            items(displayedLines, key = { it.first }) { (lineNumber, lineText) ->
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (showLineNumbers) {
                        Text(
                            text = String.format(Locale.US, "%4d", lineNumber),
                            fontSize = (fontSizeSp - 2).sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier
                                .width(44.dp)
                                .padding(end = 8.dp)
                        )
                    }
                    Text(
                        text = lineText.ifEmpty { " " },
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 6).sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
