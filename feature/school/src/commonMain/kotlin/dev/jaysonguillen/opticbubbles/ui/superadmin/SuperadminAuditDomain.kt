package dev.jaysonguillen.opticbubbles.ui

// The activity log: who did what and when, in pages, and the check that the record was not changed afterwards.

/** The filters of the log: the start of the action names to keep, and the words for the chip. */
internal val AUDIT_FILTERS = listOf("" to "Everything", "auth." to "Sign-ins", "user." to "People", "key." to "Answer keys", "scan." to "Scans", "student_page." to "Student pages")

interface SuperadminAuditRepository {
    suspend fun page(before: Long?, actionPrefix: String): AuditPage
    suspend fun verify(): AuditCheck
}

class LoadAuditPage(private val repository: SuperadminAuditRepository) {
    /** [before] is the cursor of the page before this one (null for the newest). */
    suspend operator fun invoke(before: Long?, actionPrefix: String): SchoolOutcome<AuditPage> = schoolOutcomeOf { repository.page(before, actionPrefix) }
}

class VerifyAuditRecord(private val repository: SuperadminAuditRepository) {
    suspend operator fun invoke(): SchoolOutcome<AuditCheck> = schoolOutcomeOf { repository.verify() }
}

class SuperadminAuditServerRepository(private val api: SchoolApi) : SuperadminAuditRepository {
    override suspend fun page(before: Long?, actionPrefix: String) = api.audit(before, actionPrefix)
    override suspend fun verify() = api.verifyAudit()
}

fun auditCheckLine(check: AuditCheck): String =
    if (check.intact) "The record is intact: all ${check.entriesChecked} entries are as they were written."
    else "The record was changed: entry ${check.firstBrokenEntryId} ${check.problem ?: "doesn't fit"}. Tell your developer."
