package com.iydev.filez

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rk.activities.main.MainActivity
import com.rk.file.FileWrapper
import com.rk.tabs.base.Tab
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ROOT = "/storage/emulated/0"

private data class Item(val file: File, val isDir: Boolean, val info: String)

private data class Prompt(val title: String, val initial: String, val action: (String) -> Unit)

private fun sizeText(bytes: Long) =
    when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "${bytes / (1024 * 1024)} MB"
    }

class FileTab(tabName: String) : Tab() {
    override val name: String = tabName
    override val icon: ImageVector = Icons.Default.Menu
    override var title: String by mutableStateOf(tabName)

    // Not cancelled with the tab, so a running copy or move is never cut off halfway
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var dir by mutableStateOf(File(ROOT))
    private var entries by mutableStateOf<List<Item>?>(emptyList())
    private var selected by mutableStateOf(setOf<File>())
    private var clipboard by mutableStateOf(listOf<File>())
    private var moving by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var prompt by mutableStateOf<Prompt?>(null)
    private var confirmDelete by mutableStateOf(false)
    private var archive by mutableStateOf<File?>(null)
    private var toCompress by mutableStateOf<List<File>?>(null)

    private fun load(target: File = dir) {
        if (target != dir) selected = emptySet()
        dir = target
        title = if (target.path == ROOT) name else target.name.take(20)
        scope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    target
                        .listFiles()
                        ?.map {
                            Item(
                                it,
                                it.isDirectory,
                                if (it.isDirectory) "Folder" else sizeText(it.length()),
                            )
                        }
                        ?.sortedWith(
                            compareBy<Item> { !it.isDir }.thenBy { it.file.name.lowercase() }
                        )
                }
            // Ignore a slow result for a folder we already left
            if (dir == target) entries = result
        }
    }

    private fun run(action: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                message = "Done"
            } catch (e: Throwable) {
                message = "Failed: ${e.message ?: e.javaClass.simpleName}"
            }
            busy = false
            selected = emptySet()
            load()
        }
    }

    private fun create(isFolder: Boolean) {
        val parent = dir
        prompt =
            Prompt(if (isFolder) "New folder" else "New file", "") { name ->
                run {
                    val file = File(parent, name)
                    val ok = if (isFolder) file.mkdir() else file.createNewFile()
                    if (!ok) error("Already exists or cannot be created")
                }
            }
    }

    private fun rename(file: File) {
        prompt =
            Prompt("Rename", file.name) { name ->
                run {
                    val target = File(file.parentFile, name)
                    if (target.exists()) error("Name already used")
                    if (!file.renameTo(target)) error("Cannot rename")
                }
            }
    }

    private fun open(item: Item) {
        when {
            item.isDir -> load(item.file)
            isArchive(item.file) -> archive = item.file
            else -> {
                val manager = MainActivity.instance?.viewModel?.editorManager ?: return
                scope.launch {
                    try {
                        manager.openFile(
                            FileWrapper(item.file),
                            projectRoot = null,
                            switchToTab = true,
                        )
                    } catch (e: Exception) {
                        message = "Cannot open: ${e.message}"
                    }
                }
            }
        }
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        LaunchedEffect(Unit) { load() }
        LaunchedEffect(message) {
            message?.let {
                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                message = null
            }
        }
        Dialogs()

        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { dir.parentFile?.let { load(it) } },
                    enabled = dir.path != ROOT,
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up")
                }
                Text(
                    dir.path.removePrefix(ROOT).ifEmpty { "Internal storage" },
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = { load() }) { Icon(Icons.Default.Refresh, "Reload") }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.Add, "New") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("New folder") },
                            onClick = {
                                menu = false
                                create(true)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("New file") },
                            onClick = {
                                menu = false
                                create(false)
                            },
                        )
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            HorizontalDivider()

            Box(Modifier.weight(1f).fillMaxWidth()) {
                val list = entries
                when {
                    list == null ->
                        Text(
                            "Cannot read this folder. Check storage permission for Xed-Editor.",
                            Modifier.padding(16.dp),
                        )
                    list.isEmpty() -> Text("Empty folder", Modifier.padding(16.dp))
                    else ->
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(list, key = { it.file.path }) { FileRow(it) }
                        }
                }
            }
            BottomBar()
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun FileRow(item: Item) {
        fun toggle() {
            selected = if (item.file in selected) selected - item.file else selected + item.file
        }
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    onClick = { if (selected.isEmpty()) open(item) else toggle() },
                    onLongClick = { toggle() },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when {
                    item.isDir -> "📁"
                    isArchive(item.file) -> "📦"
                    else -> "📄"
                }
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.info, style = MaterialTheme.typography.bodySmall)
            }
            if (selected.isNotEmpty())
                Checkbox(checked = item.file in selected, onCheckedChange = { toggle() })
        }
    }

    @Composable
    private fun BottomBar() {
        if (selected.isNotEmpty()) {
            fun hold(move: Boolean) {
                clipboard = selected.toList()
                moving = move
                selected = emptySet()
            }
            Column {
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { hold(false) }, enabled = !busy) { Text("Copy") }
                    TextButton(onClick = { hold(true) }, enabled = !busy) { Text("Move") }
                    TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                        Text("Delete")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(
                        onClick = { rename(selected.first()) },
                        enabled = !busy && selected.size == 1,
                    ) {
                        Text("Rename")
                    }
                    TextButton(onClick = { toCompress = selected.toList() }, enabled = !busy) {
                        Text("Compress")
                    }
                    val picked = selected.singleOrNull()?.takeIf { it.isFile && isArchive(it) }
                    if (picked != null) {
                        TextButton(onClick = { run { extract(picked) } }, enabled = !busy) {
                            Text("Extract")
                        }
                    }
                    TextButton(onClick = { selected = emptySet() }) { Text("Cancel") }
                }
            }
        } else if (clipboard.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        val sources = clipboard
                        val target = dir
                        val move = moving
                        clipboard = emptyList()
                        run { sources.forEach { paste(it, target, move) } }
                    },
                ) {
                    Text(
                        if (moving) "Move here (${clipboard.size})"
                        else "Paste here (${clipboard.size})"
                    )
                }
                TextButton(onClick = { clipboard = emptyList() }) { Text("Cancel") }
            }
        }
    }

    @Composable
    private fun Dialogs() {
        prompt?.let { current ->
            var text by remember(current) { mutableStateOf(current.initial) }
            AlertDialog(
                onDismissRequest = { prompt = null },
                title = { Text(current.title) },
                text = { OutlinedTextField(text, { text = it }, singleLine = true) },
                confirmButton = {
                    TextButton(
                        enabled = validName(text),
                        onClick = {
                            prompt = null
                            current.action(text)
                        },
                    ) {
                        Text("OK")
                    }
                },
                dismissButton = { TextButton(onClick = { prompt = null }) { Text("Cancel") } },
            )
        }
        toCompress?.let { sources -> CompressDialog(sources) }
        if (confirmDelete) {
            val targets = selected.toList()
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("Delete ${targets.size} item(s)?") },
                text = {
                    Text(
                        targets.take(5).joinToString("\n") { it.name } +
                            "\n\nThis cannot be undone."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDelete = false
                            run { targets.forEach { delete(it) } }
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                },
            )
        }
        archive?.let { file ->
            AlertDialog(
                onDismissRequest = { archive = null },
                title = { Text("Extract archive?") },
                text = { Text(file.name) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            archive = null
                            run { extract(file) }
                        }
                    ) {
                        Text("Extract")
                    }
                },
                // Lets an archive be renamed, moved or deleted
                dismissButton = {
                    Row {
                        TextButton(
                            onClick = {
                                archive = null
                                selected = setOf(file)
                            }
                        ) {
                            Text("Select")
                        }
                        TextButton(onClick = { archive = null }) { Text("Cancel") }
                    }
                },
            )
        }
    }

    @Composable
    private fun CompressDialog(sources: List<File>) {
        var format by remember { mutableStateOf("zip") }
        var text by remember {
            mutableStateOf(
                sources.singleOrNull()?.nameWithoutExtension?.ifBlank { null } ?: "archive"
            )
        }
        AlertDialog(
            onDismissRequest = { toCompress = null },
            title = { Text("Compress") },
            text = {
                Column {
                    OutlinedTextField(
                        text,
                        { text = it },
                        singleLine = true,
                        label = { Text("Name") },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("zip", "7z").forEach { type ->
                            FilterChip(
                                selected = format == type,
                                onClick = { format = type },
                                label = { Text(".$type") },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = validName(text),
                    onClick = {
                        val parent = dir
                        val fileName = "$text.$format"
                        toCompress = null
                        run { compress(sources, freeFile(parent, fileName)) }
                    },
                ) {
                    Text("Compress")
                }
            },
            dismissButton = { TextButton(onClick = { toCompress = null }) { Text("Cancel") } },
        )
    }
}
