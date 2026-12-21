# Project Architecture & Coding Standards (`AGENTS.md`)

This repository is a modern Android application built with **Kotlin**, **Jetpack Compose**, **Coroutines/Flow**, and **MVVM + Unidirectional Data Flow (UDF)**. Every agent modifying or generating code in this project must strictly enforce these rules.

---

## 1. Layered Architecture (Clean MVVM + UDF)
Separate concerns strictly into three layers. Never allow UI composables to talk directly to Repositories, Room DAOs, or Network clients.

- **UI Layer (`ui/` or `feature/<name>/`):**
    - **Screen Composables (`*Screen.kt`):** Stateful entry points that collect state from the `ViewModel` via `collectAsStateWithLifecycle()` and forward events.
    - **Content Composables (`*Content.kt`):** Pure stateless functions receiving immutable `UiState` and emitting `UiEvent` callbacks.
    - **ViewModels (`*ViewModel.kt`):** Expose a single immutable `StateFlow<UiState>` and one-off events via `Channel`/`SharedFlow` (never `LiveData`). Handle business logic and launch coroutines in `viewModelScope`.
- **Domain Layer (`domain/` - optional for simple CRUD, mandatory for complex rules):**
    - Pure Kotlin classes (`UseCase`) with a single `suspend operator fun invoke(...)` method. Zero Android framework (`android.*`) imports allowed.
- **Data Layer (`data/`):**
    - **Repositories (`*Repository.kt` + `*RepositoryImpl.kt`):** Single source of truth. Expose `Flow<T>` for reactive streams and `suspend` functions for one-shot mutations. Switch dispatchers internally using injected `CoroutineDispatcher` (`Dispatchers.IO`), never hardcode dispatchers inside ViewModels.
    - **Local / Remote Sources:** Room DAOs (`@Dao`), DataStore, Retrofit/Ktor services, and Gemini SDK clients. Always map DTOs/Entities to clean Domain/UI models before crossing layer boundaries.

---

## 2. State Management (`StateFlow` & UDF)
- **Single UiState Pattern:** Group related screen properties into a single `@Immutable` `data class` or `sealed interface` (e.g., `PdfLoading`, `Success`, `Error`) rather than exposing multiple independent `StateFlow` properties.
- **State Updates:** Always update `MutableStateFlow` atomically using `.update { currentState -> ... }` instead of direct `.value = ...` assignment to prevent race conditions.
- **Lifecycle-Aware Collection:** Always collect flows in Compose using `collectAsStateWithLifecycle()`, never plain `collectAsState()`.
- **One-Time Effects (Navigation, Snackbars):** Use `Channel(Channel.BUFFERED)` exposed as `receiveAsFlow()` collected inside `LaunchedEffect`, or consume state-based events cleanly.

---

## 3. Dependency Injection (Hilt & Koin Rules)
Check `libs.versions.toml` / `build.gradle.kts` before generating DI code and follow whichever framework is configured in the project:

- **If Hilt is present (`dagger.hilt`):**
    - Annotate ViewModels with `@HiltViewModel` and `@Inject constructor(...)`.
    - Bind interfaces to implementations using `@Binds` inside `@Module` + `@InstallIn(SingletonComponent::class)` (prefer `@Binds` over `@Provides` for interface bindings).
    - Inject `CoroutineDispatcher` qualifiers (`@IoDispatcher`, `@DefaultDispatcher`) rather than hardcoding `Dispatchers.IO`.
    - Retrieve ViewModels in Compose using `hiltViewModel()`.
- **If Koin is present (`org.koin`):**
    - Define feature modules using `val featureModule = module { ... }` with `viewModelOf(::MyViewModel)` and `singleOf(::MyRepoImpl) { bind<MyRepo>() }`.
    - Retrieve ViewModels in Compose using `koinViewModel()`.
- **General DI Rule:** Never instantiate Repositories, UseCases, or Database clients manually inside ViewModels or Composables.

---

## 4. Error Handling & Resilience
- **No Uncaught Exceptions in UI:** Catch expected network, I/O, and parsing exceptions at the Repository or UseCase boundary and map them to typed domain errors or `Result<T>` / `UiState.Error`.
- **Cancellation Safety:** Never swallow `CancellationException` inside generic `catch (e: Exception)` blocks—always rethrow `CancellationException` (`if (e is CancellationException) throw e`).

---

## 5. R8, ProGuard & Build Hygiene
- **Serialization & Reflection Safety:** Any model serialized by Kotlinx Serialization, Gson, Retrofit, or Navigation Compose type-safe routes must be annotated with `@Serializable` (or `@Keep` if reflection is required) so R8 release builds do not strip fields.
- **Naming & Formatting:** Follow official Kotlin coding conventions (`ktlint` compatible), explicit visibility modifiers for public APIs, and trailing commas on multi-line parameter lists.

---

## 6. MVVM Reference Standard (`OrganizerScreen.kt` Model)
All feature screens in this project MUST follow `OrganizerScreen.kt` and `OrganizerViewModel.kt` as the gold standard for MVVM architecture:

- **ViewModel Responsibilities:**
  - File loading, background processing, PDF Engine calls (`PdfOrganizerEngine`, `ImageToPdfEngine`, `PdfSplitMergeEngine`), rotation, deletion, page sorting, file export, and error mapping MUST reside in `ViewModel`.
  - ViewModels expose `StateFlow<UiState>` for main UI states (`Idle`, `Loading`, `Loaded`, `Error`) and `StateFlow<ExportState>` for export flow (`Idle`, `Exporting`, `Success`, `Error`).
- **Composable Responsibilities:**
  - Screen Composables are purely reactive UI consumers using `collectAsStateWithLifecycle()`.
  - Transient UI state without data persistence (e.g., `var showNameDialog by remember { mutableStateOf(false) }`) remains inside Compose.
  - Operations like launching system launchers (`rememberLauncherForActivityResult`) pass Uri/data to ViewModel suspend functions via `scope.launch { viewModel.method(...) }`.

---

## 7. Common UI Components & Reuse Protocol
To enforce visual consistency and code maintainability, common UI patterns MUST be extracted into reusable components in `website.lamnd.docforgepdf.ui.common.*`:

- **Common Dialogs (`ui/common/dialog/`):**
  - `InputNameFileDialog`: Output file naming dialog with auto-focus and validation.
  - `AppExportSuccessDialog`: Standardized PDF export success dialog (shows file name, page count, file size, folder name, Share action, Open File action, Done action).
  - `AppExportingProgressDialog`: Standardized progress dialog while exporting/processing documents.
  - `AppConfirmDeleteDialog`: Standardized confirmation dialog for page/file deletion.
- **Common Buttons (`ui/common/button/`):**
  - `AppPrimaryButton`: Standard primary button (`RoundedCornerShape(14.dp)`, `FeatureTheme` primary color, icon + bold label).
  - `AppOutlinedButton`: Standard outlined secondary button.
  - `AppPickerButton`: Standard file/image picker CTA button.
  - `AppIconButton`: Standard action icon button.
- **Common Empty State (`ui/common/component/`):**
  - `AppEmptyState`: Standard placeholder UI container for screens when no file is selected.

---

## 8. Agent Workflow & Verification
1. **Inspect First:** Before creating new files, check `gradle/libs.versions.toml` and existing packages to match existing library versions, package structure, and DI setup (Hilt vs. Koin).
2. **Pair with UI Skill:** When tasks involve Compose screens or components, apply the rules from `.agents/skills/android-compose-ui/SKILL.md` alongside this architecture guide.
3. **Compile Check:** After editing Kotlin or Gradle files, verify changes with `./gradlew compileDebugKotlin` (or inspect IDE diagnostics) to ensure zero compilation or unresolved reference errors.
