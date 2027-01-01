package com.tunnelwand.core.domain.rule

import com.tunnelwand.core.domain.rule.SharedPath.Crumb
import com.tunnelwand.core.domain.rule.SharedPath.Root
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedPathTest {

    private val music = Root("Music", "/home/alice/Music")

    @Test
    fun `crumbs start at the shared folder`() {
        assertEquals(
            listOf(
                Crumb("Music", "/home/alice/Music"),
                Crumb("Jazz", "/home/alice/Music/Jazz"),
                Crumb("Live", "/home/alice/Music/Jazz/Live"),
            ),
            SharedPath.crumbs("/home/alice/Music/Jazz/Live", listOf(music)),
        )
    }

    @Test
    fun `a file reads from the shared folder down`() {
        assertEquals("Music/a.mp3", SharedPath.display("/home/alice/Music/a.mp3", listOf(music)))
        assertEquals("Music", SharedPath.display("/home/alice/Music", listOf(music)))
    }

    @Test
    fun `the innermost shared folder wins`() {
        val roots = listOf(Root("alice", "/home/alice"), music)

        assertEquals("Music/a.mp3", SharedPath.display("/home/alice/Music/a.mp3", roots))
    }

    @Test
    fun `without a matching root no parent is shown`() {
        assertEquals("a.mp3", SharedPath.display("/home/alice/Music/a.mp3", emptyList()))
        // A sibling whose name only begins like the shared folder.
        assertEquals("a.mp3", SharedPath.display("/home/alice/Music2/a.mp3", listOf(music)))
    }

    @Test
    fun `a trailing separator on the shared folder does not matter`() {
        val roots = listOf(Root("Music", "/home/alice/Music/"))

        assertEquals("Music/a.mp3", SharedPath.display("/home/alice/Music/a.mp3", roots))
    }

    @Test
    fun `windows paths, including resolved ones, are trimmed too`() {
        val roots = listOf(Root("Videos", "C:\\Users\\alice\\Videos"))

        assertEquals("Videos/a.mp4", SharedPath.display("C:\\Users\\alice\\Videos\\a.mp4", roots))
        assertEquals(
            listOf(
                Crumb("Videos", "C:\\Users\\alice\\Videos"),
                Crumb("Trips", "\\\\?\\C:\\Users\\alice\\Videos\\Trips"),
            ),
            SharedPath.crumbs("\\\\?\\C:\\Users\\alice\\Videos\\Trips", roots),
        )
        assertEquals("a.mp4", SharedPath.name("C:\\Users\\alice\\a.mp4"))
    }

    @Test
    fun `a backslash in a linux name is part of the name`() {
        assertEquals("a\\b.txt", SharedPath.name("/home/alice/a\\b.txt"))
    }
}
