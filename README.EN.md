# Locales & Contributors
- de_en English  *by LLM*

# Preface
At first glance learning Kotlin was quite difficult, tutorials and videos focused on knowledge points but lacked practical project examples. To overcome this hurdle I created fragmject which provides an example app that demonstrates core features of both Kotlin and Jetpack Compose while keeping things simple enough for beginners to grasp quickly. Special thanks goes out to Wan Android who provide their open API for use with this project!

# Introduction
Fragmject is designed as an easy starting point for those new to programming with Kotlin and Jetpack Compose. By leveraging these technologies we are able to create a fully featured production ready application that adheres strictly to best practices outlined by Google themselves. Fragmject avoids complex business logic or unnecessary layers of abstraction; it simply implements everything according to how you would do so in real life projects following official guidelines provided by Android Developers website. Code is concise yet comprehensive making it straightforward even for someone without any prior experience. It will help you understand design patterns employed elsewhere alongside various techniques used for dependency injection and view binding.

### Tech Stack
- **Language**: Kotlin 2.5.0 + Compose
- **Architecture**: MVVM / MVI hybrid, multi-module (`core` + `feature` + `app`)
- **Navigation**: Navigation 3 (`NavBackStack` + `NavDisplay`)
- **UI**: Material 3 + WindowSizeClass adaptive layout
- **DI**: Hilt
- **Database**: Room 3
- **Network**: Retrofit + OkHttp
- **Build**: Gradle Kotlin DSL + Version Catalog + Convention Plugins

By working through this project you'll gain valuable insights into several areas such as:
- Kotlin + Compose declarative UI
- Navigation 3 (type-safe navigation + List-Detail side-by-side)
- WindowSizeClass adaptive layout for tablets / foldables
- MVVM, MVI
- Custom views built from scratch including image pickers, editors, datepickers etc...
- Advanced topics like bytecode manipulation via ASM library

## Development Environment
- **JDK 25 (aligned with CI).** The convention plugins in `build-logic`, module `compileOptions`, and detekt still target JVM 21, but Gradle must run on **JDK 25** (pinned in `.java-version`; CI uses Temurin 25). In Android Studio, choose `Android Studio default JDK` under `Settings > Build Tools > Gradle` (the bundled JBR 25 qualifies); on the command line, point `JAVA_HOME` at JDK 25. JDKs older than 21 fail at configuration time with `requires at least JVM runtime version 21`; JDK 21–24 may build but will diverge from CI runtime behavior (regex stack depth, detekt type resolution, etc.). The project does not configure a Gradle toolchain resolver or pin an exact patch version: local and CI share the same Java major version, while JBR/Temurin patch differences are allowed.
- **Android SDK:** `compileSdkVersion` is 37 with `compileSdkMinorVersion=1` (i.e. android-37.1 — Compose 1.13 requires ≥ 37.1), `targetSdkVersion` is 37, and `minSdkVersion` is 26 (see `config.properties`). Install the **Android 37.1** platform in SDK Manager.
- **NDK and CMake:** the `:security` module builds native code, so install NDK `28.2.13676358` and CMake `3.22.1` (`ndkVersion` / `cmakeVersion` in `config.properties`).
- **Toolchain:** Gradle 9.9.3 (downloaded automatically by the wrapper), AGP 9.5.3 and Kotlin 2.5.0, all maintained in `gradle/libs.versions.toml`.
- **Signing:** `keystore.properties` / `keystore.key` in the repository are **test-only** keys and are committed on purpose. Use a separate private keystore for real releases.
- **CI** (`.github/workflows/ci.yml`) runs on pull requests and the main branch: credential scan, architecture guards, standalone build logic tests (`./gradlew -p build-logic :convention:test`), app and module unit tests, coverage gates, Lint, Detekt, and debug and baseline release build checks.

In order for you to run this project normally, please use the latest preview version of Android Studio. You can download it at the following address:
[Download Android Studio | Android Developer](https://developer.android.google.cn/studio/preview?hl=en)

## Pre knowledge
Before diving into this project, here are some basic concepts you might want to familiarize yourself with:
- [Learn the Kotlin programming language | Android Developer](https://developer.android.google.cn/kotlin/learn?hl=en)
- [Learn Kotlin by Example | Android Developer](https://play.kotlinlang.org/byExample/overview)
- [ViewModel | Android Developer](https://developer.android.google.cn/topic/libraries/architecture/viewmodel?hl=en)
- [Coroutines | Android Developer](https://developer.android.google.cn/kotlin/coroutines?hl=en)
- [Room | Android Developer](https://developer.android.google.cn/training/data-storage/room?hl=en)
- [Compose | Android Developer](https://developer.android.google.cn/jetpack/compose)

## Beginner's Advice

If you prefer a codebase with less abstraction and more straightforward code to get started quickly, we recommend switching to the [v1.4.0](https://github.com/miaowmiaow/fragmject/tree/v1.4.0) tag, which keeps a simpler implementation without the complex architectural layering and wrappers, making it easier to understand and learn.

## Screenshot display
| ![1.jpg](https://raw.githubusercontent.com/miaowmiaow/fragmject/master/screenshot/1.png) | ![2.jpg](https://raw.githubusercontent.com/miaowmiaow/fragmject/master/screenshot/2.png) | ![3.jpg](https://raw.githubusercontent.com/miaowmiaow/fragmject/master/screenshot/3.png) |
|------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------|

## Project Directory Structure
The tree shows the main modules; see [`settings.gradle.kts`](settings.gradle.kts) for the complete, current feature list.

```
├── app                                             app shell module
|  └── src
|     └── main
|     |   ├── assets                                assets (HTML/JS/JSON mock data)
|     |   └── java                                  source code
|     |      ├── MainActivity.kt                    single Activity
|     |      ├── FragmjectApplication.kt            Application (Hilt entry)
|     |      └── AppNavGraph.kt                     navigation graph (Navigation 3 + WindowSizeClass)
|     |
|     ├── build.gradle.kts                          module build config
|     ├── dictionary                                custom obfuscation dictionary
|     └── proguard-rules.pro                        code obfuscation config
| 
├── core                                            core layer (foundation, no business dependencies)
|  ├── android-platform                             platform & process-level utilities (AppScope / BaseContentProvider / File* / CacheUtils / UriPathUtils)
|  ├── data-contract                                data port contracts (remote/local DataSource + HTTP protocol models)
|  ├── data-repository                              data implementation (RepositoryImpl / PagingSource / Hilt bindings)
|  ├── database                                     database (Room 3)
|  ├── designsystem                                 design system (AppTheme / WindowSizeClass / colors / spacing, no components)
|  ├── domain                                       domain layer (Repository interfaces + UseCase + DomainResult)
|  ├── image-editor                                 image editing engine (canvas / crop / encode / save)
|  ├── model                                        data models
|  ├── navigation-contract                          navigation contracts (semantic Navigator, cross-feature decoupling)
|  ├── navigation-runtime                           navigation capability (Navigation 3 type-safe routes)
|  ├── network                                      network layer (Retrofit + OkHttp)
|  ├── ui                                           UI component library (FeedCard / PagingSwipeRefreshBox etc.)
|  └── webview                                      WebView capability (pooling / caching / CookieStore)
| 
├── feature                                         feature modules (each contains api / impl submodules)
|  ├── article                                      article module (WebView detail / download)
|  |  ├── api                                       API layer (NavKey definitions)
|  |  └── impl                                      implementation layer (Screen / ViewModel)
|  ├── auth                                         login / signup
|  ├── otp                                          OTP (account management / Keystore-encrypted secret)
|  ├── calendar                                     calendar / schedules
|  ├── collection                                   favorites / shares
|  ├── demo                                         component demos (wheel picker / nested scrolling, etc.)
|  ├── diagnostics                                  local diagnostics
|  ├── home                                         home (Home / Nav / Project / System / My)
|  ├── picture                                      picture module (picker / preview / editor)
|  ├── search                                       search
|  └── user                                         user (profile / points / ranking / settings / history)
| 
├── build-logic                                     build logic (Gradle Convention Plugins)
|  └── convention
|     └── src/main/kotlin
|        ├── FragmjectAndroidApplicationPlugin      application convention plugin
|        ├── FragmjectAndroidComposePlugin          compose convention plugin
|        ├── FragmjectKotlinParcelizePlugin         Kotlin Parcelize capability plugin
|        ├── FragmjectKotlinSerializationPlugin     Kotlin Serialization capability plugin
|        ├── FragmjectAndroidHiltPlugin             Hilt convention plugin
|        ├── FragmjectAndroidLibraryPlugin          library convention plugin
|        ├── FragmjectAndroidDependencyGuardPlugin  dependency guard plugin
|        └── FragmjectAndroidRoomPlugin             Room convention plugin
|
├── gradle
|  └── libs.versions.toml                           version catalog
|
├── build.gradle.kts                                project build config
├── config.properties                               project config
├── gradle.properties                               gradle config
└── settings.gradle.kts                             module dependency config
```

## Adaptive Layout (WindowSizeClass)
The project implements full adaptive layout for tablets and foldables using `material3-window-size-class`.

### Layout Strategy
| Window Size  | Width     | Navigation Component                          | Detail Display     |
|--------------|-----------|-----------------------------------------------|--------------------|
| **Compact**  | < 600dp   | `NavigationBar` (bottom bar)                  | full-screen push   |
| **Medium**   | 600–840dp | `NavigationDrawerItem` + `Surface` (left nav) | full-screen push   |
| **Expanded** | ≥ 840dp   | `PermanentNavigationDrawer` (persistent rail) | side-by-side panel |

### List-Detail
In Expanded mode (tablet landscape / desktop), tapping articles, user profiles, settings, etc. renders in the right-side panel instead of full-screen navigation:

```mermaid
graph LR
    A["List (50%)"] --> B["DetailPane (50%)"]
    B --> C["WebScreen"]
    B --> D["UserScreen"]
    B --> E["SettingScreen"]
    B --> F["..."]
```

### Key Files
- [LocalWindowSizeClass.kt](core/designsystem/src/main/java/com/miaowmiaow/core/designsystem/LocalWindowSizeClass.kt) — `CompositionLocal` injection + helper extensions
- [AppNavGraph.kt](app/src/main/java/com/miaowmiaow/app/navigation/AppNavGraph.kt) — intercepts `NavKey` in Expanded mode, forwards to `DetailPane`
- [MainScreen.kt](feature/home/impl/src/main/java/com/miaowmiaow/feature/home/ui/shell/MainScreen.kt) — three-layout dispatch + `DetailPane` routing

### Usage
```kotlin
val windowSizeClass = LocalWindowSizeClass.current
when (windowSizeClass.widthSizeClass) {
    WindowWidthSizeClass.Compact -> CompactLayout()
    WindowWidthSizeClass.Medium  -> MediumLayout()
    WindowWidthSizeClass.Expanded -> ExpandedLayout()
}
```

## Jetpack Compose

#### Less code
Using Compose instead of the traditional Android View system enables us to accomplish more with less code, leading to fewer lines of code needing testing and debugging, and lower likelihood of bugs occurring. This makes maintenance easier for reviewers and maintainers alike, reducing the amount of code that needs to be read, understood, approved, and maintained.

Composereflects a simpler concept in itslayout system,whereallcodeiswritten in one language and located within thesamefile,eliminating theneedfor back-and-forth switching between Kotlin andXML.

#### Intuitive
User's Question: Compose uses declarative APIs which mean that you only have to define the interface without worrying about how to implement each step.

By leveraging Compose, you can create smaller statelesscomponents that aren't attached to any particular activity or fragment.

In Compose, state is explicit and passed down tocomposable elements allowing them to maintain their integrity while being isolated from other parts of the app. When the statechanges, the UI updates automatically.

#### Mutually compatible
Compose is compatible with all your existing code: you can call Compose code from View or call View from Compose. Most commonly used libraries, such as Navigation, ViewModel, and Kotlin coroutine, are suitable for Compose, so you can start adopting them anytime, anywhere.

## UI state and events

- Use `StateFlow` for observable UI state. For one-off messages scoped to a screen, see the [diagnostics ViewModel](feature/diagnostics/impl/src/main/java/com/miaowmiaow/feature/diagnostics/ui/DiagnosticsViewModel.kt), which uses a `Channel` with `receiveAsFlow()`.
- Process-local session expiry uses a dedicated [`SessionExpiryNotifier`](core/domain/src/main/java/com/miaowmiaow/core/domain/session/SessionExpiryNotifier.kt). Its `SharedFlow` does not replay events or retain them across process restarts.

The [SharedFlowBus article](https://juejin.cn/post/7028067962200260615) is a historical example; this API is not available on the current branch.

## Image editor (core:image-editor + feature/picture)
[Build an image editor from scratch (long image support)](https://juejin.cn/post/7013274417766039560) (a Chinese article about an earlier implementation; the APIs have changed, so the examples below follow the current code)

### Screenshot display
| ![5.gif](https://raw.githubusercontent.com/miaowmiaow/fragmject/master/screenshot/5.webp) | ![6.gif](https://raw.githubusercontent.com/miaowmiaow/fragmject/master/screenshot/6.gif) | ![7.gif](https://raw.githubusercontent.com/miaowmiaow/fragmject/master/screenshot/7.gif) |
|-------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------|

### Module structure
- **`core:image-editor`**: the image editing engine, with no business dependencies.
  - Saving is handled by `ImageSaveCoordinator` + `ImageEditorSaveRunner`; business code goes through `ImageEditorSession`.
  - `ImageEditorSession` / `rememberImageEditorSession()`: the single entry point; it owns editor/crop state, saving, crop composition, sticker decoding and release.
  - `components`: Compose canvases. `ImageEditorCanvas` (graffiti / mosaic / sticker) and `ImageClipCanvas` (crop); their state comes from the session.
- **`feature/picture`**: screens and routes. `api` holds the routes (NavKey), `impl` holds the implementation.
  - Routes: `PictureSelectorNavKey` (selector), `PicturePreviewNavKey` (preview, multi-select), `PictureEditorNavKey(oldUriString)` (editor).
  - Screens: `PictureSelectorScreen`, `PictureEditorScreen`.
- Other features enter the picture flow through `PictureNavigator` in `core:navigation-contract`, and do not depend on `feature:picture:impl` directly.

```
core/image-editor/src/main/java/com/miaowmiaow/core/image/editor
├── ImageSaveCoordinator.kt   save rules (validation / encoding / persisting)
├── ImageEditorSaveRunner.kt  save orchestration (serialization / state / error mapping)
├── components                Compose canvases (editing / crop) and layers
└── model                     data models such as stickers and graffiti paths
```

### Editing tools
| Tool     | Mode                       | Notes                                                |
|----------|----------------------------|------------------------------------------------------|
| Graffiti | `ImageEditorMode.GRAFFITI` | Brush color can be set; supports undo                |
| Mosaic   | `ImageEditorMode.MOSAIC`   | Supports undo                                        |
| Sticker  | `ImageEditorMode.STICKER`  | Add and drag; drop on the bin to delete              |
| Crop     | `ImageClipCanvas`          | Rotate, reset, and save the area inside the crop box |

### Quick access (Compose)
```kotlin
val session = rememberImageEditorSession()

// 1. Set the base image (a path or a Uri, one of them)
LaunchedEffect(path) { session.setSource(path, null) }

// 2. Place the canvas
ImageEditorCanvas(state = session.editorState, modifier = Modifier.fillMaxSize())

// 3. Editing operations (commands go through editorState)
session.editorState.setMode(ImageEditorMode.GRAFFITI)
session.editorState.setGraffitiColor(android.graphics.Color.WHITE)
session.editorState.setSticker(StickerAttrs(bitmap))
session.editorState.graffitiUndo()
session.editorState.mosaicUndo()

// 4. Save: composition, encoding, persistence and duplicate-tap guarding are all inside the engine
session.saveEditor(
    onSuccess = { result -> /* result.path / result.uri */ },
    onError = { /* show a save failure */ },
)
```
As shown above:
1. `setSource(path, uri)` sets the base image; use a path or a Uri.
2. `editorState.setMode(mode)` switches the editing mode: graffiti, mosaic or sticker.
3. `editorState.setGraffitiColor(color)` sets the graffiti color, and `editorState.setSticker(StickerAttrs(bitmap))` adds a sticker.
4. `editorState.graffitiUndo()` and `editorState.mosaicUndo()` undo graffiti and mosaic respectively.
5. `session.saveEditor(...)` saves; `release()` runs automatically when the screen leaves composition.

#### Crop (Compose)
```kotlin
// Enter crop: the engine composes the full-size bitmap off the main thread; session.clipSource becomes non-null
session.requestClip()

if (session.clipSource != null) {
    ImageClipCanvas(state = session.clipState, modifier = Modifier.fillMaxSize())
    session.clipState.rotate()   // suspend, call it from a coroutine
    session.clipState.reset()
    session.saveClip(onSuccess = { /* on success */ }, onError = { /* on error */ })
    session.dismissClip()        // close crop and release the bitmap
}
```

#### Entering the picture flow
Inject `PictureNavigator` (from `core:navigation-contract`) in a feature and call:
```kotlin
pictureNavigator.openPictureSelector()
pictureNavigator.openPictureEditor(uriString)
```

## Calendar
![8.gif](https://raw.githubusercontent.com/miaowmiaow/fragmject/master/screenshot/8.gif)

#### Source location
```
└── feature
    └── demo
       └── impl
          └── ui
             └── calendar
                └── CalendarScreen.kt
```

#### Quick access
```
val calendarState = rememberCalendarState()
calendarState.addSchedule(text)

Calendar(
    state = calendarState,
    modifier = Modifier.padding(vertical = 15.dp),
    onSelectedDateChange = { y, m, d ->
        println("CalendarScreen: $y - $m - $d")
    }
)
```

## Main open-source libraries
- [coil-kt/coil](https://github.com/coil-kt/coil)
- [google/gson](https://github.com/google/gson)
- [square/okhttp](https://github.com/square/okhttp)
- [square/retrofit](https://github.com/square/retrofit)

## Gitee
- [fragmject](https://gitee.com/zhao.git/FragmentProject.git)

## About me
- QQ群 : 389499839
- JueJin：[miaowmiaow](https://juejin.cn/user/3342971112791422)

## Thanks
Thank you to all outstanding open source projects^_^

If you like it, I hope to give it to Star or Fork^_^

Thank you~~
