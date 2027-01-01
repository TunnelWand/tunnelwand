package com.tunnelwand.core.data.adapter

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectorySizesTest {

    @Test
    fun `sizeOf sums files recursively and is zero for missing`() {
        assertEquals(0L, sizeOf(File("/no/such/path/here")))

        val root = Files.createTempDirectory("tw-size").toFile()
        File(root, "a.bin").writeBytes(ByteArray(100))
        val sub = File(root, "sub").apply { mkdirs() }
        File(sub, "b.bin").writeBytes(ByteArray(50))

        assertEquals(150L, sizeOf(root))
        root.deleteRecursively()
    }

    @Test
    fun `clearContents empties a directory but keeps it`() {
        val root = Files.createTempDirectory("tw-clear").toFile()
        File(root, "a.bin").writeBytes(ByteArray(10))
        File(File(root, "sub").apply { mkdirs() }, "b.bin").writeBytes(ByteArray(10))

        assertTrue(clearContents(root))
        assertTrue(root.exists())
        assertTrue(root.listFiles()!!.isEmpty())
        // A directory that is not there is already clear.
        assertTrue(clearContents(File(root, "ghost")))
        root.deleteRecursively()
    }
}
