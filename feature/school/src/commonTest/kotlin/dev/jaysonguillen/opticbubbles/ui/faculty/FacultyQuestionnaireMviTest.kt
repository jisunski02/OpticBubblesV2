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
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Questionnaire screen's layers: the rules, the reducer, the use cases and store against a fake repository, and the server calls against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class FacultyQuestionnaireMviTest {
    private fun written(itemNo: Int, choiceCount: Int = 4) = FacultyQuestionnaireItem(
        itemNo, "Question $itemNo", null, (1..choiceCount).map { FacultyQuestionnaireChoice(it, "Choice $it") },
    )

    private fun blank(itemNo: Int, choiceCount: Int = 4) = facultyQuestionnaireBlankItem(itemNo, choiceCount)

    private fun questionnaire(vararg items: FacultyQuestionnaireItem) = FacultyQuestionnaire(FacultyQuestionnaireKey("K1", "Midterm", 3, 4), items.toList(), false)

    private fun validDraft(itemNo: Int = 2) = FacultyQuestionnaireDraft(
        itemNo, "What is 2 + 2?", null, "", (1..4).map { FacultyQuestionnaireDraftChoice(it, "Answer $it") },
    )

    private fun picture(size: Int = 3) = FacultyQuestionnairePicture("figure.png", ByteArray(size) { (it + 1).toByte() })

    // ---- The rules ---------------------------------------------------------------------------------------------------

    @Test
    fun anItemIsWrittenWhenTheQuestionHasTextAndEveryChoiceHasTextOrAPicture() {
        assertTrue(facultyQuestionnaireItemWritten(written(1), 4))
        assertFalse(facultyQuestionnaireItemWritten(blank(1), 4))
        assertFalse(facultyQuestionnaireItemWritten(written(1).copy(body = " "), 4), "the question needs text")
        val withPictureOnly = written(1).copy(choices = written(1).choices.mapIndexed { index, choice -> if (index == 3) FacultyQuestionnaireChoice(4, "", FacultyQuestionnairePictureRef("I1")) else choice })
        assertTrue(facultyQuestionnaireItemWritten(withPictureOnly, 4), "a picture is enough for a choice")
        assertFalse(facultyQuestionnaireItemWritten(written(1, choiceCount = 3), 4), "a missing choice is not written")
        assertTrue(facultyQuestionnaireItemWritten(written(1, choiceCount = 5), 4), "choices beyond the key's count do not matter")
    }

    @Test
    fun theCountsAndTheReadyRuleFollowTheItemsWritten() {
        val partly = questionnaire(written(1), blank(2), written(3))
        assertEquals(2, facultyQuestionnaireWrittenCount(partly))
        assertEquals("2 of 3 items written", facultyQuestionnaireProgressLine(partly))
        assertFalse(facultyQuestionnaireReady(partly))
        assertTrue(facultyQuestionnaireReady(questionnaire(written(1), written(2), written(3))))
        assertFalse(facultyQuestionnaireReady(questionnaire(written(1), written(2))), "an item the server did not list is not written")
    }

    @Test
    fun lettersFollowThePositions() {
        assertEquals(listOf("A", "B", "C", "D", "E"), (0..4).map(::facultyQuestionnaireLetter))
    }

    @Test
    fun aDraftReportsItsFirstProblem() {
        val draft = validDraft()
        assertNull(facultyQuestionnaireProblem(draft))
        assertEquals("Write the question.", facultyQuestionnaireProblem(draft.copy(body = "  ")))
        assertEquals("Choice C needs text or a picture.", facultyQuestionnaireProblem(draft.copy(choices = draft.choices.mapIndexed { index, choice -> if (index == 2) choice.copy(body = "") else choice })))
        assertNull(
            facultyQuestionnaireProblem(draft.copy(choices = draft.choices.map { it.copy(body = "", image = FacultyQuestionnairePictureRef("I")) })),
            "pictures instead of text are fine",
        )
        assertNull(facultyQuestionnaireInputOf(draft.copy(body = "")))
        assertEquals("What is 2 + 2?", facultyQuestionnaireInputOf(draft.copy(body = "  What is 2 + 2? "))!!.body)
    }

    @Test
    fun aDraftOfAnItemHasOneChoiceForEveryLetterTheKeyNeeds() {
        val draft = facultyQuestionnaireDraftOf(written(2, choiceCount = 2), 4)
        assertEquals(listOf(1, 2, 3, 4), draft.choices.map { it.position })
        assertEquals(listOf("Choice 1", "Choice 2", "", ""), draft.choices.map { it.body })
    }

    @Test
    fun changedMeansTheTextDiffersFromWhatIsSaved() {
        val item = written(2)
        val draft = facultyQuestionnaireDraftOf(item, 4)
        assertFalse(facultyQuestionnaireDraftChanged(draft, item))
        assertTrue(facultyQuestionnaireDraftChanged(draft.copy(body = "Other"), item))
        assertTrue(facultyQuestionnaireDraftChanged(draft.copy(choices = draft.choices.mapIndexed { index, choice -> if (index == 1) choice.copy(body = "x") else choice }), item))
    }

    @Test
    fun aPictureOverTwoMegabytesIsRefusedWithTheSize() {
        assertNull(facultyQuestionnairePictureProblem(FACULTY_QUESTIONNAIRE_PICTURE_LIMIT_BYTES))
        val line = facultyQuestionnairePictureProblem(FACULTY_QUESTIONNAIRE_PICTURE_LIMIT_BYTES + 1)!!
        assertTrue("2.1 MB" in line && "at most 2 MB" in line, line)
        assertTrue(facultyQuestionnairePictureProblem(0)!!.contains("empty"))
    }

    @Test
    fun theBase64IsTheStandardOne() {
        assertEquals("AQID", facultyQuestionnaireBase64(byteArrayOf(1, 2, 3)))
        assertEquals("AQI=", facultyQuestionnaireBase64(byteArrayOf(1, 2)))
    }

    // ---- The reducer -------------------------------------------------------------------------------------------------

    @Test
    fun theReducerLoadsOpensAndClosesTheEditor() {
        var state = reduceFacultyQuestionnaire(FacultyQuestionnaireState(), FacultyQuestionnaireResult.Loaded(questionnaire(written(1))))
        assertTrue(!state.loading && state.questionnaire != null)

        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.DraftOpened(validDraft()))
        assertNotNull(state.draft)
        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.SaveRefused("Too long."))
        assertEquals("Too long.", state.draftProblem)
        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.DraftChanged(validDraft().copy(body = "x")))
        assertNull(state.draftProblem, "typing clears what the server said")
        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.DraftClosed)
        assertNull(state.draft)
    }

    @Test
    fun aReloadKeepsWhatWasTypedAndTakesThePicturesTheServerNowHas() {
        val typed = validDraft(1).copy(body = "Typed but not saved")
        val withPicture = written(1).copy(image = FacultyQuestionnairePictureRef("I1", "A graph"))
        var state = reduceFacultyQuestionnaire(FacultyQuestionnaireState(draft = typed), FacultyQuestionnaireResult.Loaded(questionnaire(withPicture)))

        assertEquals("Typed but not saved", state.draft?.body)
        assertEquals("I1", state.draft?.image?.id)
        assertEquals("A graph", state.draft?.imageAlt)

        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.Loaded(questionnaire(written(1))))
        assertNull(state.draft?.image, "a removed picture leaves the draft")
        assertEquals("", state.draft?.imageAlt)
    }

    @Test
    fun picturesAreBusyThenReadAndAnUnreadablePictureIsNotKept() {
        var state = reduceFacultyQuestionnaire(FacultyQuestionnaireState(), FacultyQuestionnaireResult.PictureBusy(FacultyQuestionnaireTarget.Choice(2), true))
        assertEquals(setOf<FacultyQuestionnaireTarget>(FacultyQuestionnaireTarget.Choice(2)), state.busyPictures)
        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.PictureBusy(FacultyQuestionnaireTarget.Choice(2), false))
        assertTrue(state.busyPictures.isEmpty())

        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.PictureAsked("I1"))
        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.PictureRead("I1", null))
        assertTrue(state.pictures.isEmpty() && "I1" in state.picturesAsked)
        state = reduceFacultyQuestionnaire(state, FacultyQuestionnaireResult.PictureRead("I2", byteArrayOf(9)))
        assertContentEquals(byteArrayOf(9), state.pictures["I2"])
    }

    // ---- The store against a fake repository --------------------------------------------------------------------------

    private class FakeQuestionnaire : FacultyQuestionnaireRepository {
        val items = mutableListOf(
            FacultyQuestionnaireItem(1, "Question 1", null, (1..4).map { FacultyQuestionnaireChoice(it, "Choice $it") }),
            FacultyQuestionnaireItem(2, "", null, (1..4).map { FacultyQuestionnaireChoice(it) }),
            FacultyQuestionnaireItem(3, "", null, (1..4).map { FacultyQuestionnaireChoice(it) }),
        )
        val calls = mutableListOf<String>()
        var refuse: String? = null
        var imageCount = 0
        val storedPictures = mutableMapOf<String, ByteArray>()

        override suspend fun load() = FacultyQuestionnaire(FacultyQuestionnaireKey("K1", "Midterm", 3, 4), items.toList(), false)

        override suspend fun saveItem(itemNo: Int, input: FacultyQuestionnaireItemInput) {
            refuse?.let { throw IllegalStateException(it) }
            calls += "save $itemNo ${input.body}"
            val index = items.indexOfFirst { it.itemNo == itemNo }
            items[index] = items[index].copy(body = input.body, choices = items[index].choices.mapIndexed { choiceIndex, choice -> choice.copy(body = input.choices[choiceIndex].body) })
        }

        override suspend fun putPicture(itemNo: Int, target: FacultyQuestionnaireTarget, bytes: ByteArray, alt: String) {
            refuse?.let { throw IllegalStateException(it) }
            calls += "put $itemNo $target alt=$alt"
            val ref = FacultyQuestionnairePictureRef("img${++imageCount}", alt)
            storedPictures[ref.id] = bytes
            setPicture(itemNo, target, ref)
        }

        override suspend fun removePicture(itemNo: Int, target: FacultyQuestionnaireTarget) {
            calls += "remove $itemNo $target"
            setPicture(itemNo, target, null)
        }

        override suspend fun picture(imageId: String): ByteArray? { calls += "fetch $imageId"; return storedPictures[imageId] }

        private fun setPicture(itemNo: Int, target: FacultyQuestionnaireTarget, ref: FacultyQuestionnairePictureRef?) {
            val index = items.indexOfFirst { it.itemNo == itemNo }
            val item = items[index]
            items[index] = when (target) {
                FacultyQuestionnaireTarget.Question -> item.copy(image = ref)
                is FacultyQuestionnaireTarget.Choice -> item.copy(choices = item.choices.map { if (it.position == target.position) it.copy(image = ref) else it })
            }
        }
    }

    private fun store(fake: FacultyQuestionnaireRepository, scope: CoroutineScope) = FacultyQuestionnaireStore(
        FacultyQuestionnaireLoad(fake), FacultyQuestionnaireSaveItem(fake), FacultyQuestionnaireAttachPicture(fake),
        FacultyQuestionnaireRemovePicture(fake), FacultyQuestionnaireFetchPicture(fake), scope,
    )

    private fun FacultyQuestionnaireStore.type(change: (FacultyQuestionnaireDraft) -> FacultyQuestionnaireDraft) =
        onIntent(FacultyQuestionnaireIntent.ChangeDraft(change(state.value.draft!!)))

    private fun FacultyQuestionnaireStore.fillAll() = type { draft -> draft.copy(body = "Typed question", choices = draft.choices.map { it.copy(body = "Typed ${it.position}") }) }

    @Test
    fun startLoadsTheQuestionnaire() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeQuestionnaire(), backgroundScope)

        store.onIntent(FacultyQuestionnaireIntent.Start)

        assertFalse(store.state.value.loading)
        assertEquals(3, store.state.value.questionnaire?.items?.size)
        assertEquals(1, facultyQuestionnaireWrittenCount(store.state.value.questionnaire!!))
    }

    @Test
    fun anItemIsOpenedTypedSavedAndTheEditorClosesWithTheListUpdated() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)

        store.onIntent(FacultyQuestionnaireIntent.OpenItem(2))
        assertEquals(2, store.state.value.draft?.itemNo)
        store.fillAll()
        store.onIntent(FacultyQuestionnaireIntent.Save)

        assertEquals(listOf("save 2 Typed question"), fake.calls)
        assertNull(store.state.value.draft)
        assertEquals("Saved item 2.", store.state.value.notice)
        assertEquals(2, facultyQuestionnaireWrittenCount(store.state.value.questionnaire!!))
        assertFalse(store.state.value.saving)
    }

    @Test
    fun anItemThatIsNotValidIsNotSentAndTheEditorStaysOpenWithTheLine() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(2))

        store.onIntent(FacultyQuestionnaireIntent.Save)

        assertTrue(fake.calls.isEmpty())
        assertNotNull(store.state.value.draft)
        assertEquals("Write the question.", store.state.value.draftProblem)
    }

    @Test
    fun aRefusedSaveKeepsTheEditorOpenAndShowsAProblem() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(2))
        store.fillAll()
        fake.refuse = "The text is too long."

        store.onIntent(FacultyQuestionnaireIntent.Save)

        assertNotNull(store.state.value.draft)
        assertEquals("Typed question", store.state.value.draft?.body, "what was typed is kept")
        assertNotNull(store.state.value.draftProblem)
        assertFalse(store.state.value.saving)
    }

    @Test
    fun nextSavesAChangedItemThenOpensTheNextOneAndPreviousGoesBack() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(2))
        store.fillAll()

        store.onIntent(FacultyQuestionnaireIntent.Move(1))

        assertEquals(listOf("save 2 Typed question"), fake.calls)
        assertEquals(3, store.state.value.draft?.itemNo)

        store.onIntent(FacultyQuestionnaireIntent.Move(-1))
        assertEquals(2, store.state.value.draft?.itemNo)
        assertEquals("Typed question", store.state.value.draft?.body, "the saved text comes back")
        assertEquals(1, fake.calls.size, "an unchanged item is not saved again")
    }

    @Test
    fun movingFromAnItemThatCannotBeSavedStaysAndSaysWhy() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(1))
        store.type { it.copy(body = "") }

        store.onIntent(FacultyQuestionnaireIntent.JumpTo(3))

        assertEquals(1, store.state.value.draft?.itemNo)
        assertEquals("Write the question.", store.state.value.draftProblem)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun movingPastTheEndsDoesNothingAndAJumpOpensThatItem() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeQuestionnaire(), backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(1))

        store.onIntent(FacultyQuestionnaireIntent.Move(-1))
        assertEquals(1, store.state.value.draft?.itemNo)
        store.onIntent(FacultyQuestionnaireIntent.JumpTo(3))
        assertEquals(3, store.state.value.draft?.itemNo)
        store.onIntent(FacultyQuestionnaireIntent.Move(1))
        assertEquals(3, store.state.value.draft?.itemNo)
    }

    @Test
    fun aPickedPictureIsSentAtOnceShownWithoutADownloadAndRemovedAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(1))
        val target = FacultyQuestionnaireTarget.Choice(2)

        store.onIntent(FacultyQuestionnaireIntent.AddPicture(target, picture()))

        assertEquals(listOf("put 1 Choice(position=2) alt="), fake.calls)
        val reference = store.state.value.draft?.choices?.get(1)?.image
        assertEquals("img1", reference?.id)
        assertContentEquals(byteArrayOf(1, 2, 3), store.state.value.pictures["img1"])
        assertTrue(store.state.value.busyPictures.isEmpty())
        assertFalse(fake.calls.any { it.startsWith("fetch") }, "the bytes are already here")

        store.onIntent(FacultyQuestionnaireIntent.RemovePicture(target))

        assertEquals("remove 1 Choice(position=2)", fake.calls.last())
        assertNull(store.state.value.draft?.choices?.get(1)?.image)
        assertNull(store.state.value.questionnaire?.items?.first()?.choices?.get(1)?.image)
    }

    @Test
    fun theQuestionPictureIsSentWithTheAltTextTyped() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(1))
        store.type { it.copy(imageAlt = "A triangle") }

        store.onIntent(FacultyQuestionnaireIntent.AddPicture(FacultyQuestionnaireTarget.Question, picture()))

        assertEquals("put 1 Question alt=A triangle", fake.calls.single())
        assertEquals("img1", store.state.value.draft?.image?.id)
    }

    @Test
    fun aPictureOverTheLimitIsNotSentAndSaysSo() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(1))

        store.onIntent(FacultyQuestionnaireIntent.AddPicture(FacultyQuestionnaireTarget.Question, picture(FACULTY_QUESTIONNAIRE_PICTURE_LIMIT_BYTES + 1)))

        assertTrue(fake.calls.isEmpty())
        assertTrue("2 MB" in store.state.value.draftProblem!!)
        assertTrue(store.state.value.busyPictures.isEmpty())
    }

    @Test
    fun aRefusedPictureShowsAProblemAndLeavesTheEditorOpen() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnaireIntent.Start)
        store.onIntent(FacultyQuestionnaireIntent.OpenItem(1))
        fake.refuse = "Not an image."

        store.onIntent(FacultyQuestionnaireIntent.AddPicture(FacultyQuestionnaireTarget.Question, picture()))

        assertNotNull(store.state.value.draftProblem)
        assertNotNull(store.state.value.draft)
        assertTrue(store.state.value.busyPictures.isEmpty())
    }

    @Test
    fun aStoredPictureIsFetchedOnlyOnce() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeQuestionnaire().also { it.storedPictures["I9"] = byteArrayOf(7, 7) }
        val store = store(fake, backgroundScope)

        store.onIntent(FacultyQuestionnaireIntent.LoadPicture("I9"))
        store.onIntent(FacultyQuestionnaireIntent.LoadPicture("I9"))
        store.onIntent(FacultyQuestionnaireIntent.LoadPicture("missing"))
        store.onIntent(FacultyQuestionnaireIntent.LoadPicture("missing"))

        assertEquals(listOf("fetch I9", "fetch missing"), fake.calls)
        assertContentEquals(byteArrayOf(7, 7), store.state.value.pictures["I9"])
        assertNull(store.state.value.pictures["missing"])
    }

    // ---- The data layer against a mock server -------------------------------------------------------------------------

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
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
    private fun lineOf(request: HttpRequestData) = "${request.method.value} ${request.url.encodedPath}"

    @Test
    fun theQuestionnaireIsReadWithItsItemsChoicesAndPictures() = runTest {
        answers["GET /v1/keys/K1/questionnaire"] =
            """{"key":{"id":"K1","name":"Midterm","questions":2,"choices":3},"items":[{"item_no":1,"body":"Q1","image":{"id":"I1","alt":"Map"},"choices":[{"position":1,"body":"A","image":null},{"position":2,"body":"","image":{"id":"I2","alt":""}},{"position":3,"body":""}]},{"item_no":2,"body":"","image":null,"choices":[]}],"complete":false}"""

        val loaded = FacultyQuestionnaireServerRepository(api(), "K1").load()

        assertEquals("GET /v1/keys/K1/questionnaire", lineOf(seen.single()))
        assertEquals("Midterm", loaded.key.name)
        assertEquals(FacultyQuestionnairePictureRef("I1", "Map"), loaded.items[0].image)
        assertEquals("I2", loaded.items[0].choices[1].image?.id)
        assertEquals(2, loaded.items.size)
        assertFalse(loaded.complete)
    }

    @Test
    fun anItemIsSavedWithAPutOfTheTextAndTheChoices() = runTest {
        val input = facultyQuestionnaireInputOf(validDraft().copy(imageAlt = " Chart ", choices = validDraft().choices.take(2)))!!

        FacultyQuestionnaireServerRepository(api(), "K1").saveItem(2, input)

        assertEquals("PUT /v1/keys/K1/questionnaire/items/2", lineOf(seen.single()))
        assertEquals("""{"body":"What is 2 + 2?","image_alt":"Chart","choices":[{"body":"Answer 1","image_alt":""},{"body":"Answer 2","image_alt":""}]}""", bodyOf(seen.single()))
    }

    @Test
    fun picturesAreSentAsBase64AndRemovedWithDelete() = runTest {
        val repository = FacultyQuestionnaireServerRepository(api(), "K1")

        repository.putPicture(3, FacultyQuestionnaireTarget.Question, byteArrayOf(1, 2, 3), "A graph")
        repository.putPicture(3, FacultyQuestionnaireTarget.Choice(2), byteArrayOf(1, 2, 3), "")
        repository.removePicture(3, FacultyQuestionnaireTarget.Question)
        repository.removePicture(3, FacultyQuestionnaireTarget.Choice(2))

        assertEquals(
            listOf(
                "PUT /v1/keys/K1/questionnaire/items/3/image", "PUT /v1/keys/K1/questionnaire/items/3/choices/2/image",
                "DELETE /v1/keys/K1/questionnaire/items/3/image", "DELETE /v1/keys/K1/questionnaire/items/3/choices/2/image",
            ),
            seen.map(::lineOf),
        )
        assertEquals("""{"image_base64":"AQID","alt":"A graph"}""", bodyOf(seen[0]))
        assertEquals("""{"image_base64":"AQID"}""", bodyOf(seen[1]), "no alt text is left out")
    }

    @Test
    fun aPictureIsReadThroughTheFetcherAndWithoutOneItIsNull() = runTest {
        val asked = mutableListOf<String>()
        val withFetcher = FacultyQuestionnaireServerRepository(api(), "K1", FacultyQuestionnairePictureFetcher { imageId -> asked += imageId; byteArrayOf(5) })

        assertContentEquals(byteArrayOf(5), withFetcher.picture("I1"))
        assertEquals(listOf("I1"), asked)
        assertNull(FacultyQuestionnaireServerRepository(api(), "K1").picture("I1"))
    }
}
