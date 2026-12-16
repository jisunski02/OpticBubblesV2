package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Departments screen: the words and rules, the reducer, and the store against a fake school. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminDepartmentsMviTest {
    private val ana = AdminDepartmentMember("F1", "Ana Cruz", "ana@s.test", classes = 3)
    private val dean = AdminDepartmentPerson("A1", "Dean Reyes", "dean@s.test")

    private class FakeDepartments(var members: List<AdminDepartmentMember>) : AdminDepartmentsRepository {
        var departments = mutableListOf(AdminDepartment("D1", "College of Engineering", faculty = 1), AdminDepartment("D2", "College of Business Administration"))
        var head: AdminDepartmentPerson? = null
        val calls = mutableListOf<String>()
        var failure: Exception? = null
        override suspend fun departments() = departments.toList()
        override suspend fun department(id: String) = AdminDepartmentDetail(id, departments.first { it.id == id }.name, head, if (id == "D1") members else emptyList())
        override suspend fun admins() = listOf(AdminDepartmentPerson("A1", "Dean Reyes", "dean@s.test"))
        override suspend fun make(name: String, headId: String?) { failure?.let { throw it }; calls += "make $name $headId"; departments += AdminDepartment("D3", name) }
        override suspend fun rename(id: String, name: String) { calls += "rename $id $name"; departments = departments.map { if (it.id == id) it.copy(name = name) else it }.toMutableList() }
        override suspend fun setHead(id: String, headId: String?) { calls += "head $id $headId"; head = headId?.let { AdminDepartmentPerson(it, "Dean Reyes") } }
        override suspend fun archive(id: String) { failure?.let { throw it }; calls += "archive $id"; departments = departments.filter { it.id != id }.toMutableList() }
        override suspend fun move(userId: String, departmentId: String) { calls += "move $userId $departmentId"; members = members.filter { it.id != userId } }
    }

    private fun store(fake: FakeDepartments, scope: kotlinx.coroutines.CoroutineScope): AdminDepartmentsStore {
        val repository: AdminDepartmentsRepository = fake
        return AdminDepartmentsStore(
            LoadDepartments(repository), LoadDepartment(repository), LoadDepartmentAdmins(repository), MakeDepartment(repository), RenameDepartment(repository),
            SetDepartmentHead(repository), ArchiveDepartment(repository), MoveFacultyToDepartment(repository), scope,
        )
    }

    @Test
    fun aMemberIsToldAsOnlineLastSeenOrNotYetSignedInAndAnInactiveAccountSaysSo() {
        assertEquals("Online now", adminDepartmentMemberLine(ana.copy(online = true)))
        assertEquals("Hasn't signed in yet", adminDepartmentMemberLine(ana))
        assertTrue(adminDepartmentMemberLine(ana.copy(lastActiveAt = "2026-12-15T09:00:00Z")).startsWith("Last seen "))
        assertEquals("Disabled", adminDepartmentMemberLine(ana.copy(status = "disabled", online = true)))
    }

    @Test
    fun aNameIsRequiredAndADepartmentWithFacultyCannotBeArchived() {
        assertNotNull(adminDepartmentNameProblem("  "))
        assertNull(adminDepartmentNameProblem("College of Engineering"))
        assertNotNull(adminDepartmentNameProblem("x".repeat(161)))
        assertEquals("Move its 1 faculty to another department first.", adminDepartmentArchiveBlock(AdminDepartmentDetail("D1", "Eng", faculty = listOf(ana))))
        assertNull(adminDepartmentArchiveBlock(AdminDepartmentDetail("D2", "Business")))
    }

    @Test
    fun theListIsReadAndOpeningADepartmentShowsItsFacultyAndGoingBackShowsTheListAgain() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeDepartments(listOf(ana)), backgroundScope)
        store.onIntent(AdminDepartmentsIntent.Start)
        assertEquals(listOf("College of Engineering", "College of Business Administration"), store.state.value.departments?.map { it.name })

        store.onIntent(AdminDepartmentsIntent.Open("D1"))
        assertEquals(listOf("Ana Cruz"), store.state.value.opened?.faculty?.map { it.name })
        store.onIntent(AdminDepartmentsIntent.CloseDepartment)
        assertNull(store.state.value.opened)
    }

    @Test
    fun makingRenamingAndChoosingAHeadSendTheChangeCloseTheBoxAndReadAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeDepartments(listOf(ana))
        val store = store(fake, backgroundScope)
        store.onIntent(AdminDepartmentsIntent.Start)

        store.onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Make))
        assertEquals(listOf(dean), store.state.value.admins.map { AdminDepartmentPerson(it.id, it.name, it.email) }, "the admins to choose a head from are read when the box opens")
        store.onIntent(AdminDepartmentsIntent.Make("College of Arts", "A1"))
        assertNull(store.state.value.dialog)
        assertTrue(store.state.value.departments.orEmpty().any { it.name == "College of Arts" })

        store.onIntent(AdminDepartmentsIntent.Open("D1"))
        store.onIntent(AdminDepartmentsIntent.Rename("College of Engineering and Technology"))
        assertEquals("College of Engineering and Technology", store.state.value.opened?.name)
        store.onIntent(AdminDepartmentsIntent.SetHead("A1"))
        assertEquals("Dean Reyes", store.state.value.opened?.head?.name)
        store.onIntent(AdminDepartmentsIntent.SetHead(null))
        assertNull(store.state.value.opened?.head)
        assertEquals(listOf("make College of Arts A1", "rename D1 College of Engineering and Technology", "head D1 A1", "head D1 null"), fake.calls)
    }

    @Test
    fun movingAFacultyMemberTakesThemOutOfTheOpenedDepartmentAndABlankNameIsNeverSent() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeDepartments(listOf(ana))
        val store = store(fake, backgroundScope)
        store.onIntent(AdminDepartmentsIntent.Start)
        store.onIntent(AdminDepartmentsIntent.Open("D1"))
        store.onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Move(ana)))
        store.onIntent(AdminDepartmentsIntent.Move("F1", "D2"))
        assertEquals(emptyList(), store.state.value.opened?.faculty)
        assertEquals(listOf("move F1 D2"), fake.calls)

        store.onIntent(AdminDepartmentsIntent.Make("   ", null))
        assertTrue(store.state.value.problem != null)
        assertEquals(1, fake.calls.size, "a blank name never reaches the school")
    }

    @Test
    fun archivingClosesTheDepartmentAndARefusalKeepsTheBoxWithTheSchoolsWords() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeDepartments(emptyList())
        val store = store(fake, backgroundScope)
        store.onIntent(AdminDepartmentsIntent.Start)
        store.onIntent(AdminDepartmentsIntent.Open("D1"))
        store.onIntent(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Archive))
        fake.failure = IllegalStateException("Move its faculty to another department first.")
        store.onIntent(AdminDepartmentsIntent.Archive)
        assertEquals(AdminDepartmentsDialog.Archive, store.state.value.dialog, "the box stays when the school refuses")
        assertTrue(store.state.value.problem != null)

        fake.failure = null
        store.onIntent(AdminDepartmentsIntent.Archive)
        assertNull(store.state.value.opened)
        assertEquals(listOf("College of Business Administration"), store.state.value.departments?.map { it.name })
    }
}
