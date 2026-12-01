package com.example.fragmject.core.domain.usecase

/**
 * 登出结果。
 *
 * 远端登出是 best effort、本地清理是必做项；远端成功后本地清理仍可能部分失败，
 * 因此不能再用一个 Boolean 同时表达两件事。
 */
enum class LogoutResult {
    /** 远端与本地都已完成。 */
    COMPLETE,

    /** 远端已退出，但本地清理失败（Cookie / 用户行 / 会话缓存可能残留）。 */
    REMOTE_ONLY,
}
