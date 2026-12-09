package dev.jaysonguillen.opticbubbles.ui

/** A faculty member the school can name to check and change an answer key. [id] is the school's id for the person. */
class KeyFacultyMember(val id: String, val name: String)

/** Who may change a school key: the faculty member who made it ([owner]), those an admin [named], and the other faculty of the subject who could still be added. */
class KeyFacultyChoices(val owner: String?, val named: List<KeyFacultyMember>, val available: List<KeyFacultyMember>)
