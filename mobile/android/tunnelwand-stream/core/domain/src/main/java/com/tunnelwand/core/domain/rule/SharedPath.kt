package com.tunnelwand.core.domain.rule

/**
 * The desktop identifies files by absolute path, and the folders above a shared
 * folder can name the desktop's user. Anything shown or shared is built here, so
 * that it starts at the shared folder's own name.
 */
object SharedPath {

    /** A folder listed at the top level: its name and its absolute path. */
    data class Root(val name: String, val path: String)

    /** One step of a breadcrumb: what it reads and the folder it opens. */
    data class Crumb(val name: String, val path: String)

    /** The last segment of [path]. */
    fun name(path: String): String {
        val separators = separators(path)
        return path.trimEnd(*separators).let { trimmed ->
            trimmed.substring(trimmed.lastIndexOfAny(separators) + 1)
        }
    }

    /**
     * The steps from the shared folder down to [path]. When no shared folder
     * contains it, only its own name is returned, never a parent.
     */
    fun crumbs(path: String, roots: List<Root>): List<Crumb> {
        if (path.isBlank()) return emptyList()
        val target = comparable(path)
        val root = roots
            .filter { contains(comparable(it.path), target) }
            .maxByOrNull { comparable(it.path).length }
            ?: return listOf(Crumb(name(path), path))

        val separators = separators(path)
        val crumbs = mutableListOf(Crumb(name(root.path).ifBlank { root.name }, root.path))
        // Offsets are kept against the original path, so each step stays openable.
        var start = path.length - target.length + comparable(root.path).length
        while (start < path.length) {
            if (path[start] in separators) {
                start++
                continue
            }
            val end = path.indexOfAny(separators, start).takeIf { it >= 0 } ?: path.length
            crumbs += Crumb(path.substring(start, end), path.substring(0, end))
            start = end
        }
        return crumbs
    }

    /** [path] as it may be shown, e.g. `Music/Album/song.mp3`. */
    fun display(path: String, roots: List<Root>): String =
        crumbs(path, roots).joinToString("/") { it.name }

    /** Without the `\\?\` prefix a Windows desktop adds to resolved paths, or a trailing separator. */
    private fun comparable(path: String): String =
        path.removePrefix(WINDOWS_VERBATIM_PREFIX).trimEnd(*separators(path))

    private fun contains(root: String, path: String): Boolean = when {
        !path.startsWith(root) -> false
        path.length == root.length -> true
        // A root of "/" trims to nothing.
        else -> path[root.length] in separators(path)
    }

    /** A backslash is an ordinary character in a Linux or macOS file name. */
    private fun separators(path: String): CharArray =
        if (isWindows(path)) charArrayOf('\\', '/') else charArrayOf('/')

    private fun isWindows(path: String): Boolean =
        path.startsWith("\\\\") || (path.length >= 2 && path[1] == ':' && path[0].isLetter())

    private const val WINDOWS_VERBATIM_PREFIX = "\\\\?\\"
}
