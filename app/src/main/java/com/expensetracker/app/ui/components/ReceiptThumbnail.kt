package com.expensetracker.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.domain.capture.ReceiptStorageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed class ReceiptBitmapState {
    data object Loading : ReceiptBitmapState()
    data class Loaded(val bitmap: Bitmap) : ReceiptBitmapState()
    data object Unavailable : ReceiptBitmapState()
}

@Composable
fun ReceiptThumbnail(
    relativePath: String,
    height: Dp = 120.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by produceState<ReceiptBitmapState>(initialValue = ReceiptBitmapState.Loading, relativePath) {
        value = withContext(Dispatchers.IO) {
            val file = ReceiptStorageHelper.resolveReceiptFile(context, relativePath)
                ?: return@withContext ReceiptBitmapState.Unavailable
            val bmp = decodeScaledBitmap(file, maxSize = 640)
                ?: return@withContext ReceiptBitmapState.Unavailable
            ReceiptBitmapState.Loaded(bmp)
        }
    }

    val boxModifier = modifier
        .fillMaxWidth()
        .height(height)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        .let { m -> if (onClick != null && state is ReceiptBitmapState.Loaded) m.clickable(onClick = onClick) else m }

    Box(modifier = boxModifier, contentAlignment = Alignment.Center) {
        when (val s = state) {
            ReceiptBitmapState.Loading -> {
                Text(
                    text = "Loading receipt…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is ReceiptBitmapState.Loaded -> {
                Image(
                    bitmap = s.bitmap.asImageBitmap(),
                    contentDescription = "Receipt photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(height),
                )
            }
            ReceiptBitmapState.Unavailable -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_receipt),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = "Receipt image unavailable",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "File \"$relativePath\" was not found on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

@Composable
fun ReceiptFullImageDialog(
    relativePath: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val state by produceState<ReceiptBitmapState>(initialValue = ReceiptBitmapState.Loading, relativePath) {
        value = withContext(Dispatchers.IO) {
            val file = ReceiptStorageHelper.resolveReceiptFile(context, relativePath)
                ?: return@withContext ReceiptBitmapState.Unavailable
            val bmp = decodeScaledBitmap(file, maxSize = 1600)
                ?: return@withContext ReceiptBitmapState.Unavailable
            ReceiptBitmapState.Loaded(bmp)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Receipt Photo") },
        text = {
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 460.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (val s = state) {
                    ReceiptBitmapState.Loading -> Text("Loading…", style = MaterialTheme.typography.bodyMedium)
                    is ReceiptBitmapState.Loaded -> Image(
                        bitmap = s.bitmap.asImageBitmap(),
                        contentDescription = "Full receipt",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                    )
                    ReceiptBitmapState.Unavailable -> Text(
                        text = "Receipt image unavailable on this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun decodeScaledBitmap(file: File, maxSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    while ((largest / (sample * 2)) >= maxSize) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}
