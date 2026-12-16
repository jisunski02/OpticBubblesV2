package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Departments screen: the list of departments, one opened to see its faculty, and the small boxes that change one.

/** The box that is open, if any. */
sealed interface AdminDepartmentsDialog {
    data object Make : AdminDepartmentsDialog
    data object Rename : AdminDepartmentsDialog
    data object Head : AdminDepartmentsDialog
    data object Archive : AdminDepartmentsDialog
    /** Choosing the department [member] moves to. */
    data class Move(val member: AdminDepartmentMember) : AdminDepartmentsDialog
}

data class AdminDepartmentsState(
    val loading: Boolean = true,
    val departments: List<AdminDepartment>? = null,
    /** The department opened to see its faculty; null while the list shows. */
    val opened: AdminDepartmentDetail? = null,
    /** The admins a head can be chosen from (loaded when a box that needs them opens). */
    val admins: List<AdminDepartmentPerson> = emptyList(),
    val dialog: AdminDepartmentsDialog? = null,
    val working: Boolean = false,
    val problem: String? = null,
)

sealed interface AdminDepartmentsIntent {
    data object Start : AdminDepartmentsIntent
    data class Open(val departmentId: String) : AdminDepartmentsIntent
    data object CloseDepartment : AdminDepartmentsIntent
    data class Ask(val dialog: AdminDepartmentsDialog) : AdminDepartmentsIntent
    data object CloseDialog : AdminDepartmentsIntent
    data class Make(val name: String, val headId: String?) : AdminDepartmentsIntent
    data class Rename(val name: String) : AdminDepartmentsIntent
    data class SetHead(val headId: String?) : AdminDepartmentsIntent
    data object Archive : AdminDepartmentsIntent
    data class Move(val userId: String, val departmentId: String) : AdminDepartmentsIntent
}

sealed interface AdminDepartmentsResult {
    data class ListLoaded(val departments: List<AdminDepartment>) : AdminDepartmentsResult
    data class DepartmentLoaded(val department: AdminDepartmentDetail) : AdminDepartmentsResult
    data object DepartmentClosed : AdminDepartmentsResult
    data class AdminsLoaded(val admins: List<AdminDepartmentPerson>) : AdminDepartmentsResult
    data class Asked(val dialog: AdminDepartmentsDialog) : AdminDepartmentsResult
    data object DialogClosed : AdminDepartmentsResult
    data object Working : AdminDepartmentsResult
    data class Failed(val message: String) : AdminDepartmentsResult
}

fun reduceAdminDepartments(state: AdminDepartmentsState, result: AdminDepartmentsResult): AdminDepartmentsState = when (result) {
    is AdminDepartmentsResult.ListLoaded -> state.copy(loading = false, departments = result.departments, working = false, problem = null)
    is AdminDepartmentsResult.DepartmentLoaded -> state.copy(loading = false, opened = result.department, working = false, problem = null)
    AdminDepartmentsResult.DepartmentClosed -> state.copy(opened = null, dialog = null, problem = null)
    is AdminDepartmentsResult.AdminsLoaded -> state.copy(admins = result.admins)
    is AdminDepartmentsResult.Asked -> state.copy(dialog = result.dialog, problem = null)
    AdminDepartmentsResult.DialogClosed -> state.copy(dialog = null)
    AdminDepartmentsResult.Working -> state.copy(working = true, problem = null)
    is AdminDepartmentsResult.Failed -> state.copy(loading = false, working = false, problem = result.message)
}

class AdminDepartmentsStore(
    private val loadDepartments: LoadDepartments,
    private val loadDepartment: LoadDepartment,
    private val loadAdmins: LoadDepartmentAdmins,
    private val makeDepartment: MakeDepartment,
    private val renameDepartment: RenameDepartment,
    private val setHead: SetDepartmentHead,
    private val archiveDepartment: ArchiveDepartment,
    private val moveFaculty: MoveFacultyToDepartment,
    scope: CoroutineScope,
) : MviStore<AdminDepartmentsState, AdminDepartmentsIntent, AdminDepartmentsResult, Nothing>(AdminDepartmentsState(), scope) {

    override fun reduce(state: AdminDepartmentsState, result: AdminDepartmentsResult) = reduceAdminDepartments(state, result)

    override fun onIntent(intent: AdminDepartmentsIntent) {
        when (intent) {
            AdminDepartmentsIntent.Start -> scope.launch { reloadList(); state.value.opened?.let { reloadOpened(it.id) } }
            is AdminDepartmentsIntent.Open -> scope.launch { reloadOpened(intent.departmentId) }
            AdminDepartmentsIntent.CloseDepartment -> { dispatch(AdminDepartmentsResult.DepartmentClosed); scope.launch { reloadList() } }
            is AdminDepartmentsIntent.Ask -> ask(intent.dialog)
            AdminDepartmentsIntent.CloseDialog -> dispatch(AdminDepartmentsResult.DialogClosed)
            is AdminDepartmentsIntent.Make -> act(after = { reloadList() }) { makeDepartment(intent.name, intent.headId) }
            is AdminDepartmentsIntent.Rename -> opened { id -> act(after = { reloadOpened(id); reloadList() }) { renameDepartment(id, intent.name) } }
            is AdminDepartmentsIntent.SetHead -> opened { id -> act(after = { reloadOpened(id); reloadList() }) { setHead(id, intent.headId) } }
            AdminDepartmentsIntent.Archive -> opened { id ->
                act(after = { dispatch(AdminDepartmentsResult.DepartmentClosed); reloadList() }) { archiveDepartment(id) }
            }
            is AdminDepartmentsIntent.Move -> opened { id -> act(after = { reloadOpened(id); reloadList() }) { moveFaculty(intent.userId, intent.departmentId) } }
        }
    }

    private fun opened(block: (String) -> Unit) { state.value.opened?.let { block(it.id) } }

    /** A box that chooses a head needs the admins; they are read when it opens. */
    private fun ask(dialog: AdminDepartmentsDialog) {
        dispatch(AdminDepartmentsResult.Asked(dialog))
        if (dialog is AdminDepartmentsDialog.Make || dialog is AdminDepartmentsDialog.Head) scope.launch {
            when (val outcome = loadAdmins()) {
                is SchoolOutcome.Success -> dispatch(AdminDepartmentsResult.AdminsLoaded(outcome.value))
                is SchoolOutcome.Failure -> dispatch(AdminDepartmentsResult.Failed(outcome.message))
            }
        }
    }

    /** Sends one change; when it worked the box closes and what [after] asks for is read again, when it did not the school's words are shown and the box stays. */
    private fun act(after: suspend () -> Unit, send: suspend () -> SchoolOutcome<Unit>) {
        if (state.value.working) return
        dispatch(AdminDepartmentsResult.Working)
        scope.launch {
            when (val outcome = send()) {
                is SchoolOutcome.Success -> { dispatch(AdminDepartmentsResult.DialogClosed); after() }
                is SchoolOutcome.Failure -> dispatch(AdminDepartmentsResult.Failed(outcome.message))
            }
        }
    }

    private suspend fun reloadList() {
        when (val outcome = loadDepartments()) {
            is SchoolOutcome.Success -> dispatch(AdminDepartmentsResult.ListLoaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(AdminDepartmentsResult.Failed(outcome.message))
        }
    }

    private suspend fun reloadOpened(id: String) {
        when (val outcome = loadDepartment(id)) {
            is SchoolOutcome.Success -> dispatch(AdminDepartmentsResult.DepartmentLoaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(AdminDepartmentsResult.Failed(outcome.message))
        }
    }
}
