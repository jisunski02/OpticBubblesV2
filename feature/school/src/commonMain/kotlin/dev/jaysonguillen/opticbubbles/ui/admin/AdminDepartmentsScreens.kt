package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jaysonguillen.opticbubbles.ui.theme.status

/**
 * The school's departments (colleges). A list with each one's head and how many faculty it has; open one to look over its faculty (who is online, how many classes each
 * has) and move a faculty member to another department. The superadmin also makes, renames and archives departments and names their heads; an admin only looks and moves.
 */
@Composable
fun AdminDepartmentsHost(api: SchoolApi, myRole: String, onBack: () -> Unit) {
    val store = rememberScreenStore("adminDepartments") { scope ->
        val repository = AdminDepartmentsServerRepository(api)
        AdminDepartmentsStore(
            LoadDepartments(repository), LoadDepartment(repository), LoadDepartmentAdmins(repository), MakeDepartment(repository), RenameDepartment(repository),
            SetDepartmentHead(repository), ArchiveDepartment(repository), MoveFacultyToDepartment(repository), scope,
        )
    }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.onIntent(AdminDepartmentsIntent.Start) }
    AdminDepartmentsScreen(state, canEdit = myRole == "superadmin", store::onIntent, onBack)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminDepartmentsScreen(state: AdminDepartmentsState, canEdit: Boolean, onIntent: (AdminDepartmentsIntent) -> Unit, onBack: () -> Unit) {
    val opened = state.opened
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OpticTopBar(
                opened?.name ?: "Departments", subtitle = if (opened == null) null else "Faculty of the department",
                onBack = { if (opened != null) onIntent(AdminDepartmentsIntent.CloseDepartment) else onBack() },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("departments:problem")) }
            if (state.loading && state.departments == null) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            if (opened == null) {
                if (canEdit) Button(onClick = { onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Make)) }, modifier = Modifier.fillMaxWidth().testTag("departments:make")) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Text("  New department")
                }
                val departments = state.departments
                if (departments != null && departments.isEmpty()) EmptyState(Icons.Rounded.Apartment, "No departments yet", if (canEdit) "Make the first one, then put faculty in it." else "The superadmin makes them.")
                for (department in departments.orEmpty()) DepartmentCard(department) { onIntent(AdminDepartmentsIntent.Open(department.id)) }
            } else {
                DepartmentHeader(opened, canEdit, onIntent)
                if (opened.faculty.isEmpty()) EmptyState(Icons.Rounded.Groups, "No faculty in it", "Move a teacher here from another department.")
                for (member in opened.faculty) MemberCard(member) { onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Move(member))) }
            }
        }
    }
    DepartmentDialogs(state, onIntent)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DepartmentCard(department: AdminDepartment, onOpen: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("department:${department.id}"), onClick = onOpen) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Apartment, null, tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(department.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (department.head != null) InfoPill(department.head.name, Icons.Rounded.Stars) else WarnPill("No head")
                    InfoPill("${department.faculty}", Icons.Rounded.Groups)
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The opened department's head and, for the superadmin, the buttons that rename it, change its head or archive it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DepartmentHeader(department: AdminDepartmentDetail, canEdit: Boolean, onIntent: (AdminDepartmentsIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("department:header")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (department.head != null) InfoPill(department.head.name, Icons.Rounded.Stars) else WarnPill("No head")
            }
            if (canEdit) {
                IconButton(onClick = { onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Head)) }, modifier = Modifier.testTag("department:head")) { Icon(Icons.Rounded.Person, "Change the head") }
                IconButton(onClick = { onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Rename)) }, modifier = Modifier.testTag("department:rename")) { Icon(Icons.Rounded.Edit, "Rename") }
                IconButton(onClick = { onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Archive)) }, modifier = Modifier.testTag("department:archive")) {
                    Icon(Icons.Rounded.Delete, "Archive", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberCard(member: AdminDepartmentMember, onMove: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("member:${member.id}")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                Text(member.name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(member.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(member.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    adminDepartmentMemberLine(member), style = MaterialTheme.typography.labelMedium,
                    color = when {
                        member.status != "active" -> MaterialTheme.colorScheme.error
                        member.online -> MaterialTheme.status.good
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            InfoPill("${member.classes}", Icons.Rounded.Groups)
            IconButton(onClick = onMove, modifier = Modifier.testTag("member:move:${member.id}")) { Icon(Icons.Rounded.SwapHoriz, "Move to another department") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DepartmentDialogs(state: AdminDepartmentsState, onIntent: (AdminDepartmentsIntent) -> Unit) {
    val opened = state.opened
    val close = { onIntent(AdminDepartmentsIntent.CloseDialog) }
    when (val dialog = state.dialog) {
        null -> Unit
        AdminDepartmentsDialog.Make -> {
            var name by remember { mutableStateOf("") }
            var head by remember { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = close, title = { Text("New department") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("department:name"))
                        HeadChips(state.admins, head) { head = it }
                        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = { Button(onClick = { onIntent(AdminDepartmentsIntent.Make(name, head)) }, enabled = !state.working && name.isNotBlank(), modifier = Modifier.testTag("department:make-confirm")) { Text("Make it") } },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }
        AdminDepartmentsDialog.Rename -> {
            var name by remember { mutableStateOf(opened?.name.orEmpty()) }
            AlertDialog(
                onDismissRequest = close, title = { Text("Rename") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("department:name"))
                        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = { Button(onClick = { onIntent(AdminDepartmentsIntent.Rename(name)) }, enabled = !state.working && name.isNotBlank(), modifier = Modifier.testTag("department:rename-confirm")) { Text("Save") } },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }
        AdminDepartmentsDialog.Head -> {
            var head by remember { mutableStateOf(opened?.head?.id) }
            AlertDialog(
                onDismissRequest = close, title = { Text("Head of the department") },
                text = { HeadChips(state.admins, head) { head = it } },
                confirmButton = { Button(onClick = { onIntent(AdminDepartmentsIntent.SetHead(head)) }, enabled = !state.working, modifier = Modifier.testTag("department:head-confirm")) { Text("Save") } },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }
        AdminDepartmentsDialog.Archive -> {
            val block = opened?.let { adminDepartmentArchiveBlock(it) }
            AlertDialog(
                onDismissRequest = close, title = { Text("Archive ${opened?.name.orEmpty()}?") },
                text = { Text(block ?: "It disappears from the list. Its name can be used again.") },
                confirmButton = {
                    Button(
                        onClick = { onIntent(AdminDepartmentsIntent.Archive) }, enabled = block == null && !state.working, modifier = Modifier.testTag("department:archive-confirm"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("Archive") }
                },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }
        is AdminDepartmentsDialog.Move -> {
            val others = state.departments.orEmpty().filter { it.id != opened?.id }
            AlertDialog(
                onDismissRequest = close, title = { Text("Move ${dialog.member.name}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (others.isEmpty()) Text("There is no other department to move to.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        for (department in others) Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(enabled = !state.working) {
                                onIntent(AdminDepartmentsIntent.Move(dialog.member.id, department.id))
                            }.padding(14.dp).testTag("move-to:${department.id}"),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Apartment, null, tint = MaterialTheme.colorScheme.primary)
                            Text(department.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        }
                        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }
    }
}

/** "No head" and one chip for each admin: the one picked is the department's head. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeadChips(admins: List<AdminDepartmentPerson>, picked: String?, onPick: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(picked == null, { onPick(null) }, label = { Text("No head") }, colors = brandChipColors(), modifier = Modifier.testTag("head:none"))
        for (admin in admins) FilterChip(picked == admin.id, { onPick(admin.id) }, label = { Text(admin.name) }, leadingIcon = { Icon(Icons.Rounded.Stars, null, Modifier.size(16.dp)) }, colors = brandChipColors(), modifier = Modifier.testTag("head:${admin.id}"))
    }
}
