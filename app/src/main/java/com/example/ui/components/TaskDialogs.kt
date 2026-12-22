package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.util.Formatters
import com.example.domain.model.DownloadStatus
import com.example.domain.model.DownloadTask
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TelemetryLabelStyle

@Composable
fun ApkSecurityWarningDialog(
    filename: String,
    onConfirmOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarning) },
        title = { Text(stringResource(R.string.downloads_apk_warning_title)) },
        text = {
            Column {
                Text(filename, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.downloads_apk_warning_body), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmOpen,
                modifier = Modifier.testTag("confirm_open_apk_button")
            ) {
                Text(stringResource(R.string.action_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun DeleteDownloadDialog(
    task: DownloadTask,
    onConfirmDelete: (deleteLocalFile: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var deleteLocalFile by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_delete_confirm_title)) },
        text = {
            Column {
                Text(task.filename, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.downloads_delete_confirm_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = deleteLocalFile,
                        onCheckedChange = { deleteLocalFile = it },
                        modifier = Modifier.testTag("delete_local_file_checkbox")
                    )
                    Text(
                        text = stringResource(R.string.downloads_delete_with_file),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(deleteLocalFile) },
                colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun BatchImportDialog(
    onImport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_batch_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.home_batch_hint)) },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_import_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onImport(text)
                    onDismiss()
                },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("batch_import_confirm")
            ) {
                Text(stringResource(R.string.action_download))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailsBottomSheet(
    task: DownloadTask,
    onDismiss: () -> Unit,
    onVerify: () -> Unit,
    onRestart: () -> Unit,
    onMovePriority: (moveUp: Boolean) -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = task.filename,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            DetailRow(stringResource(R.string.downloads_source), task.url)
            DetailRow("MIME", task.mimeType)
            DetailRow(
                stringResource(R.string.downloads_sort_size),
                "${Formatters.formatBytes(task.downloadedBytes)} / ${Formatters.formatBytes(task.totalBytes)}"
            )
            DetailRow(
                stringResource(R.string.downloads_range_supported),
                if (task.supportsRange) "Yes (${task.segmentsCount} streams)" else stringResource(R.string.downloads_range_single)
            )
            DetailRow(stringResource(R.string.downloads_destination), task.destination)
            if (!task.checksum.isNullOrBlank()) {
                DetailRow(stringResource(R.string.downloads_checksum), task.checksum)
            }
            if (task.signatureVerified != null) {
                DetailRow(
                    "Integrity",
                    if (task.signatureVerified) stringResource(R.string.downloads_signature_verified)
                    else stringResource(R.string.downloads_signature_mismatch),
                    valueColor = if (task.signatureVerified) StatusSuccess else StatusWarning
                )
            }
            if (!task.errorMessage.isNullOrBlank()) {
                DetailRow("Error", task.errorMessage, valueColor = StatusError)
            }

            if (task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.WAITING_WIFI) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${stringResource(R.string.downloads_priority)}: ${task.priority.name}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row {
                        IconButton(onClick = { onMovePriority(true) }) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = stringResource(R.string.downloads_move_up))
                        }
                        IconButton(onClick = { onMovePriority(false) }) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = stringResource(R.string.downloads_move_down))
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (task.status == DownloadStatus.COMPLETED) {
                    Button(onClick = onOpen, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_open))
                    }
                    OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_share))
                    }
                } else {
                    Button(onClick = onRestart, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = null)
                        Text(" ${stringResource(R.string.action_restart)}")
                    }
                }
            }
            if (task.status == DownloadStatus.COMPLETED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onVerify, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null)
                        Text(" ${stringResource(R.string.action_verify)}")
                    }
                    OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_export))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            style = TelemetryLabelStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = valueColor
        )
    }
}
