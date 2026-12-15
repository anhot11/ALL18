package com.all18.nativeapp.ui.disguise

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.all18.nativeapp.core.disguise.CalculatorEngine

@Composable
fun CalculatorDisguiseScreen(
    onEnterAll18: () -> Unit
) {
    val engine = remember { CalculatorEngine() }
    var display by remember { mutableStateOf(engine.display) }

    fun sync() {
        display = engine.display
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF111827))
            .padding(16.dp)
    ) {
        Spacer(modifier = Modifier.height(36.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.28f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1F2937))
                .padding(20.dp),
            contentAlignment = Alignment.BottomEnd
        ) {
            Text(
                text = display,
                color = Color.White,
                fontSize = 52.sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        val rows = listOf(
            listOf("C", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "=")
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.72f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rows.forEachIndexed { rowIndex, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { label ->
                        val isOperator = label in listOf("÷", "×", "−", "+", "=")
                        val isFunction = label in listOf("C", "⌫", "%")
                        val weight = if (label == "0" && rowIndex == 4) 2f else 1f
                        CalcButton(
                            label = label,
                            weight = weight,
                            background = when {
                                label == "=" -> Color(0xFFF59E0B)
                                isOperator -> Color(0xFF374151)
                                isFunction -> Color(0xFF4B5563)
                                else -> Color(0xFF1F2937)
                            },
                            textColor = if (label == "=") Color.Black else Color.White,
                            onClick = {
                                when {
                                    label.length == 1 && label[0] in '0'..'9' -> {
                                        val enter = engine.inputDigit(label[0])
                                        sync()
                                        if (enter) onEnterAll18()
                                    }
                                    label == "." -> { engine.inputDecimal(); sync() }
                                    label == "C" -> { engine.clear(); sync() }
                                    label == "⌫" -> { engine.backspace(); sync() }
                                    label == "%" -> { engine.percent(); sync() }
                                    label == "=" -> { engine.equals(); sync() }
                                    else -> { engine.inputOperator(label); sync() }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.CalcButton(
    label: String,
    weight: Float,
    background: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .weight(weight)
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 26.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
