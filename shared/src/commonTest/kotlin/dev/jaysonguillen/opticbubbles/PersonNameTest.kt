package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.PersonName
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.data.StudentSort
import kotlin.test.Test
import kotlin.test.assertEquals

class PersonNameTest {
    @Test
    fun theFamilyNameIsFoundWhicheverWayTheNameIsWritten() {
        assertEquals("cruz", PersonName.lastNameKey("Ana Cruz"))
        assertEquals("cruz", PersonName.lastNameKey("Cruz, Ana"))
        assertEquals("cruz", PersonName.lastNameKey("  Maria Angelica  Cruz "))
        assertEquals("dela cruz", PersonName.lastNameKey("Juan dela Cruz"))
        assertEquals("delos santos", PersonName.lastNameKey("Maria Delos Santos"))
        assertEquals("dela cruz", PersonName.lastNameKey("Juan Dela Cruz Jr."))
        assertEquals("reyes", PersonName.lastNameKey("Ben Reyes III"))
        assertEquals("madonna", PersonName.lastNameKey("Madonna"))
        assertEquals("de la rosa", PersonName.lastNameKey("Ana de la Rosa"))
        assertEquals("", PersonName.lastNameKey("   "))
    }

    private fun students(vararg names: String) = names.mapIndexed { i, n -> Student(i.toLong(), 1, n) }

    @Test
    fun aClassListSortsByFamilyNameOrByTheNameAsWritten() {
        val list = students("Ben Reyes", "Ana Cruz", "Carla Santos", "Dan dela Cruz", "Zed Abad", "Cruz, Bea")
        assertEquals(
            listOf("Zed Abad", "Ana Cruz", "Cruz, Bea", "Dan dela Cruz", "Ben Reyes", "Carla Santos"),
            list.sortedWith(PersonName.comparator(StudentSort.LAST_NAME)).map { it.name },
        )
        assertEquals(
            listOf("Ana Cruz", "Ben Reyes", "Carla Santos", "Cruz, Bea", "Dan dela Cruz", "Zed Abad"),
            list.sortedWith(PersonName.comparator(StudentSort.FIRST_NAME)).map { it.name },
        )
    }

    @Test
    fun peopleWithTheSameFamilyNameSortByTheRestOfTheName() {
        val sorted = students("Ben Cruz", "Ana Cruz", "Carl Cruz").sortedWith(PersonName.comparator(StudentSort.LAST_NAME)).map { it.name }
        assertEquals(listOf("Ana Cruz", "Ben Cruz", "Carl Cruz"), sorted)
    }

    @Test
    fun theStoredSortFallsBackToFamilyName() {
        assertEquals(StudentSort.FIRST_NAME, StudentSort.from("first"))
        assertEquals(StudentSort.LAST_NAME, StudentSort.from("last"))
        assertEquals(StudentSort.LAST_NAME, StudentSort.from(null))
        assertEquals(StudentSort.LAST_NAME, StudentSort.from("garbage"))
    }

    @Test
    fun aPersonInSeveralSubjectsIsCountedOnce() {
        // Same full name in Math and Science, differing only in case and spacing: one person.
        assertEquals(2, PersonName.distinctCount(listOf("Ana Cruz", "Ben Reyes", "ana  CRUZ", " Ben Reyes ")))
        assertEquals(0, PersonName.distinctCount(emptyList()))
        // Different full names stay separate even with the same family name.
        assertEquals(2, PersonName.distinctCount(listOf("Ana Cruz", "Ann Cruz")))
    }
}
