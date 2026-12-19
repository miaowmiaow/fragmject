package com.example.fragmject.core.webview.pool

/**
 * 执行一次「可失败且可放弃」的 WebView 初始化（预热、补位、调试开关）。
 *
 * 只吞 [Exception] 与 [LinkageError]：
 * `ExceptionInInitializerError`、`UnsatisfiedLinkError`、`NoClassDefFoundError` 都属于
 * [LinkageError]，是 WebView provider 缺失/损坏时真实会出现的类型，而
 * `catch (Exception)` 抓不到它们，异常会在主线程 IdleHandler 里直接终止进程。
 *
 * `OutOfMemoryError` / `StackOverflowError` 等 [VirtualMachineError] 仍然向上抛，
 * 不在这里静默——那属于整个进程都无法继续的状态，不应由预热层兜底。
 */
internal inline fun <T> runCatchingWebViewInit(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: Exception) {
        Result.failure(e)
    } catch (e: LinkageError) {
        Result.failure(e)
    }
