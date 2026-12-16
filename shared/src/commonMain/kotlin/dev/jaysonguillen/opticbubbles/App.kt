package dev.jaysonguillen.opticbubbles

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.DEFAULT_PASSING_MARK
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.di.ScannerQualifier
import dev.jaysonguillen.opticbubbles.di.appInject
import dev.jaysonguillen.opticbubbles.navigation.AnalysisRoute
import dev.jaysonguillen.opticbubbles.navigation.AssignRoute
import dev.jaysonguillen.opticbubbles.navigation.BoardExamRoute
import dev.jaysonguillen.opticbubbles.navigation.BoardExamsRoute
import dev.jaysonguillen.opticbubbles.navigation.BoardPresetEditorRoute
import dev.jaysonguillen.opticbubbles.navigation.BoardPresetsRoute
import dev.jaysonguillen.opticbubbles.navigation.BoardSetupRoute
import dev.jaysonguillen.opticbubbles.navigation.ClassRoute
import dev.jaysonguillen.opticbubbles.navigation.AccountRoute
import dev.jaysonguillen.opticbubbles.network.Access
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.SessionState
import dev.jaysonguillen.opticbubbles.network.access
import dev.jaysonguillen.opticbubbles.ui.BlockedHost
import dev.jaysonguillen.opticbubbles.ui.SignInHost
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import dev.jaysonguillen.opticbubbles.ui.LocalAppActive
import dev.jaysonguillen.opticbubbles.ui.LocalPermissions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import dev.jaysonguillen.opticbubbles.ui.ScanUploader
import dev.jaysonguillen.opticbubbles.ui.KeyPublisher
import dev.jaysonguillen.opticbubbles.ui.SchoolDownload
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlin.time.Clock
import dev.jaysonguillen.opticbubbles.ui.AccountHost
import dev.jaysonguillen.opticbubbles.navigation.StudentLinksRoute
import dev.jaysonguillen.opticbubbles.ui.FacultyStudentLinksHost
import dev.jaysonguillen.opticbubbles.navigation.PeopleRoute
import dev.jaysonguillen.opticbubbles.navigation.PermissionsRoute
import dev.jaysonguillen.opticbubbles.navigation.SchoolRoute
import dev.jaysonguillen.opticbubbles.ui.AdminPeopleHost
import dev.jaysonguillen.opticbubbles.ui.SuperadminPermissionsHost
import dev.jaysonguillen.opticbubbles.ui.SchoolApi
import dev.jaysonguillen.opticbubbles.ui.SchoolArea
import dev.jaysonguillen.opticbubbles.ui.AdminToolsHubHost
import dev.jaysonguillen.opticbubbles.ui.FacultyToolsHubHost
import dev.jaysonguillen.opticbubbles.ui.SuperadminToolsHubHost
import dev.jaysonguillen.opticbubbles.ui.areasFor
import dev.jaysonguillen.opticbubbles.ui.AdminTeachingHost
import dev.jaysonguillen.opticbubbles.ui.AdminCorrectionsHost
import dev.jaysonguillen.opticbubbles.ui.FacultyReleaseHost
import dev.jaysonguillen.opticbubbles.ui.FacultyRecheckHost
import dev.jaysonguillen.opticbubbles.ui.SuperadminCalendarHost
import dev.jaysonguillen.opticbubbles.ui.SuperadminAuditHost
import dev.jaysonguillen.opticbubbles.navigation.TeachingRoute
import dev.jaysonguillen.opticbubbles.navigation.CorrectionsRoute
import dev.jaysonguillen.opticbubbles.navigation.ReleasesRoute
import dev.jaysonguillen.opticbubbles.navigation.FacultyFeaturesRoute
import dev.jaysonguillen.opticbubbles.navigation.PassingRatesRoute
import dev.jaysonguillen.opticbubbles.navigation.BoardRulesRoute
import dev.jaysonguillen.opticbubbles.navigation.OverridesRoute
import dev.jaysonguillen.opticbubbles.navigation.DepartmentsRoute
import dev.jaysonguillen.opticbubbles.ui.AdminDepartmentsHost
import dev.jaysonguillen.opticbubbles.navigation.AssessmentsRoute
import dev.jaysonguillen.opticbubbles.navigation.QuestionnairesRoute
import dev.jaysonguillen.opticbubbles.ui.FacultyQuestionnairesHost
import dev.jaysonguillen.opticbubbles.navigation.AssessmentRoomRoute
import dev.jaysonguillen.opticbubbles.navigation.QuestionnaireRoute
import dev.jaysonguillen.opticbubbles.ui.FacultyAssessmentsHost
import dev.jaysonguillen.opticbubbles.ui.FacultyAssessmentRoomHost
import dev.jaysonguillen.opticbubbles.ui.FacultyQuestionnaireHost
import dev.jaysonguillen.opticbubbles.ui.FacultyQuestionnairePictureFetcher
import dev.jaysonguillen.opticbubbles.ui.SuperadminOverridesHost
import dev.jaysonguillen.opticbubbles.navigation.SuperadminHomeRoute
import dev.jaysonguillen.opticbubbles.navigation.AdminHomeRoute
import dev.jaysonguillen.opticbubbles.ui.AdminHomeHost
import dev.jaysonguillen.opticbubbles.ui.SuperadminHomeHost
import dev.jaysonguillen.opticbubbles.ui.AdminPassingRatesHost
import dev.jaysonguillen.opticbubbles.ui.AdminBoardRulesHost
import dev.jaysonguillen.opticbubbles.ui.AdminFacultyFeaturesHost
import dev.jaysonguillen.opticbubbles.navigation.RechecksRoute
import dev.jaysonguillen.opticbubbles.navigation.CalendarRoute
import dev.jaysonguillen.opticbubbles.navigation.AuditRoute
import dev.jaysonguillen.opticbubbles.navigation.ExamineeRoute
import dev.jaysonguillen.opticbubbles.navigation.GeneratorRoute
import dev.jaysonguillen.opticbubbles.navigation.KeyEditorRoute
import dev.jaysonguillen.opticbubbles.navigation.ResultImageRoute
import dev.jaysonguillen.opticbubbles.navigation.ReviewRoute
import dev.jaysonguillen.opticbubbles.navigation.ScanRoute
import dev.jaysonguillen.opticbubbles.navigation.AnswerKeysRoute
import dev.jaysonguillen.opticbubbles.navigation.CheckExamsRoute
import dev.jaysonguillen.opticbubbles.navigation.SheetPreviewRoute
import dev.jaysonguillen.opticbubbles.navigation.SheetSettingsRoute
import dev.jaysonguillen.opticbubbles.navigation.StudentRoute
import dev.jaysonguillen.opticbubbles.navigation.ClassRankingRoute
import dev.jaysonguillen.opticbubbles.navigation.ClassesRoute
import dev.jaysonguillen.opticbubbles.navigation.SubjectsRoute
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.AnalysisHost
import dev.jaysonguillen.opticbubbles.ui.SheetAssignHost
import dev.jaysonguillen.opticbubbles.ui.BoardExamHost
import dev.jaysonguillen.opticbubbles.ui.BoardExamsHost
import dev.jaysonguillen.opticbubbles.ui.BoardPresetEditorHost
import dev.jaysonguillen.opticbubbles.ui.BoardPresetsHost
import dev.jaysonguillen.opticbubbles.ui.BoardSetupHost
import dev.jaysonguillen.opticbubbles.ui.ClassHost
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import dev.jaysonguillen.opticbubbles.ui.ExamineeHost
import dev.jaysonguillen.opticbubbles.ui.GeneratorHost
import dev.jaysonguillen.opticbubbles.ui.KeyEditorHost
import dev.jaysonguillen.opticbubbles.ui.LocalPassingMark
import dev.jaysonguillen.opticbubbles.ui.LocalSheetHeader
import dev.jaysonguillen.opticbubbles.ui.NameSheetHost
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import dev.jaysonguillen.opticbubbles.ui.ResultImageHost
import dev.jaysonguillen.opticbubbles.ui.ScanReviewHost
import dev.jaysonguillen.opticbubbles.ui.ScanCapture
import dev.jaysonguillen.opticbubbles.ui.AnswerKeysLibraryHost
import dev.jaysonguillen.opticbubbles.ui.CheckExamsHost
import dev.jaysonguillen.opticbubbles.ui.ScannerRequest
import dev.jaysonguillen.opticbubbles.ui.ScannerScreen
import dev.jaysonguillen.opticbubbles.ui.SheetExporter
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewScreen
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewer
import dev.jaysonguillen.opticbubbles.ui.keyAnswersText
import dev.jaysonguillen.opticbubbles.ui.keyShading
import dev.jaysonguillen.opticbubbles.ui.KeyFacultyAccess
import dev.jaysonguillen.opticbubbles.ui.SchoolKeyEdit
import dev.jaysonguillen.opticbubbles.ui.Capabilities
import dev.jaysonguillen.opticbubbles.ui.SheetSettingsHost
import dev.jaysonguillen.opticbubbles.ui.StudentHost
import dev.jaysonguillen.opticbubbles.ui.ClassRankingHost
import dev.jaysonguillen.opticbubbles.ui.ClassesLibraryHost
import dev.jaysonguillen.opticbubbles.ui.HomeRankingSize
import dev.jaysonguillen.opticbubbles.ui.SubjectsHost
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlinx.coroutines.flow.first

private const val SLIDE_MS = 280

/** The camera is never cross-faded or slid: two preview surfaces at once would fight over it. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.cameraInvolved() =
    initialState.destination.hasRoute<ScanRoute>() || targetState.destination.hasRoute<ScanRoute>()

/** The file name a shared result picture is given: the student, the key and the score, with anything odd turned into dashes. */
private fun shareNameFor(studentName: String?, keyName: String?, score: Int, total: Int) =
    "$studentName-$keyName-${score}of$total".replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')

private const val POLICY_REFRESH_MILLIS = 15 * 60 * 1000L

@Composable
fun App(
    /** False while the app isn't on screen (a minimized window, an app in the background): screens that keep asking the server for fresh information pause. */
    active: Boolean = true,
) {
    // Provided by the platform app through Koin (see platformModule).
    val repo = appInject<Repository>()
    val exporter = appInject<SheetExporter>()
    val previewer = appInject<SheetPreviewer>()
    val scanner = appInject<ScannerScreen>(ScannerQualifier)
    val annotator = appInject<ResultAnnotator>()
    val transfer = appInject<DataTransfer>()
    val session = appInject<SessionManager>()
    val sessionState by session.state.collectAsState()
    val appScope = rememberCoroutineScope()
    val restored by session.restored.collectAsState()
    val now by produceState(Clock.System.now()) { while (true) { delay(60_000); value = Clock.System.now() } }
    val access = remember(sessionState, now) { sessionState.access(now) }
    val role = (sessionState as? SessionState.SignedIn)?.account?.user?.role
    val permissions = remember(access, role) { policyPermissions(access, role) }
    // The role decides which school tools exist at all: faculty have none, an admin has the people, a superadmin the people and the permissions.
    val schoolAreas = if (access is Access.Allowed && role != null) areasFor(role) { capability -> permissions.allows(capability) } else emptyList()
    val schoolRole = role?.takeIf { schoolAreas.isNotEmpty() }
    val schoolApi = remember(session) { SchoolApi(session) }
    // While signed in, ask the server now and then, so a change the school makes reaches this device without a restart.
    val signedIn = sessionState is SessionState.SignedIn
    LaunchedEffect(signedIn) {
        while (signedIn) {
            delay(POLICY_REFRESH_MILLIS)
            try { session.refreshAccount() } catch (cancelled: CancellationException) { throw cancelled } catch (offline: Exception) { }
        }
    }
    // Scans made from the school's answer keys go to the school on their own: as soon as one is saved, and again every minute while any are waiting.
    val sending = access is Access.Allowed
    LaunchedEffect(sending, repo) {
        if (!sending) return@LaunchedEffect
        val everyMinute = flow { while (true) { emit(Unit); delay(60_000) } }
        combine(repo.uploadCounts(), everyMinute) { counts, _ -> counts }.collect { counts ->
            if (counts.waiting > 0) ScanUploader(session, repo).run()
        }
    }
    // The school's classes, students and answer keys come down on their own: right after signing in, and again every minute, so what an admin changes
    // shows up without anyone pressing anything. A failure (no connection) just waits for the next minute.
    LaunchedEffect(sending, repo) {
        if (!sending) return@LaunchedEffect
        while (true) {
            try { SchoolDownload(session, repo).run() } catch (cancelled: CancellationException) { throw cancelled } catch (offline: Exception) { }
            delay(60_000)
        }
    }
    val passingMark by remember { repo.passingMark() }.collectAsState(DEFAULT_PASSING_MARK)
    val sheetHeader by remember { repo.sheetHeader() }.collectAsState(SheetHeader())
    OpticTheme {
        CompositionLocalProvider(LocalPassingMark provides passingMark, LocalSheetHeader provides sheetHeader, LocalPermissions provides permissions, LocalAppActive provides active) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                // Nothing in the app works without a school account, so the sign-in comes first.
                if (!restored) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    return@Surface
                }
                if (sessionState is SessionState.SignedOut) {
                    SignInHost(session)
                    return@Surface
                }
                if (access is Access.Blocked) {
                    BlockedHost(access.reason, session)
                    return@Surface
                }
                val navController = rememberNavController()
                // Live here so returning from the key editor or a scan lands on the same tab.
                var classTab by remember { mutableStateOf(0) }
                var boardTab by remember { mutableStateOf(0) }
                // One-line confirmation shown on the subject screen after something is saved.
                var message by remember { mutableStateOf<String?>(null) }
                // Sheets saved in the current whole-class batch, and how many of them were left to name later.
                var savedInBatch by remember { mutableStateOf(0) }
                var unnamedInBatch by remember { mutableStateOf(0) }
                // The scan being reviewed: its page pictures are too big to travel in a route.
                var reviewCapture by remember { mutableStateOf<ScanCapture?>(null) }

                fun push(route: Any) = navController.navigate(route)
                fun pop() { if (navController.previousBackStackEntry != null) navController.popBackStack() }

                /** Puts [route] where the screen on top is, so Back skips over the screen it replaced. */
                fun replaceTop(route: Any) {
                    val current = navController.currentBackStackEntry?.destination?.id
                    navController.navigate(route) { if (current != null) popUpTo(current) { inclusive = true } }
                }

                /** Back to the class screen, closing whatever was opened on top of it. */
                fun backToClass() { if (!navController.popBackStack<ClassRoute>(inclusive = false)) navController.popBackStack<CheckExamsRoute>(inclusive = false) }

                NavHost(
                    navController,
                    // The superadmin runs the school and does not teach: their home is the control centre, not the subjects list.
                    startDestination = when (schoolRole) { "superadmin" -> SuperadminHomeRoute; "admin" -> AdminHomeRoute; else -> SubjectsRoute },
                    enterTransition = { if (cameraInvolved()) EnterTransition.None else slideInHorizontally(tween(SLIDE_MS)) { it / 6 } + fadeIn(tween(SLIDE_MS)) },
                    exitTransition = { if (cameraInvolved()) ExitTransition.None else slideOutHorizontally(tween(SLIDE_MS)) { -it / 10 } + fadeOut(tween(160)) },
                    popEnterTransition = { if (cameraInvolved()) EnterTransition.None else slideInHorizontally(tween(SLIDE_MS)) { -it / 10 } + fadeIn(tween(SLIDE_MS)) },
                    popExitTransition = { if (cameraInvolved()) ExitTransition.None else slideOutHorizontally(tween(SLIDE_MS)) { it / 6 } + fadeOut(tween(160)) },
                ) {
                    composable<SuperadminHomeRoute> {
                        SuperadminHomeHost(
                            schoolApi, schoolAreas, (sessionState as? SessionState.SignedIn)?.account?.school?.name ?: "School",
                            onOpen = { area -> push(routeOf(area)) }, onAccount = { push(AccountRoute) },
                        )
                    }
                    composable<AdminHomeRoute> {
                        AdminHomeHost(
                            schoolApi, schoolAreas, (sessionState as? SessionState.SignedIn)?.account?.school?.name ?: "School",
                            onOpen = { area -> push(routeOf(area)) }, onAccount = { push(AccountRoute) },
                        )
                    }
                    composable<SubjectsRoute> {
                        SubjectsHost(
                            repo,
                            onCheckExams = { push(CheckExamsRoute()) },
                            onTools = { push(SchoolRoute) },
                            onAccount = { push(AccountRoute) },
                            onSheetSettings = { push(SheetSettingsRoute) },
                            onOpenClass = { subjectId, classId, subjectName, className -> classTab = 0; push(ClassRoute(subjectId, classId, subjectName, className)) },
                            onViewRanking = { ranking -> push(ClassRankingRoute(ranking.subjectId, ranking.classId, ranking.subjectName, ranking.className)) },
                            message = message, onMessageShown = { message = null },
                        )
                    }
                    composable<ClassRankingRoute> { entry ->
                        val route = entry.toRoute<ClassRankingRoute>()
                        ClassRankingHost(
                            repo, route.subjectId, route.classId, route.subjectName, route.className,
                            initialSize = HomeRankingSize.Top10,
                            onExport = if (transfer.available) ({ fileName, csv -> transfer.shareText(fileName, "text/csv", csv) }) else null,
                            onViewScores = { studentId, name -> push(StudentRoute(route.classId, studentId, name)) },
                            onBack = ::pop,
                        )
                    }
                    composable<ClassesRoute> {
                        ClassesLibraryHost(
                            repo,
                            onOpenClass = { classTab = 0; push(ClassRoute(it.subjectId, it.classId, it.subjectName, it.className)) },
                            onBack = ::pop,
                        )
                    }
                    composable<SchoolRoute> {
                        val role = schoolRole ?: ""
                        val schoolName = (sessionState as? SessionState.SignedIn)?.account?.school?.name ?: "School"
                        val openArea: (SchoolArea) -> Unit = { area -> push(routeOf(area)) }
                        // One hub for each role, so what a teacher, an admin and the superadmin see is named and built for that role.
                        when (role) {
                            "superadmin" -> SuperadminToolsHubHost(schoolApi, schoolAreas, schoolName, openArea, onBack = ::pop)
                            "admin" -> AdminToolsHubHost(schoolApi, schoolAreas, schoolName, openArea, onBack = ::pop)
                            else -> FacultyToolsHubHost(schoolApi, schoolAreas, schoolName, openArea, onBack = ::pop)
                        }
                    }
                    composable<PeopleRoute> { AdminPeopleHost(schoolApi, schoolRole ?: "", (sessionState as? SessionState.SignedIn)?.account?.user?.id ?: "", onBack = ::pop) }
                    composable<PassingRatesRoute> { AdminPassingRatesHost(schoolApi, onBack = ::pop) }
                    composable<AssessmentsRoute> {
                        FacultyAssessmentsHost(
                            schoolApi,
                            onOpenRoom = { id, title -> push(AssessmentRoomRoute(id, title)) },
                            onOpenQuestionnaire = { keyId, keyName -> push(QuestionnaireRoute(keyId, keyName)) },
                            onBack = ::pop,
                        )
                    }
                    composable<QuestionnairesRoute> {
                        FacultyQuestionnairesHost(schoolApi, onOpenQuestionnaire = { keyId, keyName -> push(QuestionnaireRoute(keyId, keyName)) }, onBack = ::pop)
                    }
                    composable<AssessmentRoomRoute> { entry ->
                        val route = entry.toRoute<AssessmentRoomRoute>()
                        FacultyAssessmentRoomHost(schoolApi, route.id, route.title, onBack = ::pop)
                    }
                    composable<QuestionnaireRoute> { entry ->
                        val route = entry.toRoute<QuestionnaireRoute>()
                        // Pictures are fetched with the signed-in session, so they never need a public address.
                        val fetcher = remember(session) { FacultyQuestionnairePictureFetcher { imageId -> runCatching { session.getBytes("/v1/assessment-images/$imageId") }.getOrNull() } }
                        FacultyQuestionnaireHost(schoolApi, route.keyId, route.keyName, onBack = ::pop, fetchPicture = fetcher)
                    }
                    composable<DepartmentsRoute> { AdminDepartmentsHost(schoolApi, schoolRole ?: "", onBack = ::pop) }
                    composable<OverridesRoute> { SuperadminOverridesHost(schoolApi, onBack = ::pop) }
                    composable<BoardRulesRoute> { AdminBoardRulesHost(schoolApi, onBack = ::pop) }
                    composable<FacultyFeaturesRoute> { AdminFacultyFeaturesHost(schoolApi, onBack = ::pop) }
                    composable<TeachingRoute> { AdminTeachingHost(schoolApi, onBack = ::pop) }
                    composable<CorrectionsRoute> { AdminCorrectionsHost(schoolApi, onBack = ::pop) }
                    composable<ReleasesRoute> { FacultyReleaseHost(schoolApi, onBack = ::pop) }
                    composable<RechecksRoute> { FacultyRecheckHost(schoolApi, canChangeRules = schoolRole == "admin" || schoolRole == "superadmin", onBack = ::pop) }
                    composable<CalendarRoute> { SuperadminCalendarHost(schoolApi, onBack = ::pop) }
                    composable<AuditRoute> { SuperadminAuditHost(schoolApi, onBack = ::pop) }
                    composable<StudentLinksRoute> { FacultyStudentLinksHost(schoolApi, onBack = ::pop) }
                    composable<PermissionsRoute> { SuperadminPermissionsHost(schoolApi, onBack = ::pop) }
                    composable<AccountRoute> { AccountHost(session, repo, onBack = ::pop) }
                    composable<SheetSettingsRoute> { SheetSettingsHost(repo, onBack = ::pop) }
                    composable<BoardExamsRoute> {
                        BoardExamsHost(repo, onOpen = { boardTab = 0; push(BoardExamRoute(it.id, it.name)) }, onNew = { push(BoardSetupRoute) }, onBack = ::pop)
                    }
                    composable<BoardPresetsRoute> {
                        BoardPresetsHost(repo, onEdit = { push(BoardPresetEditorRoute(it)) }, onBack = ::pop)
                    }
                    composable<BoardPresetEditorRoute> { entry ->
                        BoardPresetEditorHost(repo, entry.toRoute<BoardPresetEditorRoute>().id, onBack = ::pop)
                    }
                    composable<BoardSetupRoute> {
                        BoardSetupHost(
                            repo,
                            onManagePresets = { push(BoardPresetsRoute) },
                            // The new exam replaces the setup screen, so back from it returns to the list.
                            onCreated = { id, name ->
                                boardTab = 1
                                navController.navigate(BoardExamRoute(id, name)) { popUpTo<BoardSetupRoute> { inclusive = true } }
                            },
                            onBack = ::pop,
                        )
                    }
                    composable<BoardExamRoute> { entry ->
                        val route = entry.toRoute<BoardExamRoute>()
                        BoardExamHost(
                            repo, route.id, route.name, boardTab, { boardTab = it },
                            onBack = ::pop,
                            onOpenBatch = { classTab = 0; push(ClassRoute(route.id, it.id, route.name, it.name, board = true)) },
                            onEditPart = { push(KeyEditorRoute(route.id, it, board = true)) },
                            onPreviewSheet = { push(SheetPreviewRoute(it.spec.questions, it.spec.choices, it.name, keyAnswersText(AnswerKey.decode(it.answers, it.alsoAccept)))) },
                            onOpenExaminee = { push(ExamineeRoute(route.id, it.id)) },
                            transfer = transfer,
                        )
                    }
                    composable<ExamineeRoute> { entry ->
                        val route = entry.toRoute<ExamineeRoute>()
                        ExamineeHost(repo, route.subjectId, route.studentId, onBack = ::pop)
                    }
                    composable<StudentRoute> { entry ->
                        val route = entry.toRoute<StudentRoute>()
                        StudentHost(
                            repo, route.classId, route.studentId, route.name,
                            onOpenResult = {
                                push(ResultImageRoute(it.id, "${it.studentName} · ${it.score}/${it.total}", shareNameFor(it.studentName, it.keyName, it.score, it.total), it.keyId, it.answers, it.studentName, it.source == ScanSource.Online))
                            },
                            onBack = ::pop,
                        )
                    }
                    composable<AnalysisRoute> { entry ->
                        val route = entry.toRoute<AnalysisRoute>()
                        AnalysisHost(repo, route.subjectId, route.classId, route.keyId, onBack = ::pop)
                    }
                    composable<GeneratorRoute> {
                        GeneratorHost(exporter, onPreview = { spec, name -> push(SheetPreviewRoute(spec.questions, spec.choices, name)) }, onSettings = { push(SheetSettingsRoute) }, onBack = ::pop)
                    }
                    composable<ClassRoute> { entry ->
                        val route = entry.toRoute<ClassRoute>()
                        ClassHost(
                            repo, route.subjectId, route.classId, route.subjectName, route.className, classTab, { classTab = it },
                            onBack = ::pop,
                            message = message, onMessageShown = { message = null },
                            onAssign = { push(AssignRoute(route.classId, it)) },
                            onAnalysis = { push(AnalysisRoute(route.subjectId, route.classId, it)) },
                            onOpenStudent = { if (route.board) push(ExamineeRoute(route.subjectId, it.id)) else push(StudentRoute(route.classId, it.id, it.name)) },
                            transfer = transfer,
                            board = route.board,
                            onOpenResult = {
                                push(ResultImageRoute(it.id, "${it.studentName} · ${it.score}/${it.total}", shareNameFor(it.studentName, it.keyName, it.score, it.total), it.keyId, it.answers, it.studentName, it.source == ScanSource.Online))
                            },
                        )
                    }
                    composable<KeyEditorRoute> { entry ->
                        val route = entry.toRoute<KeyEditorRoute>()
                        // The school's server owns its answer keys: one that came from it (or was sent to it) is only looked at here, and a new one is sent on saving.
                        val schoolKey = route.keyId != null && !route.board && repo.isSchoolKey(route.keyId)
                        // Whether this faculty member may change the key (null while the school hasn't answered: what is known stands).
                        val canChange by produceState<Boolean?>(null, route.keyId, role) {
                            value = if (schoolKey && route.keyId != null && role == "faculty") KeyPublisher(session, repo).canChange(route.keyId) else null
                        }
                        KeyEditorHost(
                            repo, route.subjectId, route.keyId, exporter, board = route.board,
                            onPreview = { spec, name, answers -> push(SheetPreviewRoute(spec.questions, spec.choices, name, answers)) },
                            onClose = ::pop,
                            // The faculty own the school's keys: the one who made a key (and anyone an admin names for it) changes it, and the school records every change.
                            // Admins and the superadmin only look at a key, read its history and choose who may change it.
                            lockedReason = when {
                                !schoolKey -> null
                                role == "admin" || role == "superadmin" -> "Admins look at answer keys; the faculty who made a key are the ones who change it. You can read its history and choose who else may change it."
                                !permissions.allows(Capabilities.MANAGE_KEYS) -> "Your school hasn't let you change answer keys."
                                canChange == false -> "Only the faculty who made this key, and anyone an admin names for it, can change it. Ask your admin to add you."
                                else -> null
                            },
                            schoolEdit = if (schoolKey && route.keyId != null) SchoolKeyEdit(
                                send = { name, answers, also, maxCorrect, mark -> KeyPublisher(session, repo).edit(route.keyId, name, answers, also, maxCorrect, mark) },
                                history = if (role == "admin" || role == "superadmin") ({ KeyPublisher(session, repo).history(route.keyId) }) else null,
                                faculty = if (role == "admin" || role == "superadmin") KeyFacultyAccess(
                                    load = { KeyPublisher(session, repo).faculty(route.keyId) },
                                    change = { personId, named -> KeyPublisher(session, repo).setFaculty(route.keyId, personId, named) },
                                ) else null,
                            ) else null,
                            onSaved = { savedKey, _ ->
                                if (!route.board && !schoolKey) appScope.launch { message = KeyPublisher(session, repo).publish(savedKey) }
                            },
                        )
                    }
                    composable<SheetPreviewRoute> { entry ->
                        val route = entry.toRoute<SheetPreviewRoute>()
                        SheetPreviewScreen(SheetSpec(route.questions, route.choices), route.fileName, previewer, exporter, onBack = ::pop, shaded = keyShading(route.answers))
                    }
                    composable<AnswerKeysRoute> {
                        AnswerKeysLibraryHost(
                            repo,
                            onOpenKey = { subjectId, keyId -> push(KeyEditorRoute(subjectId, keyId)) },
                            onNewKey = { subjectId -> push(KeyEditorRoute(subjectId, null)) },
                            onBack = ::pop,
                        )
                    }
                    composable<CheckExamsRoute> { entry ->
                        CheckExamsHost(
                            repo, entry.toRoute<CheckExamsRoute>().classId,
                            onStart = { subjectId, classId, student, key -> savedInBatch = 0; unnamedInBatch = 0; push(ScanRoute(subjectId, classId, student, key)) },
                            onBack = ::pop,
                            message = message, onMessageShown = { message = null },
                        )
                    }
                    composable<ScanRoute> { entry ->
                        val route = entry.toRoute<ScanRoute>()
                        val key by produceState<AnswerKey?>(null, route.keyId) { value = repo.key(route.keyId).first() }
                        val subjectKeys by produceState<List<AnswerKey>>(emptyList(), route.subjectId) { value = repo.keys(route.subjectId).first() }
                        key?.let { k ->
                            val student = route.studentId
                            scanner(
                                ScannerRequest(
                                    key = k,
                                    keys = subjectKeys,
                                    onUseKey = { other -> replaceTop(ScanRoute(route.subjectId, route.classId, route.studentId, other.id)) },
                                    batch = student == null,
                                    onCapture = { capture ->
                                        if (student != null) {
                                            reviewCapture = capture
                                            replaceTop(ReviewRoute(route.subjectId, route.classId, student, route.keyId))
                                        }
                                    },
                                    naming = { capture, scanNo, onChosen, onRescan ->
                                        NameSheetHost(repo, route.classId, k, capture, scanNo, onChosen, onRescan)
                                    },
                                    onSaveSheet = { capture, scanNo, studentId ->
                                        // A sheet that can't be drawn on still saves its score.
                                        val image = runCatching { annotator.annotate(k, capture.answers, capture.pages, capture.doubtful) }.getOrNull()
                                        repo.saveResult(route.classId, studentId, k, capture.answers, image, capture.nameImage, scanNo, capture.source)
                                        savedInBatch += 1
                                        if (studentId == null) unnamedInBatch += 1
                                    },
                                    // Back and done both land on the subject. Sheets left to name later go to the naming screen first.
                                    onFinish = {
                                        classTab = 1
                                        backToClass()
                                        if (unnamedInBatch > 0) {
                                            push(AssignRoute(route.classId, route.keyId))
                                        } else {
                                            message = "$savedInBatch score${if (savedInBatch == 1) "" else "s"} saved"
                                        }
                                    },
                                    onClose = ::pop,
                                ),
                            )
                        }
                    }
                    composable<AssignRoute> { entry ->
                        val route = entry.toRoute<AssignRoute>()
                        SheetAssignHost(repo, route.classId, route.keyId, onDone = { classTab = 1; pop() })
                    }
                    composable<ResultImageRoute> { entry ->
                        val route = entry.toRoute<ResultImageRoute>()
                        ResultImageHost(repo, route.resultId, route.title, route.shareName, route.keyId, route.answers, route.studentName, transfer, onBack = ::pop, online = route.online)
                    }
                    composable<ReviewRoute> { entry ->
                        val route = entry.toRoute<ReviewRoute>()
                        val capture = reviewCapture
                        // The scan lives only in memory, so a review that has lost it has nothing to show and goes back.
                        if (capture == null) {
                            LaunchedEffect(Unit) { pop() }
                        } else {
                            ScanReviewHost(
                                repo, route.classId, route.studentId, route.keyId, capture, annotator,
                                onSaved = {
                                    message = "Score saved"
                                    classTab = 1
                                    reviewCapture = null
                                    backToClass()
                                },
                                onRescan = { replaceTop(ScanRoute(route.subjectId, route.classId, route.studentId, route.keyId)) },
                                onBack = ::pop,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The screen each school area opens. */
private fun routeOf(area: SchoolArea): Any = when (area) {
    SchoolArea.People -> PeopleRoute
    SchoolArea.StudentLinks -> StudentLinksRoute
    SchoolArea.Permissions -> PermissionsRoute
    SchoolArea.Teaching -> TeachingRoute
    SchoolArea.FacultyFeatures -> FacultyFeaturesRoute
    SchoolArea.PassingRates -> PassingRatesRoute
    SchoolArea.BoardRules -> BoardRulesRoute
    SchoolArea.Overrides -> OverridesRoute
    SchoolArea.Departments -> DepartmentsRoute
    SchoolArea.Keys -> AnswerKeysRoute
    SchoolArea.AnswerSheets -> GeneratorRoute
    SchoolArea.BoardExams -> BoardExamsRoute
    SchoolArea.ClassResults -> ClassesRoute
    SchoolArea.OnlineAssessment -> AssessmentsRoute
    SchoolArea.Questionnaires -> QuestionnairesRoute
    SchoolArea.Corrections -> CorrectionsRoute
    SchoolArea.Releases -> ReleasesRoute
    SchoolArea.Rechecks -> RechecksRoute
    SchoolArea.Calendar -> CalendarRoute
    SchoolArea.Audit -> AuditRoute
}
