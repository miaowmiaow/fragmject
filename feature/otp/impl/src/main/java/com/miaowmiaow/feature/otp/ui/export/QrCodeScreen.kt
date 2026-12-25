package com.miaowmiaow.feature.otp.ui.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.miaowmiaow.core.webview.ui.OfflineQrRenderer
import com.miaowmiaow.feature.otp.impl.R
import com.miaowmiaow.feature.otp.utils.rememberSecureWindowLease
import org.json.JSONArray
import org.json.JSONObject

/** 只向导出页专属的离线渲染器提供当前批次的数据。 */
@Composable
internal fun QrCodeScreen(
    items: List<QrCodeItem>,
    canRender: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val payload = remember(items) { encodePayload(items) }
    OfflineQrRenderer(
        payload = payload,
        canRender = canRender,
        protectWindow = rememberSecureWindowLease(),
        modifier = modifier,
        loading = { CircularProgressIndicator() },
        failed = { retry -> QrRenderFailed(retry) },
    )
}

@Composable
private fun QrRenderFailed(retry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.authenticator_qr_failed), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = retry,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.primaryContainer,
            ),
        ) {
            Text(stringResource(R.string.authenticator_retry))
        }
    }
}

private fun encodePayload(items: List<QrCodeItem>): String {
    val array = JSONArray()
    items.forEach { item ->
        array.put(
            JSONObject()
                .put("caption", item.caption)
                .put("name", item.name)
                .put("content", item.content)
                .put("size", item.size),
        )
    }
    return JSONObject().put("items", array).toString()
}
