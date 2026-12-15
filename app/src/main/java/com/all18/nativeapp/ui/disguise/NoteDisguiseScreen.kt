package com.all18.nativeapp.ui.disguise

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.all18.nativeapp.core.disguise.DisguiseManager

@Composable
fun NoteDisguiseScreen(
    onEnterAll18: () -> Unit
) {
    val context = LocalContext.current
    var note by remember { mutableStateOf(DisguiseManager.getNote(context)) }

    LaunchedEffect(note) {
        DisguiseManager.setNote(context, note)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFFFFDF5))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Nota",
                color = Color(0xFF1F2937),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onEnterAll18) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Agregar nota",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFFE5E7EB))
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp)
        ) {
            if (note.isEmpty()) {
                Text(
                    text = "Escribe una nota...",
                    color = Color(0xFF9CA3AF),
                    fontSize = 16.sp
                )
            }
            BasicTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxSize(),
                textStyle = TextStyle(
                    color = Color(0xFF111827),
                    fontSize = 16.sp,
                    lineHeight = 24.sp
                ),
                cursorBrush = SolidColor(Color(0xFFF59E0B))
            )
        }
    }
}
