package com.example.ui.components

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.AppPreferencesRepository
import com.example.model.LockType
import kotlin.math.hypot

@Composable
fun SecurityLockOverlay(
    title: String,
    subtitle: String,
    lockType: LockType,
    expectedHash: String,
    allowDismiss: Boolean = false,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit = {}
) {
    val context = LocalContext.current
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun launchBiometric() {
        val activity = context as? FragmentActivity ?: run {
            errorMsg = "Biometric prompt requires FragmentActivity host"
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    errorMsg = errString.toString()
                }

                override fun onAuthenticationFailed() {
                    errorMsg = "Authentication failed. Try again."
                }
            }
        )
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(lockType) {
        if (lockType == LockType.BIOMETRIC) {
            launchBiometric()
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (lockType == LockType.BIOMETRIC) Icons.Rounded.Fingerprint else Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            errorMsg?.let { msg ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            when (lockType) {
                LockType.PIN -> {
                    PinPad(
                        onPinComplete = { pin ->
                            if (AppPreferencesRepository.hashSecret(pin) == expectedHash) {
                                onUnlocked()
                            } else {
                                errorMsg = "Incorrect PIN"
                            }
                        }
                    )
                }
                LockType.PATTERN -> {
                    PatternGrid(
                        onPatternComplete = { pattern ->
                            if (AppPreferencesRepository.hashSecret(pattern) == expectedHash) {
                                onUnlocked()
                            } else {
                                errorMsg = "Incorrect pattern"
                            }
                        }
                    )
                }
                LockType.BIOMETRIC -> {
                    Button(
                        onClick = { launchBiometric() },
                        modifier = Modifier.testTag("retry_biometric_button")
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unlock with Fingerprint")
                    }
                }
                LockType.NONE -> Unit
            }

            if (allowDismiss) {
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
fun PinPad(
    onPinComplete: (String) -> Unit,
    pinLength: Int = 4
) {
    var entered by remember { mutableStateOf("") }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(pinLength) { idx ->
                val filled = idx < entered.length
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(
                            color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            shape = CircleShape
                        )
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("", "0", "DEL")
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    row.forEach { key ->
                        when (key) {
                            "" -> Spacer(modifier = Modifier.size(64.dp))
                            "DEL" -> IconButton(
                                onClick = { if (entered.isNotEmpty()) entered = entered.dropLast(1) },
                                modifier = Modifier.size(64.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete")
                            }
                            else -> FilledTonalButton(
                                onClick = {
                                    val next = entered + key
                                    if (next.length >= pinLength) {
                                        onPinComplete(next)
                                        entered = ""
                                    } else {
                                        entered = next
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Text(
                                    text = key,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PatternGrid(
    onPatternComplete: (String) -> Unit
) {
    val selectedNodes = remember { mutableStateListOf<Int>() }
    var currentPointer by remember { mutableStateOf<Offset?>(null) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "Draw pattern (connect at least 4 dots)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Canvas(
            modifier = Modifier
                .size(240.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            selectedNodes.clear()
                            currentPointer = offset
                            val hit = hitNode(offset, size.width.toFloat(), size.height.toFloat())
                            if (hit != null) selectedNodes.add(hit)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val pos = change.position
                            currentPointer = pos
                            val hit = hitNode(pos, size.width.toFloat(), size.height.toFloat())
                            if (hit != null && !selectedNodes.contains(hit)) {
                                selectedNodes.add(hit)
                            }
                        },
                        onDragEnd = {
                            currentPointer = null
                            if (selectedNodes.size >= 4) {
                                onPatternComplete(selectedNodes.joinToString("-"))
                            }
                            selectedNodes.clear()
                        },
                        onDragCancel = {
                            currentPointer = null
                            selectedNodes.clear()
                        }
                    )
                }
        ) {
            val centers = nodeCenters(size.width, size.height)
            for (i in 0 until selectedNodes.size - 1) {
                drawLine(
                    color = primaryColor,
                    start = centers[selectedNodes[i]],
                    end = centers[selectedNodes[i + 1]],
                    strokeWidth = 10f,
                    cap = StrokeCap.Round
                )
            }
            val pointer = currentPointer
            if (pointer != null && selectedNodes.isNotEmpty()) {
                drawLine(
                    color = primaryColor.copy(alpha = 0.55f),
                    start = centers[selectedNodes.last()],
                    end = pointer,
                    strokeWidth = 8f,
                    cap = StrokeCap.Round
                )
            }
            centers.forEachIndexed { idx, center ->
                val isSelected = selectedNodes.contains(idx)
                drawCircle(
                    color = if (isSelected) primaryColor.copy(alpha = 0.25f) else trackColor,
                    radius = 28f,
                    center = center
                )
                drawCircle(
                    color = if (isSelected) primaryColor else trackColor.copy(alpha = 0.9f),
                    radius = if (isSelected) 14f else 10f,
                    center = center
                )
            }
        }
    }
}

private fun nodeCenters(width: Float, height: Float): List<Offset> {
    val cols = 3
    val cellW = width / cols
    val cellH = height / cols
    return buildList {
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                add(Offset(c * cellW + cellW / 2f, r * cellH + cellH / 2f))
            }
        }
    }
}

private fun hitNode(pos: Offset, width: Float, height: Float): Int? {
    val centers = nodeCenters(width, height)
    val threshold = minOf(width, height) / 6.5f
    centers.forEachIndexed { idx, center ->
        if (hypot((pos.x - center.x).toDouble(), (pos.y - center.y).toDouble()) <= threshold) {
            return idx
        }
    }
    return null
}
