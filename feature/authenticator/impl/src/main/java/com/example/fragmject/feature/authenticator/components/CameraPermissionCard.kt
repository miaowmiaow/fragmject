package com.example.fragmject.feature.authenticator.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.fragmject.feature.authenticator.impl.R

/**
 * 相机权限未授予时的引导卡片：说明用途 + 再次申请按钮。
 *
 * [onOpenSettings] 非空表示权限已被永久拒绝（系统不再弹窗），此时主按钮改为
 * 「去系统设置」；同时保留「已开启，重新检测」用于从设置返回后复查。
 */
@Composable
fun CameraPermissionCard(
    onRequest: () -> Unit,
    onBackToManual: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.authenticator_camera_title), fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.authenticator_camera_description),
            fontSize = 13.sp,
            color = AuthenticatorColors.secondaryText,
            textAlign = TextAlign.Center,
        )
        if (onOpenSettings != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.authenticator_camera_denied),
                fontSize = 13.sp,
                color = AuthenticatorColors.secondaryText,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onOpenSettings ?: onRequest,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AuthenticatorColors.accent,
                // accent 是浅色强调色，内容色须用深字浅底的 onAccent（勿用白色，对比度不足）
                contentColor = AuthenticatorColors.onAccent,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (onOpenSettings != null) "去系统设置" else "授予相机权限") }
        if (onOpenSettings != null) {
            TextButton(onClick = onRequest) { Text(stringResource(R.string.authenticator_camera_recheck)) }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onBackToManual,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = AuthenticatorColors.secondaryText,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.authenticator_manual_input)) }
    }
}
