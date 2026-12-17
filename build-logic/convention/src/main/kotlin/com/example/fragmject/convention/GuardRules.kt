package com.example.fragmject.convention

/**
 * 依赖守卫的纯判定规则：白名单、单条边的合法性、依赖环。
 *
 * 与 Gradle 无关（只处理模块路径字符串），因此可在 JVM 单测中直接覆盖。
 * 数据来源是单一数据源 `config/architecture-policy.json`（见 [ArchitecturePolicyLoader]）；
 * [FragmjectAndroidDependencyGuardPlugin] 负责从 Gradle 依赖图构建边，并把边交给这里判定。
 */

/**
 * 兼容旧测试 / 调用方的只读视图：从默认数据源（config/architecture-policy.json）加载后派生。
 * 守卫任务执行期不依赖这些全局属性，而是把 policy 文件作为任务输入显式传入 [checkRule]。
 */
internal val APP_ALLOWED_DEPENDENCIES: Set<String>
    get() = ArchitecturePolicyLoader.loadDefault().appAllowed

internal val CORE_EXCEPTION_EDGES: Set<Pair<String, String>>
    get() = ArchitecturePolicyLoader.loadDefault().coreExceptionEdges

internal val CORE_BASE_DEPENDENCIES: Map<String, Set<String>>
    get() = ArchitecturePolicyLoader.loadDefault().coreBase

/** 守卫实际使用的 core 允许矩阵：常规边 ∪ 登记例外。 */
internal val CORE_ALLOWED_DEPENDENCIES: Map<String, Set<String>>
    get() = ArchitecturePolicyLoader.loadDefault().coreAllowed

internal val FEATURE_ALLOWED_CORE_DEPENDENCIES: Set<String>
    get() = ArchitecturePolicyLoader.loadDefault().featureAllowedCore

internal val FEATURE_API_ALLOWED_CORE_DEPENDENCIES: Set<String>
    get() = ArchitecturePolicyLoader.loadDefault().featureApiAllowedCore

internal fun checkRule(
    from: String,
    to: String,
    policy: ArchitecturePolicy = ArchitecturePolicyLoader.loadDefault(),
): String? {
    // 新增：app 组合根只允许依赖白名单内的模块（正向声明），
    // 防止引入不必要的聚合边（如仅 Hilt 聚合、无源码引用却显式依赖的模块）
    if (from == ":app" && to !in policy.appAllowed) {
        return "$from -> $to（app 依赖超出组合根白名单）"
    }
    // R7: core / feature 不得依赖 :app
    if ((from.startsWith(":core:") || from.startsWith(":feature:")) && to == ":app") {
        return "$from -> $to（core/feature 不得依赖 :app）"
    }
    // R4: core 不得反向依赖 feature
    if (from.startsWith(":core:") && to.startsWith(":feature:")) {
        return "$from -> $to（core 不得反向依赖 feature）"
    }
    // R1: domain 不得依赖 data-contract / data-repository / network / database
    if (from == ":core:domain" && to in setOf(
            ":core:data-contract",
            ":core:data-repository",
            ":core:network",
            ":core:database",
        )
    ) {
        return "$from -> $to（domain 不得依赖 data/network/database）"
    }
    // R5: data-repository 不得依赖 network / database
    if (from == ":core:data-repository" && to in setOf(":core:network", ":core:database")) {
        return "$from -> $to（data-repository 不得依赖 network/database）"
    }
    // R6: feature:*:api 不得依赖任何 feature:*:impl
    if (from.startsWith(":feature:") && from.endsWith(":api") &&
        to.startsWith(":feature:") && to.endsWith(":impl")
    ) {
        return "$from -> $to（feature api 不得依赖 feature impl）"
    }
    // R2 / R3: feature:*:impl 不得依赖其他 feature 的 impl / api
    if (from.startsWith(":feature:") && from.endsWith(":impl")) {
        val fromFeature = from.removePrefix(":feature:").substringBefore(":")
        if (to.startsWith(":feature:") && to != from) {
            val toFeature = to.removePrefix(":feature:").substringBefore(":")
            if (toFeature != fromFeature) {
                if (to.endsWith(":impl")) {
                    return "$from -> $to（feature impl 不得依赖其他 feature impl）"
                }
                if (to.endsWith(":api")) {
                    return "$from -> $to（feature impl 不得依赖其他 feature api）"
                }
            }
        }
    }
    // R10: feature:*:api 不得依赖其他 feature:*:api（契约层横向边）。
    // R2/R3 的前置条件是「from 以 :impl 结尾」，R6 只禁 api→impl，
    // 因此 api→api 此前是 Gradle 守卫与 Konsist 规则的交叉盲区，这里补上。
    if (from.startsWith(":feature:") && from.endsWith(":api") &&
        to.startsWith(":feature:") && to.endsWith(":api")
    ) {
        val fromFeature = from.removePrefix(":feature:").substringBefore(":")
        val toFeature = to.removePrefix(":feature:").substringBefore(":")
        if (toFeature != fromFeature) {
            return "$from -> $to（feature api 不得依赖其他 feature api：契约层禁止横向依赖）"
        }
    }
    // R8: feature 依赖的 core 模块必须在白名单内（正向声明，未声明的 feature→core 边一律失败）
    if (from.startsWith(":feature:") && to.startsWith(":core:")) {
        val allowed = policy.featureAllowedCore
        if (to !in allowed) {
            return "$from -> $to（feature 依赖的 core 模块超出白名单，仅允许依赖：$allowed）"
        }
    }
    // R9: feature:*:api 只允许依赖纯契约（navigation-contract），正向断言。
    // api 是「路由键契约」层，不得依赖运行时机制（navigation-runtime）、领域端口（domain）、
    // UI（ui/designsystem）等任何运行时/领域模块，防止契约层被污染后失去可复用性。
    if (from.startsWith(":feature:") && from.endsWith(":api") && to.startsWith(":core:")) {
        val allowed = policy.featureApiAllowedCore
        if (to !in allowed) {
            return "$from -> $to（feature:*:api 只允许依赖纯契约，超出白名单，仅允许依赖：$allowed）"
        }
    }
    // 新增：core 模块内部依赖白名单（正向声明，未声明的 core→core 边一律失败）
    if (from.startsWith(":core:") && to.startsWith(":core:")) {
        val allowed = policy.coreAllowed[from]
        if (allowed == null || to !in allowed) {
            return "$from -> $to（core 模块依赖超出白名单，仅允许依赖：$allowed）"
        }
    }
    return null
}

/**
 * 依赖环检测：对模块依赖图做 DFS，报告所有依赖环。
 * core 模块必须是无环 DAG，任何环都属架构违规。
 */
internal fun detectCycles(edges: Map<String, Set<String>>): List<String> {
    val cycles = mutableListOf<String>()
    val visiting = mutableSetOf<String>()
    val visited = mutableSetOf<String>()
    val stack = mutableListOf<String>()

    fun dfs(node: String) {
        if (node in visited || node in visiting) return
        visiting.add(node)
        stack.add(node)
        for (next in edges[node].orEmpty()) {
            if (next in visiting) {
                val start = stack.indexOf(next)
                val cycle = stack.subList(start, stack.size) + next
                cycles.add(cycle.joinToString(" -> "))
            } else if (next !in visited) {
                dfs(next)
            }
        }
        stack.removeAt(stack.size - 1)
        visiting.remove(node)
        visited.add(node)
    }

    for (node in edges.keys) {
        dfs(node)
    }
    return cycles.distinct()
}

/**
 * 匹配 `import androidx.core.<pkg>.X`，捕获其中的子包名。
 *
 * 例：`import androidx.core.net.toUri` → `net`；`import androidx.core.splashscreen.SplashScreen` → `splashscreen`。
 */
internal val CORE_IMPORT_REGEX = Regex("""import androidx\.core\.([A-Za-z0-9_]+)\.""")

/**
 * `androidx.core.*` 子包 → 可提供该子包的构件（命中其一即视为已显式声明）。
 *
 * 只有**不属于** core/core-ktx 的独立构件才需要列在这里；未列出的子包走 [CORE_DEFAULT_ARTIFACTS]。
 */
internal val CORE_ARTIFACT_BY_PACKAGE: Map<String, Set<String>> = mapOf(
    // androidx.core.splashscreen 是独立发布单元，core-ktx 不包含它
    "splashscreen" to setOf("core-splashscreen"),
)

/**
 * 其余 `androidx.core.*` 子包（net / view / content / graphics / os / app / widget / text ...）
 * 由 `core-ktx` 或 `core` 提供——core-ktx 依赖 core，因此声明任一即可。
 */
internal val CORE_DEFAULT_ARTIFACTS = setOf("core-ktx", "core")

/** 解析一行源码：若是 `androidx.core.<pkg>.` 的 import，返回子包名，否则返回 null。 */
internal fun parseCoreImportPackage(line: String): String? =
    CORE_IMPORT_REGEX.find(line.trim())?.groupValues?.get(1)

/** JSR-330 注解的 import 前缀；用于第二类隐式依赖校验。 */
internal const val JAVAX_INJECT_IMPORT_PREFIX = "import javax.inject."

/** 源码行是否为 `javax.inject.*` 的 import（允许缩进）。 */
internal fun isJavaxInjectImport(line: String): Boolean =
    line.trim().startsWith(JAVAX_INJECT_IMPORT_PREFIX)

/** 某子包需要的构件集合：命中 [CORE_ARTIFACT_BY_PACKAGE] 则用之，否则回落到 [CORE_DEFAULT_ARTIFACTS]。 */
internal fun requiredCoreArtifacts(pkg: String): Set<String> =
    CORE_ARTIFACT_BY_PACKAGE[pkg] ?: CORE_DEFAULT_ARTIFACTS

/**
 * 找出源码用到、但声明中不包含任何所需构件的子包。
 *
 * 返回 (子包名, 所需构件集合) 列表，顺序与 [usedPackages] 的遍历顺序一致。
 */
internal fun unmetCoreImports(
    usedPackages: Set<String>,
    declared: Set<String>,
): List<Pair<String, Set<String>>> =
    usedPackages.mapNotNull { pkg ->
        val required = requiredCoreArtifacts(pkg)
        if (declared.none { it in required }) pkg to required else null
    }
