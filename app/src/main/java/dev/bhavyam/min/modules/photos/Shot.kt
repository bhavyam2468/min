package dev.bhavyam.min.modules.photos

/** One image as photos search sees it: which it is, when it was taken, and where to open it. */
internal class Shot(val id: Long, val takenAt: Long, val kind: Kind) {

    /** What a day's images are called. */
    enum class Kind(val plural: String, val singular: String) {
        SCREENSHOT("Screenshots", "screenshot"),
        PHOTO("Photos", "photo"),
    }

    companion object {
        /** Screenshots and camera photos are told apart by where they are saved; every other image is not ours. */
        fun kindOf(relativePath: String?, name: String?): Kind? {
            val path = relativePath.orEmpty().lowercase()
            return when {
                "screenshot" in path || name.orEmpty().startsWith("Screenshot", ignoreCase = true) -> Kind.SCREENSHOT
                path.startsWith(CAMERA_ROOT) -> Kind.PHOTO
                else -> null
            }
        }

        private const val CAMERA_ROOT = "dcim/"
    }
}
