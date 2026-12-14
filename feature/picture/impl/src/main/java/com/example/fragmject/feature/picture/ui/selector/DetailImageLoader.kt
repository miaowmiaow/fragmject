package com.example.fragmject.feature.picture.ui.selector

import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader

/**
 * 预览大图专用 ImageLoader。
 *
 * 默认 null 时回退到 Coil 的 SingletonImageLoader（列表用的静态 loader）；
 * `PictureNavRegistration` 在预览入口提供 `@Named("detail")` 的 crossfade/动图 loader。
 */
internal val LocalDetailImageLoader = staticCompositionLocalOf<ImageLoader?> { null }
