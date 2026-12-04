package com.lumenrec.ui

import android.graphics.Bitmap
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lumenrec.data.Recording
import com.lumenrec.data.RecordingInfo
import com.lumenrec.data.RecordingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun LibraryScreen(refreshKey: Int, onOpen: (Long) -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<List<Recording>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(refreshKey, tick) {
        list = withContext(Dispatchers.IO) { RecordingsRepository.list(ctx) }; loaded = true
    }
    var renaming by remember { mutableStateOf<Recording?>(null) }
    var deleting by remember { mutableStateOf<Recording?>(null) }
    var info by remember { mutableStateOf<Pair<Recording, RecordingInfo>?>(null) }

    if (loaded && list.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nenhuma gravação ainda. Toque em Gravar!", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { it.id }) { r ->
            var menu by remember { mutableStateOf(false) }
            Card(
                Modifier.fillMaxWidth().clickable { onOpen(r.id) },
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val thumb by produceState<Bitmap?>(null, r.id) {
                        value = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(r.uri, Size(320, 320), null) }.getOrNull() }
                    }
                    Box(Modifier.size(width = 112.dp, height = 72.dp).clip(RoundedCornerShape(12.dp)).let { it }) {
                        thumb?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        val s = r.durationMs / 1000
                        Text(
                            "%d:%02d · %s · %dx%d".format(s / 60, s % 60, RecordingsRepository.formatBytes(r.sizeBytes), r.width, r.height),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.dateMs)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Mais") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Informações") }, leadingIcon = { Icon(Icons.Filled.Info, null) },
                                onClick = { menu = false; info = r to RecordingsRepository.info(ctx, r) })
                            DropdownMenuItem(text = { Text("Compartilhar") }, leadingIcon = { Icon(Icons.Filled.Share, null) },
                                onClick = { menu = false; ctx.startActivity(RecordingsRepository.shareIntent(r)) })
                            DropdownMenuItem(text = { Text("Renomear") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                onClick = { menu = false; renaming = r })
                            DropdownMenuItem(text = { Text("Excluir") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                onClick = { menu = false; deleting = r })
                        }
                    }
                }
            }
        }
    }

    renaming?.let { r ->
        var name by remember(r.id) { mutableStateOf(r.name.removeSuffix(".mp4")) }
        AlertDialog(
            onDismissRequest = { renaming = null }, title = { Text("Renomear") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton({ RecordingsRepository.rename(ctx, r, name); renaming = null; tick++ }) { Text("Salvar") } },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancelar") } },
        )
    }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Excluir gravação?") }, text = { Text(r.name) },
            confirmButton = { TextButton({ RecordingsRepository.delete(ctx, r); deleting = null; tick++ }) { Text("Excluir") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancelar") } },
        )
    }
    info?.let { (r, i) ->
        AlertDialog(
            onDismissRequest = { info = null }, title = { Text("Informações técnicas") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(r.name, style = MaterialTheme.typography.labelLarge)
                    Text("Resolução: ${i.resolution}"); Text("Codec: ${i.videoCodec}")
                    Text("FPS configurado: ${i.configuredFps}"); Text("FPS medido: ${i.measuredFps}")
                    Text("Bitrate: ${i.bitrate}"); Text("Áudio: ${i.audio}")
                    Text("Duração: ${i.duration}"); Text("Tamanho: ${i.size}")
                }
            },
            confirmButton = { TextButton({ info = null }) { Text("Fechar") } },
        )
    }
}
