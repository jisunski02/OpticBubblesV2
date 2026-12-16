package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Board exam rules screen's layers: the rules, the reducer, the use cases and store against a fake repository, and the server calls against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminBoardRulesMviTest {
    private fun preset(id: String = "P1", name: String = "Nursing", vararg parts: AdminBoardRulesPart) = AdminBoardRulesPreset(
        id, name, "A note", 75, 50, 0, parts.toList().ifEmpty { listOf(AdminBoardRulesPart("Part A", 60), AdminBoardRulesPart("Part B", 40)) },
    )

    private fun validDraft() = AdminBoardRulesDraft(
        name = "Midwifery", note = "", averageText = "75", minimumText = "50", parts = listOf(AdminBoardRulesDraftPart("A", "50"), AdminBoardRulesDraftPart("B", "50")),
    )

    // ---- The rules ---------------------------------------------------------------------------------------------------

    @Test
    fun aStepMovesTheRateByOneAndNeverPastTheEnds() {
        assertEquals(AdminBoardRulesStep.Change(76, 50), adminBoardRulesStep(75, 50, AdminBoardRulesRate.Average, 1))
        assertEquals(AdminBoardRulesStep.Change(75, 49), adminBoardRulesStep(75, 50, AdminBoardRulesRate.Minimum, -1))
        assertTrue(adminBoardRulesStep(100, 50, AdminBoardRulesRate.Average, 1) is AdminBoardRulesStep.Refused)
        assertTrue(adminBoardRulesStep(75, 1, AdminBoardRulesRate.Minimum, -1) is AdminBoardRulesStep.Refused)
    }

    @Test
    fun theMinimumCannotGoAboveTheAverageAndTheAverageCannotGoUnderTheMinimumAndTheLineSaysWhich() {
        val raise = adminBoardRulesStep(75, 75, AdminBoardRulesRate.Minimum, 1) as AdminBoardRulesStep.Refused
        val lower = adminBoardRulesStep(60, 60, AdminBoardRulesRate.Average, -1) as AdminBoardRulesStep.Refused

        assertTrue("average" in raise.line && "75%" in raise.line)
        assertTrue("minimum" in lower.line && "60%" in lower.line)
    }

    @Test
    fun theRuleLineSaysEveryPartMustPassWhenTheNumbersAreEqual() {
        assertEquals("75% average · no part below 50%", adminBoardRulesRuleLine(75, 50))
        assertEquals("80% average · every part must pass", adminBoardRulesRuleLine(80, 80))
    }

    @Test
    fun theSharesAddUpToExactlyOneHundredWhateverTheRounding() {
        assertEquals(listOf(34, 33, 33), adminBoardRulesShares(listOf(1, 1, 1)))
        assertEquals(listOf(60, 40), adminBoardRulesShares(listOf(30, 20)))
        assertEquals(listOf(100), adminBoardRulesShares(listOf(7)))
        for (weights in listOf(listOf(1, 2, 3, 4, 5, 6, 7), listOf(33, 33, 34), listOf(1, 99, 1))) assertEquals(100, adminBoardRulesShares(weights).sum())
        assertTrue(adminBoardRulesShares(emptyList()).isEmpty())
        assertEquals(listOf(0, 0), adminBoardRulesShares(listOf(0, 0)))
    }

    @Test
    fun aGoodDraftHasNoProblemAndTurnsIntoWhatIsSent() {
        assertNull(adminBoardRulesProblem(validDraft()))
        val input = adminBoardRulesInputOf(validDraft().copy(name = "  Midwifery ", note = " x "))!!
        assertEquals("Midwifery", input.name)
        assertEquals("x", input.note)
        assertEquals(listOf(AdminBoardRulesPart("A", 50), AdminBoardRulesPart("B", 50)), input.parts)
    }

    @Test
    fun aDraftReportsItsFirstProblem() {
        val draft = validDraft()
        assertEquals("Give the preset a name.", adminBoardRulesProblem(draft.copy(name = " ")))
        assertTrue("80" in adminBoardRulesProblem(draft.copy(name = "x".repeat(81)))!!)
        assertTrue("400" in adminBoardRulesProblem(draft.copy(note = "x".repeat(401)))!!)
        assertTrue("general average" in adminBoardRulesProblem(draft.copy(averageText = "0"))!!)
        assertTrue("part minimum" in adminBoardRulesProblem(draft.copy(minimumText = "abc"))!!)
        assertTrue("cannot be above" in adminBoardRulesProblem(draft.copy(averageText = "60", minimumText = "70"))!!)
        assertNull(adminBoardRulesProblem(draft.copy(averageText = "60", minimumText = "60")), "equal is allowed")
        assertEquals("Add at least one part.", adminBoardRulesProblem(draft.copy(parts = emptyList())))
        assertTrue("20" in adminBoardRulesProblem(draft.copy(parts = List(21) { AdminBoardRulesDraftPart("P$it", "5") }))!!)
        assertNull(adminBoardRulesProblem(draft.copy(parts = List(20) { AdminBoardRulesDraftPart("P$it", "5") })))
        assertEquals("Part 2 needs a name.", adminBoardRulesProblem(draft.copy(parts = listOf(AdminBoardRulesDraftPart("A", "5"), AdminBoardRulesDraftPart(" ", "5")))))
        assertTrue("weight" in adminBoardRulesProblem(draft.copy(parts = listOf(AdminBoardRulesDraftPart("A", "101"))))!!)
        assertTrue("weight" in adminBoardRulesProblem(draft.copy(parts = listOf(AdminBoardRulesDraftPart("A", ""))))!!)
        assertTrue("Two parts" in adminBoardRulesProblem(draft.copy(parts = listOf(AdminBoardRulesDraftPart("Law", "5"), AdminBoardRulesDraftPart("LAW", "5"))))!!, "capitals do not count")
        assertNull(adminBoardRulesInputOf(draft.copy(name = "")))
    }

    @Test
    fun theRestoreLineSaysHowManyWereAdded() {
        assertEquals("All the standard presets are already here.", adminBoardRulesRestoreLine(0))
        assertEquals("Added 1 standard preset.", adminBoardRulesRestoreLine(1))
        assertEquals("Added 4 standard presets.", adminBoardRulesRestoreLine(4))
    }

    // ---- The reducer -------------------------------------------------------------------------------------------------

    @Test
    fun theReducerLoadsOpensAndClosesTheDialogsAndTogglesCards() {
        var state = reduceAdminBoardRules(AdminBoardRulesState(), AdminBoardRulesResult.Loaded(AdminBoardRulesConfig(presets = listOf(preset()))))
        assertTrue(!state.loading && state.config != null)

        state = reduceAdminBoardRules(state, AdminBoardRulesResult.Toggled("P1"))
        assertEquals(setOf("P1"), state.expanded)
        state = reduceAdminBoardRules(state, AdminBoardRulesResult.Toggled("P1"))
        assertTrue(state.expanded.isEmpty())

        state = reduceAdminBoardRules(state, AdminBoardRulesResult.DraftOpened(AdminBoardRulesDraft()))
        assertNotNull(state.draft)
        state = reduceAdminBoardRules(state, AdminBoardRulesResult.DraftRefused("That name is already used."))
        assertEquals("That name is already used.", state.draftProblem)
        state = reduceAdminBoardRules(state, AdminBoardRulesResult.DraftChanged(AdminBoardRulesDraft(name = "x")))
        assertNull(state.draftProblem, "typing clears what the server said")
        state = reduceAdminBoardRules(state, AdminBoardRulesResult.DraftClosed)
        assertNull(state.draft)

        state = reduceAdminBoardRules(state, AdminBoardRulesResult.DeleteAsked(preset()))
        assertNotNull(state.deleting)
        state = reduceAdminBoardRules(state, AdminBoardRulesResult.DeleteClosed)
        assertNull(state.deleting)
    }

    @Test
    fun aFailureKeepsWhatWasOnScreenAndANoticeReplacesTheProblem() {
        var state = reduceAdminBoardRules(AdminBoardRulesState(), AdminBoardRulesResult.Loaded(AdminBoardRulesConfig()))
        state = reduceAdminBoardRules(state, AdminBoardRulesResult.Failed("No."))
        assertEquals("No.", state.problem)
        assertNotNull(state.config)
        state = reduceAdminBoardRules(state, AdminBoardRulesResult.Told("Done."))
        assertEquals("Done.", state.notice)
        assertNull(state.problem)
    }

    // ---- The store against a fake repository --------------------------------------------------------------------------

    private class FakeBoardRules : AdminBoardRulesRepository {
        var average = 75
        var minimum = 50
        val presets = mutableListOf(AdminBoardRulesPreset("P1", "Nursing", "", 75, 50, 0, listOf(AdminBoardRulesPart("A", 100))))
        val calls = mutableListOf<String>()
        var refuse: String? = null
        var restoreAdds = 2
        override suspend fun load() = AdminBoardRulesConfig(AdminBoardRulesSettings(average, minimum), presets.toList())
        override suspend fun saveSettings(average: Int, minimum: Int) {
            refuse?.let { throw IllegalStateException(it) }
            calls += "settings $average/$minimum"; this.average = average; this.minimum = minimum
        }
        override suspend fun createPreset(input: AdminBoardRulesPresetInput) {
            refuse?.let { throw IllegalStateException(it) }
            calls += "create ${input.name}"; presets += AdminBoardRulesPreset("N${presets.size}", input.name, input.note, input.generalAverage, input.partMinimum, 0, input.parts)
        }
        override suspend fun updatePreset(id: String, input: AdminBoardRulesPresetInput) {
            calls += "update $id ${input.name}"
            val index = presets.indexOfFirst { it.id == id }
            presets[index] = presets[index].copy(name = input.name, parts = input.parts)
        }
        override suspend fun deletePreset(id: String) { calls += "delete $id"; presets.removeAll { it.id == id } }
        override suspend fun restoreStandardPresets(): Int { calls += "restore"; return restoreAdds }
    }

    private fun store(fake: AdminBoardRulesRepository, scope: CoroutineScope) = AdminBoardRulesStore(
        AdminBoardRulesLoad(fake), AdminBoardRulesChangeRate(fake), AdminBoardRulesSavePreset(fake), AdminBoardRulesDeletePreset(fake), AdminBoardRulesRestorePresets(fake), scope,
    )

    @Test
    fun steppingSendsTheNewRateAndReadsWhatTheSchoolNowSays() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)

        store.onIntent(AdminBoardRulesIntent.Step(AdminBoardRulesRate.Average, 1))
        store.onIntent(AdminBoardRulesIntent.Step(AdminBoardRulesRate.Minimum, -5))

        assertEquals(listOf("settings 76/50", "settings 76/45"), fake.calls)
        assertEquals(AdminBoardRulesSettings(76, 45), store.state.value.config?.settings)
        assertFalse(store.state.value.working)
    }

    @Test
    fun aStepThatBreaksTheRuleIsNotSentAndSaysWhy() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules().also { it.minimum = 75 }
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)

        store.onIntent(AdminBoardRulesIntent.Step(AdminBoardRulesRate.Minimum, 1))

        assertTrue(fake.calls.isEmpty())
        assertTrue("cannot be above" in store.state.value.problem!!)
        assertEquals(75, store.state.value.config?.settings?.partMinimum)
    }

    @Test
    fun aRefusedChangeShowsTheReasonAndTheScreenComesBackAsItWas() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)
        fake.refuse = "Only an admin can do that."

        store.onIntent(AdminBoardRulesIntent.Step(AdminBoardRulesRate.Average, 1))

        assertNotNull(store.state.value.problem, "the refusal is shown (the wording of a plain failure is the app's own)")
        assertEquals(75, store.state.value.config?.settings?.generalAverage, "reloaded, nothing changed")
        assertFalse(store.state.value.working)
    }

    @Test
    fun aNewPresetIsSavedTheDialogClosesAndTheListShowsIt() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)
        store.onIntent(AdminBoardRulesIntent.OpenNew)
        store.onIntent(AdminBoardRulesIntent.ChangeDraft(validDraft()))

        store.onIntent(AdminBoardRulesIntent.SaveDraft)

        assertEquals(listOf("create Midwifery"), fake.calls)
        assertNull(store.state.value.draft)
        assertEquals(2, store.state.value.config?.presets?.size)
        assertEquals("Saved \"Midwifery\".", store.state.value.notice)
    }

    @Test
    fun aDraftWithAProblemIsNotSentAndTheDialogStaysOpenWithTheLine() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)
        store.onIntent(AdminBoardRulesIntent.OpenNew)

        store.onIntent(AdminBoardRulesIntent.SaveDraft)

        assertTrue(fake.calls.isEmpty())
        assertNotNull(store.state.value.draft)
        assertEquals("Give the preset a name.", store.state.value.draftProblem)
    }

    @Test
    fun aServerRefusalOfTheNameKeepsTheDialogOpen() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)
        store.onIntent(AdminBoardRulesIntent.OpenNew)
        store.onIntent(AdminBoardRulesIntent.ChangeDraft(validDraft()))
        fake.refuse = "That name is already used."

        store.onIntent(AdminBoardRulesIntent.SaveDraft)

        assertNotNull(store.state.value.draft)
        assertNotNull(store.state.value.draftProblem)
        assertFalse(store.state.value.working)
    }

    @Test
    fun editingStartsFromThePresetAndSavesAnUpdate() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)
        val existing = store.state.value.config!!.presets.single()

        store.onIntent(AdminBoardRulesIntent.OpenEdit(existing))
        assertEquals("P1", store.state.value.draft?.id)
        store.onIntent(AdminBoardRulesIntent.ChangeDraft(store.state.value.draft!!.copy(name = "Nursing 2")))
        store.onIntent(AdminBoardRulesIntent.SaveDraft)

        assertEquals(listOf("update P1 Nursing 2"), fake.calls)
        assertEquals("Nursing 2", store.state.value.config?.presets?.single()?.name)
    }

    @Test
    fun deletingAsksFirstThenRemovesThePreset() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)
        val existing = store.state.value.config!!.presets.single()

        store.onIntent(AdminBoardRulesIntent.AskDelete(existing))
        assertTrue(fake.calls.isEmpty())
        store.onIntent(AdminBoardRulesIntent.ConfirmDelete)

        assertEquals(listOf("delete P1"), fake.calls)
        assertTrue(store.state.value.config!!.presets.isEmpty())
        assertNull(store.state.value.deleting)
    }

    @Test
    fun restoringTellsHowManyPresetsWereAdded() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardRules()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminBoardRulesIntent.Start)

        store.onIntent(AdminBoardRulesIntent.RestoreStandard)

        assertEquals("Added 2 standard presets.", store.state.value.notice)
        assertEquals(listOf("restore"), fake.calls)
    }

    // ---- The data layer against a mock server -------------------------------------------------------------------------

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"admin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val seen = mutableListOf<HttpRequestData>()
    private val answers = mutableMapOf<String, String>()

    private suspend fun api(): SchoolApi {
        val session = SessionManager(
            MockEngine { request ->
                seen += request
                val key = "${request.method.value} ${request.url.encodedPath}"
                respond(if (key == "POST /v1/auth/login") login else answers[key] ?: "{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        seen.clear()
        return SchoolApi(session)
    }

    private fun bodyOf(request: HttpRequestData) = (request.body as TextContent).text

    @Test
    fun theConfigIsReadWithItsSettingsAndPresetsAndPartsAndMissingFieldsTakeTheDefaults() = runTest {
        answers["GET /v1/board/config"] = """{"settings":{"general_average":80,"part_minimum":60},"presets":[{"id":"P1","name":"Nursing","note":"n","general_average":75,"part_minimum":50,"position":1,"parts":[{"name":"A","weight":40},{"name":"B","weight":60}]},{"id":"P2","name":"Bare"}]}"""

        val config = AdminBoardRulesServerRepository(api()).load()

        assertEquals(AdminBoardRulesSettings(80, 60), config.settings)
        assertEquals(listOf(AdminBoardRulesPart("A", 40), AdminBoardRulesPart("B", 60)), config.presets[0].parts)
        assertEquals(75, config.presets[1].generalAverage)
        assertEquals("/v1/board/config", seen.single().url.encodedPath)
    }

    @Test
    fun theRatesAreSentAsAPutOfBothNumbers() = runTest {
        AdminBoardRulesServerRepository(api()).saveSettings(80, 60)

        assertEquals("PUT /v1/board/settings", "${seen.single().method.value} ${seen.single().url.encodedPath}")
        assertEquals("""{"general_average":80,"part_minimum":60}""", bodyOf(seen.single()))
    }

    @Test
    fun aPresetIsCreatedWithPostAndChangedWithPutAndDeletedAndRestoredWithTheCountRead() = runTest {
        val repository = AdminBoardRulesServerRepository(api())
        val input = adminBoardRulesInputOf(validDraft())!!

        repository.createPreset(input)
        repository.updatePreset("P9", input)
        repository.deletePreset("P9")
        answers["POST /v1/board/presets/restore-defaults"] = """{"added":3}"""
        val added = repository.restoreStandardPresets()

        assertEquals(
            listOf("POST /v1/board/presets", "PUT /v1/board/presets/P9", "DELETE /v1/board/presets/P9", "POST /v1/board/presets/restore-defaults"),
            seen.map { "${it.method.value} ${it.url.encodedPath}" },
        )
        assertEquals("""{"name":"Midwifery","note":"","general_average":75,"part_minimum":50,"parts":[{"name":"A","weight":50},{"name":"B","weight":50}]}""", bodyOf(seen[0]))
        assertEquals(3, added)
    }
}
