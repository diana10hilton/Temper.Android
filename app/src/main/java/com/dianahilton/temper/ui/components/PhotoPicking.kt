package com.dianahilton.temper.ui.components

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.dianahilton.temper.ui.theme.Temper
import java.io.File

/**
 * Shared photo-source UI + camera plumbing, used by both the Add/Edit screen and Bulk
 * Upload (ported from iOS's "Add Photo" action sheet + `CameraView`).
 */

/** Create a fresh cache file under `cacheDir/camera/` and return a FileProvider URI the
 *  system camera app can write the captured photo into (the `TakePicture` destination). */
fun createCameraImageUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

/** Bottom-sheet "Add Photo" chooser: Take Photo (camera) or Choose from Library (picker). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoSourceChooser(
    onTakePhoto: () -> Unit,
    onChooseLibrary: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Temper.colors.card) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            PhotoSourceRow(Icons.Filled.PhotoCamera, "Take Photo", onTakePhoto)
            PhotoSourceRow(Icons.Filled.PhotoLibrary, "Choose from Library", onChooseLibrary)
        }
    }
}

@Composable
private fun PhotoSourceRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = Temper.colors.green, modifier = Modifier.size(22.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
    }
}
