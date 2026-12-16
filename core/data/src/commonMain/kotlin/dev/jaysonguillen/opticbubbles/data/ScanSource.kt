package dev.jaysonguillen.opticbubbles.data

/** How a score was checked. [code] is what the database and the school's server store. */
enum class ScanSource(val code: String, val label: String) {
    /** A sheet read live by the camera. */
    Camera("camera", "Camera scan"),

    /** A picture of a sheet, taken earlier and chosen from the gallery or a file. */
    Upload("upload", "Uploaded picture"),

    /** An assessment taken on screen; these only ever come down from the school. */
    Online("online", "Online assessment"),
    ;

    companion object {
        /** Null or a code this version doesn't know reads as [Camera], the way every score made before the tag existed does. */
        fun fromCode(code: String?): ScanSource = entries.firstOrNull { it.code == code } ?: Camera
    }
}
