package dev.jaysonguillen.opticbubbles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import dev.jaysonguillen.opticbubbles.data.DEFAULT_PASSING_MARK
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.jaysonguillen.opticbubbles.ui.BackHandler
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.flow.first
import dev.jaysonguillen.opticbubbles.di.ScannerQualifier
import dev.jaysonguillen.opticbubbles.di.appInject
import dev.jaysonguillen.opticbubbles.ui.AnalysisScreen
import dev.jaysonguillen.opticbubbles.ui.AssignScreen
import dev.jaysonguillen.opticbubbles.ui.StudentScreen
import dev.jaysonguillen.opticbubbles.ui.SheetSettingsScreen
import dev.jaysonguillen.opticbubbles.ui.LocalSheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.ui.LocalPassingMark
import dev.jaysonguillen.opticbubbles.ui.DataScreen
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import dev.jaysonguillen.opticbubbles.ui.NoDataTransfer
import dev.jaysonguillen.opticbubbles.ui.NameSheetDialog
import dev.jaysonguillen.opticbubbles.ui.GeneratorScreen
import dev.jaysonguillen.opticbubbles.ui.ScannerRequest
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import dev.jaysonguillen.opticbubbles.ui.ResultImageScreen
import dev.jaysonguillen.opticbubbles.ui.ReviewScreen
import dev.jaysonguillen.opticbubbles.ui.ScanCapture
import dev.jaysonguillen.opticbubbles.ui.ScanSetupScreen
import dev.jaysonguillen.opticbubbles.ui.ScannerScreen
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewScreen
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewer
import dev.jaysonguillen.opticbubbles.ui.KeyEditorScreen
import dev.jaysonguillen.opticbubbles.ui.SheetExporter
import dev.jaysonguillen.opticbubbles.ui.ClassScreen
import dev.jaysonguillen.opticbubbles.ui.BoardPresetEditorScreen
import dev.jaysonguillen.opticbubbles.ui.BoardPresetsScreen
import dev.jaysonguillen.opticbubbles.ui.ExamineeScreen
import dev.jaysonguillen.opticbubbles.ui.BoardExamScreen
import dev.jaysonguillen.opticbubbles.ui.BoardSetupScreen
import dev.jaysonguillen.opticbubbles.ui.BoardExamsScreen
import dev.jaysonguillen.opticbubbles.ui.SubjectScreen
import dev.jaysonguillen.opticbubbles.ui.SubjectsScreen

private sealed interface Screen {
    data object Subjects : Screen
    data object Generator : Screen
    data object Data : Screen
    data object SheetSettings : Screen
    data object BoardExams : Screen
    data object BoardSetup : Screen
    data object BoardPresets : Screen
    data class BoardPresetEditor(val id: Long?) : Screen
    data class BoardExam(val id: Long, val name: String) : Screen
    data class Examinee(val subjectId: Long, val studentId: Long) : Screen
    data class Student(val classId: Long, val studentId: Long, val name: String) : Screen
    /** [classId] null analyses every class of the subject together. */
    data class Analysis(val subjectId: Long, val classId: Long?, val keyId: Long) : Screen
    data class Subject(val id: Long, val name: String) : Screen
    data class Class(val subjectId: Long, val classId: Long, val subjectName: String, val className: String, val board: Boolean = false) : Screen
    data class KeyEditor(val subjectId: Long, val keyId: Long?, val board: Boolean = false) : Screen
    data class ScanSetup(val subjectId: Long, val classId: Long) : Screen
    /** [studentId] null scans a whole class in a batch, to be named afterwards. */
    data class Scan(val subjectId: Long, val classId: Long, val studentId: Long?, val keyId: Long) : Screen
    data class Assign(val classId: Long, val keyId: Long?) : Screen
    data class Review(val subjectId: Long, val classId: Long, val studentId: Long, val keyId: Long, val capture: ScanCapture) : Screen
    data class ResultImage(val resultId: Long, val title: String, val shareName: String, val keyId: Long, val answers: String, val studentName: String?) : Screen
    data class SheetPreview(val spec: SheetSpec, val fileName: String) : Screen
}

@Composable
fun App(
    /** A one-line note to show on the first screen, e.g. what a restore just did. */
    startMessage: String? = null,
) {
    // Provided by the platform app through Koin (see platformModule).
    val repo = appInject<Repository>()
    val exporter = appInject<SheetExporter>()
    val previewer = appInject<SheetPreviewer>()
    val scanner = appInject<ScannerScreen>(ScannerQualifier)
    val annotator = appInject<ResultAnnotator>()
    val transfer = appInject<DataTransfer>()
    val passingMark by remember { repo.passingMark() }.collectAsState(DEFAULT_PASSING_MARK)
    val sheetHeader by remember { repo.sheetHeader() }.collectAsState(SheetHeader())
    OpticTheme {
      CompositionLocalProvider(LocalPassingMark provides passingMark, LocalSheetHeader provides sheetHeader) {
      Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        var stack by remember { mutableStateOf<List<Screen>>(listOf(Screen.Subjects)) }
        // Live here so returning from the key editor or a scan lands on the same tab.
        var subjectTab by remember { mutableStateOf(0) }
        var classTab by remember { mutableStateOf(0) }
        var boardTab by remember { mutableStateOf(0) }
        var forward by remember { mutableStateOf(true) }
        // One-line confirmation shown on the subject screen after something is saved.
        var message by remember { mutableStateOf(startMessage) }
        // Sheets saved in the current whole-class batch, and how many of them were left to name later.
        var savedInBatch by remember { mutableStateOf(0) }
        var unnamedInBatch by remember { mutableStateOf(0) }
        fun push(s: Screen) { forward = true; stack = stack + s }
        fun pop() { if (stack.size > 1) { forward = false; stack = stack.dropLast(1) } }

        BackHandler(enabled = stack.size > 1) { pop() }

        AnimatedContent(
            targetState = stack.last(),
            transitionSpec = {
                // The camera is never cross-faded: two preview surfaces at once would fight over it.
                if (initialState is Screen.Scan || targetState is Screen.Scan) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (forward) {
                    (slideInHorizontally(tween(280)) { it / 6 } + fadeIn(tween(280))) togetherWith
                        (slideOutHorizontally(tween(280)) { -it / 10 } + fadeOut(tween(160)))
                } else {
                    (slideInHorizontally(tween(280)) { -it / 10 } + fadeIn(tween(280))) togetherWith
                        (slideOutHorizontally(tween(280)) { it / 6 } + fadeOut(tween(160)))
                }
            },
            label = "screen",
        ) { screen ->
        when (screen) {
            Screen.Subjects -> SubjectsScreen(
                repo,
                onOpen = { subjectTab = 0; push(Screen.Subject(it.id, it.name)) },
                onGenerator = { push(Screen.Generator) },
                onData = { push(Screen.Data) },
                onSheetSettings = { push(Screen.SheetSettings) },
                onBoardExams = { push(Screen.BoardExams) },
                backupOverdue = transfer.available && transfer.backupOverdue(),
                message = message, onMessageShown = { message = null },
            )
            Screen.Data -> DataScreen(transfer, onBack = ::pop)
            Screen.SheetSettings -> SheetSettingsScreen(repo, onBack = ::pop)
            Screen.BoardExams -> BoardExamsScreen(repo, onOpen = { boardTab = 0; push(Screen.BoardExam(it.id, it.name)) }, onNew = { push(Screen.BoardSetup) }, onBack = ::pop)
            Screen.BoardPresets -> BoardPresetsScreen(repo, onEdit = { push(Screen.BoardPresetEditor(it)) }, onBack = ::pop)
            is Screen.BoardPresetEditor -> BoardPresetEditorScreen(repo, screen.id, onBack = ::pop)
            Screen.BoardSetup -> BoardSetupScreen(
                repo,
                onManagePresets = { push(Screen.BoardPresets) },
                // The new exam replaces the setup screen, so back from it returns to the list.
                onCreated = { id, name -> boardTab = 1; forward = true; stack = stack.dropLast(1) + Screen.BoardExam(id, name) },
                onBack = ::pop,
            )
            is Screen.BoardExam -> BoardExamScreen(
                repo, screen.id, screen.name, boardTab, { boardTab = it },
                onBack = ::pop,
                onOpenBatch = { classTab = 0; push(Screen.Class(screen.id, it.id, screen.name, it.name, board = true)) },
                onEditPart = { push(Screen.KeyEditor(screen.id, it, board = true)) },
                onPreviewSheet = { push(Screen.SheetPreview(it.spec, it.name)) },
                onOpenExaminee = { push(Screen.Examinee(screen.id, it.id)) },
                transfer = transfer,
            )
            is Screen.Examinee -> ExamineeScreen(repo, screen.subjectId, screen.studentId, onBack = ::pop)
            is Screen.Student -> StudentScreen(
                repo, screen.classId, screen.studentId, screen.name,
                onOpenResult = {
                    val shareName = "${it.studentName}-${it.keyName}-${it.score}of${it.total}".replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
                    push(Screen.ResultImage(it.id, "${it.studentName} · ${it.score}/${it.total}", shareName, it.keyId, it.answers, it.studentName))
                },
                onBack = ::pop,
            )
            is Screen.Analysis -> AnalysisScreen(repo, screen.subjectId, screen.classId, screen.keyId, onBack = ::pop)
            Screen.Generator -> GeneratorScreen(exporter, onPreview = { spec, name -> push(Screen.SheetPreview(spec, name)) }, onSettings = { push(Screen.SheetSettings) }, onBack = ::pop)
            is Screen.Subject -> SubjectScreen(
                repo, screen.id, screen.name, subjectTab, { subjectTab = it },
                onBack = ::pop,
                onOpenClass = { classTab = 0; push(Screen.Class(screen.id, it.id, screen.name, it.name)) },
                onEditKey = { push(Screen.KeyEditor(screen.id, it)) },
                onPreviewSheet = { push(Screen.SheetPreview(it.spec, it.name)) },
                message = message, onMessageShown = { message = null },
            )
            is Screen.Class -> ClassScreen(
                repo, screen.subjectId, screen.classId, screen.subjectName, screen.className, classTab, { classTab = it },
                onBack = ::pop,
                onScan = { push(Screen.ScanSetup(screen.subjectId, screen.classId)) },
                message = message, onMessageShown = { message = null },
                onAssign = { push(Screen.Assign(screen.classId, it)) },
                onAnalysis = { push(Screen.Analysis(screen.subjectId, screen.classId, it)) },
                onOpenStudent = { if (screen.board) push(Screen.Examinee(screen.subjectId, it.id)) else push(Screen.Student(screen.classId, it.id, it.name)) },
                transfer = transfer,
                board = screen.board,
                onOpenResult = {
                    val shareName = "${it.studentName}-${it.keyName}-${it.score}of${it.total}".replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
                    push(Screen.ResultImage(it.id, "${it.studentName} · ${it.score}/${it.total}", shareName, it.keyId, it.answers, it.studentName))
                },
            )
            is Screen.KeyEditor -> KeyEditorScreen(
                repo, screen.subjectId, screen.keyId, exporter, board = screen.board,
                onPreview = { spec, name -> push(Screen.SheetPreview(spec, name)) },
                onClose = ::pop,
            )
            is Screen.SheetPreview -> SheetPreviewScreen(screen.spec, screen.fileName, previewer, exporter, onBack = ::pop)
            is Screen.ScanSetup -> ScanSetupScreen(
                repo, screen.subjectId, screen.classId,
                onStart = { student, key -> savedInBatch = 0; unnamedInBatch = 0; push(Screen.Scan(screen.subjectId, screen.classId, student, key)) },
                onBack = ::pop,
            )
            is Screen.Scan -> {
                val key by produceState<AnswerKey?>(null, screen.keyId) { value = repo.key(screen.keyId).first() }
                val subjectKeys by produceState<List<AnswerKey>>(emptyList(), screen.subjectId) { value = repo.keys(screen.subjectId).first() }
                key?.let { k ->
                    val student = screen.studentId
                    scanner(
                        ScannerRequest(
                            key = k,
                            keys = subjectKeys,
                            onUseKey = { other -> stack = stack.dropLast(1) + Screen.Scan(screen.subjectId, screen.classId, screen.studentId, other.id) },
                            batch = student == null,
                            onCapture = { capture ->
                                if (student != null) stack = stack.dropLast(1) + Screen.Review(screen.subjectId, screen.classId, student, screen.keyId, capture)
                            },
                            naming = { capture, scanNo, onChosen, onRescan ->
                                NameSheetDialog(repo, screen.classId, k, capture, scanNo, onChosen, onRescan)
                            },
                            onSaveSheet = { capture, scanNo, studentId ->
                                // A sheet that can't be drawn on still saves its score.
                                val image = runCatching { annotator.annotate(k, capture.answers, capture.pages, capture.doubtful) }.getOrNull()
                                repo.saveResult(screen.classId, studentId, k, capture.answers, image, capture.nameImage, scanNo)
                                savedInBatch += 1
                                if (studentId == null) unnamedInBatch += 1
                            },
                            // Back and done both land on the subject. Sheets left to name later go to the naming screen first.
                            onFinish = {
                                classTab = 1
                                val keep = stack.dropLastWhile { it !is Screen.Class }
                                if (unnamedInBatch > 0) {
                                    stack = keep + Screen.Assign(screen.classId, screen.keyId)
                                } else {
                                    message = "$savedInBatch score${if (savedInBatch == 1) "" else "s"} saved"
                                    stack = keep
                                }
                            },
                            onClose = ::pop,
                        ),
                    )
                }
            }
            is Screen.Assign -> AssignScreen(repo, screen.classId, screen.keyId, onDone = { classTab = 1; pop() })
            is Screen.ResultImage -> ResultImageScreen(repo, screen.resultId, screen.title, screen.shareName, screen.keyId, screen.answers, screen.studentName, transfer, onBack = ::pop)
            is Screen.Review -> ReviewScreen(
                repo, screen.classId, screen.studentId, screen.keyId, screen.capture, annotator,
                onSaved = {
                    message = "Score saved"
                    classTab = 1
                    stack = stack.dropLastWhile { it !is Screen.Class }
                },
                onRescan = { stack = stack.dropLast(1) + Screen.Scan(screen.subjectId, screen.classId, screen.studentId, screen.keyId) },
                onBack = ::pop,
            )
        }
        }
      }
      }
    }
}
