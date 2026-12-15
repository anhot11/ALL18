package com.all18.nativeapp.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.all18.nativeapp.core.vault.VaultItem
import com.all18.nativeapp.core.vault.VaultRepository
import com.all18.nativeapp.ui.theme.AmoledBlack
import com.all18.nativeapp.ui.theme.PornhubOrange
import java.io.File
import java.util.Locale

@Composable
fun VaultScreen(
    onPlayVideo: (VaultItem) -> Unit
) {
    val context = LocalContext.current
    val videos by VaultRepository.videos.collectAsState()
    val photos by VaultRepository.photos.collectAsState()
    var selectedTab by remember { mutableStateOf(0) }
    var previewPhoto by remember { mutableStateOf<VaultItem?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .padding(horizontal = 14.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Vault", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                Text(
                    "Descargas locales • ${formatBytes(VaultRepository.totalSizeBytes())}",
                    color = Color(0xFF888888),
                    fontSize = 12.sp
                )
            }
            if (videos.isNotEmpty() || photos.isNotEmpty()) {
                TextButton(onClick = { VaultRepository.clearAll(context) }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = PornhubOrange)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Vaciar", color = PornhubOrange, fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VaultTabButton(
                label = "Videos (${videos.size})",
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.weight(1f)
            )
            VaultTabButton(
                label = "Fotos (${photos.size})",
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedTab == 0) {
            if (videos.isEmpty()) {
                VaultEmptyState("Aún no has descargado videos", "Abre un video y pulsa Descargar")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(videos, key = { it.id }) { item ->
                        VaultVideoCard(
                            item = item,
                            onPlay = { onPlayVideo(item) },
                            onDelete = { VaultRepository.delete(context, item) }
                        )
                    }
                }
            }
        } else {
            if (photos.isEmpty()) {
                VaultEmptyState("Aún no has descargado fotos", "Abre una foto y pulsa Descargar")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(photos, key = { it.id }) { item ->
                        VaultPhotoCard(
                            item = item,
                            onOpen = { previewPhoto = item },
                            onDelete = { VaultRepository.delete(context, item) }
                        )
                    }
                }
            }
        }
    }

    previewPhoto?.let { item ->
        Dialog(onDismissRequest = { previewPhoto = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(File(item.path)).crossfade(true).build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = { previewPhoto = null },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun VaultTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) PornhubOrange else Color(0xFF1A1A1A))
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun VaultEmptyState(title: String, subtitle: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.CloudDownload,
                contentDescription = null,
                tint = Color(0xFF444444),
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color(0xFF888888), fontSize = 12.sp)
        }
    }
}

@Composable
private fun VaultVideoCard(
    item: VaultItem,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161616))
            .clickable { onPlay() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context).data(item.thumbUrl.ifEmpty { File(item.path) }).crossfade(true).build(),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 112.dp, height = 66.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF222222))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${item.source.ifEmpty { "Vault" }} • ${formatBytes(item.sizeBytes)}",
                color = Color(0xFF888888),
                fontSize = 11.sp
            )
        }
        IconButton(onClick = onPlay) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir", tint = PornhubOrange)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar", tint = Color(0xFFAAAAAA))
        }
    }
}

@Composable
private fun VaultPhotoCard(
    item: VaultItem,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161616))
            .clickable { onOpen() }
    ) {
        Box {
            AsyncImage(
                model = ImageRequest.Builder(context).data(File(item.path)).crossfade(true).build(),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(Color(0xFF222222))
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar", tint = Color.White)
            }
        }
        Column(modifier = Modifier.padding(8.dp)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatBytes(item.sizeBytes),
                color = Color(0xFF888888),
                fontSize = 10.sp
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}
