package dk.expensesharing.app.feature.expenses

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dk.expensesharing.app.data.remote.runCatchingCancellable
import dk.expensesharing.app.ui.theme.ExpenseSharingTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val RECEIPT_NOTICE = "Receipt preview only. Receipts are not currently saved or synchronised."

/** Size of the thumbnail in the form, and the longest side the image is decoded to. */
private val ThumbnailSize = 72.dp
private const val PREVIEW_MAX_PX = 256

/**
 * Optional receipt for the expense form: pick an image with the Android Photo Picker and
 * show a small preview. The receipt is only kept while the form is open; it is not saved,
 * uploaded or synchronised, and it never blocks saving the expense.
 */
@Composable
fun ReceiptAttachment(
    receiptUri: Uri?,
    onReceiptSelected: (Uri) -> Unit,
    onRemoveReceipt: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Cancelling the picker returns null and keeps the current receipt.
    val pickImage = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) onReceiptSelected(uri)
    }
    val openPicker = { pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Receipt",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        if (receiptUri == null) {
            OutlinedButton(
                onClick = openPicker,
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape
            ) {
                Icon(Icons.Outlined.Receipt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Attach receipt (optional)")
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReceiptThumbnail(receiptUri)
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Receipt attached",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row {
                        TextButton(
                            onClick = openPicker,
                            modifier = Modifier.semantics { contentDescription = "Replace receipt" }
                        ) { Text("Replace") }
                        TextButton(
                            onClick = onRemoveReceipt,
                            modifier = Modifier.semantics { contentDescription = "Remove receipt" }
                        ) { Text("Remove") }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = RECEIPT_NOTICE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private sealed interface ThumbnailState {
    data object Loading : ThumbnailState
    data class Loaded(val image: ImageBitmap) : ThumbnailState
    data object Failed : ThumbnailState
}

/** The picked image, decoded small and off the main thread. */
@Composable
private fun ReceiptThumbnail(uri: Uri) {
    val context = LocalContext.current
    val state by produceState<ThumbnailState>(ThumbnailState.Loading, uri) {
        value = ThumbnailState.Loading
        // Fails e.g. if the image was deleted or read access ended.
        val bitmap = runCatchingCancellable {
            withContext(Dispatchers.IO) { decodePreview(context, uri, PREVIEW_MAX_PX) }
        }.getOrNull()
        value = bitmap?.let { ThumbnailState.Loaded(it.asImageBitmap()) } ?: ThumbnailState.Failed
    }

    Box(
        modifier = Modifier
            .size(ThumbnailSize)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline),
        contentAlignment = Alignment.Center
    ) {
        when (val current = state) {
            ThumbnailState.Loading -> CircularProgressIndicator(
                modifier = Modifier
                    .size(24.dp)
                    .semantics { contentDescription = "Loading receipt preview" },
                strokeWidth = 2.dp
            )

            is ThumbnailState.Loaded -> Image(
                bitmap = current.image,
                contentDescription = "Receipt preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(ThumbnailSize)
            )

            ThumbnailState.Failed -> Icon(
                Icons.Outlined.BrokenImage,
                contentDescription = "Receipt preview could not be shown",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Decodes [uri] so its longest side is roughly [maxPx], instead of loading a full-size photo. */
private fun decodePreview(context: Context, uri: Uri, maxPx: Int): Bitmap? {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // ImageDecoder also applies the photo's EXIF rotation.
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.setTargetSampleSize(ReceiptPreview.sampleSize(info.size.width, info.size.height, maxPx))
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply {
        inSampleSize = ReceiptPreview.sampleSize(bounds.outWidth, bounds.outHeight, maxPx)
    }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}

/** Pure helpers for the receipt preview, kept separate so they can be unit tested. */
object ReceiptPreview {
    /**
     * The power-of-two sample size that shrinks a [width] x [height] image as much as possible
     * while its longest side stays at least [maxPx]. 1 (no shrinking) for unknown sizes.
     */
    fun sampleSize(width: Int, height: Int, maxPx: Int): Int {
        val longest = maxOf(width, height)
        if (longest <= 0 || maxPx <= 0) return 1
        var sample = 1
        while (longest / (sample * 2) >= maxPx) sample *= 2
        return sample
    }
}

@Preview(showBackground = true, widthDp = 390)
@Composable
private fun ReceiptAttachmentPreview() {
    ExpenseSharingTheme {
        ReceiptAttachment(
            receiptUri = null,
            onReceiptSelected = {},
            onRemoveReceipt = {},
            modifier = Modifier.padding(28.dp)
        )
    }
}
