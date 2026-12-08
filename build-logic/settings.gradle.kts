/*
 * Copyright 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// 与根构建共用同一份仓库声明（清单、顺序、镜像策略），避免两处漂移。
// build-logic 编译 convention 插件自身（kotlin-gradle-plugin 等大 jar）时走的也是同一套源。
apply(from = File(settingsDir, "../gradle/dependency-repositories.settings.gradle.kts"))

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "fragmject-build-logic"
include(":convention")
