package com.ryanthink.closbotkt.feature.notes

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ryanthink.closbotkt.R

/**
 * The labels text field, with a button that reads labels from the photo. While that is happening a spinner takes the
 * button's place, and a failure replaces the hint under the field.
 */
@Composable
internal fun LabelsField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    @StringRes hint: Int,
    onAutoDetect: () -> Unit,
    canAutoDetect: Boolean,
    isDetecting: Boolean,
    error: LabelDetectionError?,
) {
    val supporting =
        when (error) {
            null -> hint
            LabelDetectionError.LABEL_NOT_READ -> R.string.labels_not_read
            LabelDetectionError.FAILED -> R.string.labels_auto_detect_failed
        }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(supporting)) },
        isError = error != null,
        singleLine = true,
        trailingIcon = {
            if (isDetecting) {
                val detecting = stringResource(R.string.labels_detecting)
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp).semantics { contentDescription = detecting },
                    strokeWidth = 2.dp,
                )
            } else {
                IconButton(onClick = onAutoDetect, enabled = canAutoDetect) {
                    Icon(
                        painterResource(R.drawable.ic_auto_detect),
                        contentDescription = stringResource(R.string.labels_auto_detect),
                    )
                }
            }
        },
    )
}
