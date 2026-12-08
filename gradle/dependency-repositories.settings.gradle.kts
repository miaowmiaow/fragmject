import org.gradle.api.initialization.resolve.RepositoriesMode

/*
 * 依赖来源的唯一声明处。
 *
 * 根 settings.gradle.kts 与 build-logic/settings.gradle.kts 都以
 * `apply(from = File(settingsDir, ".../gradle/dependency-repositories.settings.gradle.kts"))`
 * 应用本文件，所以「用哪些仓库、按什么顺序」只维护这一份，不会两处漂移。
 *
 * 顺序理由（均为实测结论）：
 * 1. google（带 group 过滤）：androidx / com.google / com.android 只从 Google 仓库取；
 * 2. Google 托管的 Central 镜像：repo.maven.apache.org 实测约 1 KB/s，大 jar 会读超时；
 *    而 Gradle 遇到网络级读超时**不会**切到下一个仓库，所以镜像必须排在 Central 之前；
 * 3. 阿里云 Central 镜像：Google 镜像存在版本滞后（实测 io.coil-kt.coil3:coil-core-android:3.7.0
 *    在它上面为 404），用它补上；同一构件实测 1 MB/s；
 * 4. mavenCentral()：上述镜像都拿不到时的原始来源；
 * 5. jitpack.io：仅根构建用到，对 build-logic 无副作用，故一并声明以保持两份一致。
 *
 * 下载超时相关的兜底见 gradle.properties 里的 systemProp.org.gradle.internal.http.*Timeout。
 */

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // 依赖来源只允许在 settings 声明：模块里再写 repositories{} 会直接构建失败。
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://jitpack.io") }
        mavenCentral()
    }
}
