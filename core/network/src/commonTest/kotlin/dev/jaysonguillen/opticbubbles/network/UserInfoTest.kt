package dev.jaysonguillen.opticbubbles.network

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the server says about a person, including their department, is read as it comes; an older server that says nothing about it still reads. */
class UserInfoTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun aFacultyMembersDepartmentWithItsHeadIsRead() {
        val user = json.decodeFromString(
            UserInfo.serializer(),
            """{"id":"U1","name":"Ana","email":"a@x.test","role":"faculty","department":{"id":"D1","name":"College of Engineering","head":{"id":"H1","name":"Dean Reyes"}}}""",
        )
        assertEquals("College of Engineering", user.department?.name)
        assertEquals("Dean Reyes", user.department?.head?.name)
    }

    @Test
    fun anAdminsHeadshipsAndADepartmentWithoutAHeadAreRead() {
        val admin = json.decodeFromString(UserInfo.serializer(), """{"id":"A","name":"Dean","email":"d@x.test","role":"admin","heads":[{"id":"D1","name":"College of Engineering"}]}""")
        assertEquals(listOf("College of Engineering"), admin.heads.map { it.name })
        val headless = json.decodeFromString(UserInfo.serializer(), """{"id":"U","name":"Ana","email":"a@x.test","role":"faculty","department":{"id":"D1","name":"General","head":null}}""")
        assertNull(headless.department?.head)
    }

    @Test
    fun aServerThatKnowsNothingOfDepartmentsStillReads() {
        val user = json.decodeFromString(UserInfo.serializer(), """{"id":"U","name":"Ana","email":"a@x.test","role":"faculty"}""")
        assertNull(user.department)
        assertEquals(emptyList(), user.heads)
    }
}
