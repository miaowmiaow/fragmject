package com.example.fragmject.core.domain.repository

import com.example.fragmject.core.domain.result.MediaSaveResult

/**
 * 媒体保存领域端口。
 *
 * 抽象「保存图片/视频到系统相册」能力。保存是异步平台操作，通过 suspend 函数
 * 返回 [MediaSaveResult]，由调用方（ViewModel）在自身作用域内调度，避免 data 层
 * 用 fire-and-forget 的进程级 scope 启动不受控的协程。
 *
 * 参数全部使用平台无关类型，保持 domain 层纯净：
 * - [saveImageToAlbum] url 版本：由 data 层负责下载后写入相册；
 * - [saveImageToAlbum] bytes 版本：由调用方完成 Bitmap 编码后传入字节数组；
 * - [saveBase64ImageToAlbum] base64 版本：由 data 层负责解码与重编码后写入相册；
 * - [saveVideoToAlbum] filePath 版本：传入已就绪的本地文件路径；
 * - [notifyMediaAdded] 通知系统扫描已存在的媒体文件（不复制，适用于文件已在公共目录的场景）；
 * - [createImageUri] 为拍照预创建 MediaStore Uri，返回 uri 字符串（失败返回空串）；
 * - [finishImageUri] 拍照成功后清除 pending 状态，使照片对系统相册与查询可见；
 * - [deleteImageUri] 删除预创建但未写入数据的图片记录（拍照取消/失败时清理，避免残留透明图）。
 */
interface MediaRepository {
    suspend fun saveImageToAlbum(url: String): MediaSaveResult
    suspend fun saveImageToAlbum(imageBytes: ByteArray): MediaSaveResult

    /**
     * 把已编码好的本地图片文件写入相册。
     *
     * 与 ByteArray 版本的区别：调用方可以流式编码到临时文件，避免在内存里同时持有
     * 位图、编码缓冲与最终字节数组三份大对象。文件由调用方创建；成功后平台会接管并
     * 删除临时文件，失败时由 data 层兜底删除。
     */
    suspend fun saveImageFileToAlbum(filePath: String): MediaSaveResult

    suspend fun saveBase64ImageToAlbum(base64: String): MediaSaveResult
    suspend fun saveVideoToAlbum(filePath: String): MediaSaveResult
    suspend fun notifyMediaAdded(filePath: String): MediaSaveResult
    suspend fun createImageUri(): String

    /**
     * 清除拍照预创建记录的 pending 状态。
     *
     * @return 是否发布成功。返回 false 时调用方**必须**调用 [deleteImageUri] 回收该记录：
     * 记录一旦丢掉 uri 引用就无法再清理，会永久停在 pending（相册不可见且无法删除）。
     */
    suspend fun finishImageUri(uri: String): Boolean

    /** 删除媒体记录；若平台删除失败返回 false，已不存在也视为成功（幂等）。 */
    suspend fun deleteImageUri(uri: String): Boolean
}