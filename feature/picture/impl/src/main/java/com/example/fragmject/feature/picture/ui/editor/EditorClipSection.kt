package com.example.fragmject.feature.picture.ui.editor

import android.net.Uri
import androidx.compose.runtime.Composable
import com.example.fragmject.core.image.editor.ImageEditorSession

/** 裁剪子页面：会话里有裁剪源图时渲染。 */
@Composable
internal fun EditorClipSection(
    session: ImageEditorSession,
    onFinish: (path: String, uri: Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    if (session.clipSource == null) return
    PictureClipContent(
        session = session,
        onFinish = onFinish,
        onDismiss = onDismiss,
    )
}
