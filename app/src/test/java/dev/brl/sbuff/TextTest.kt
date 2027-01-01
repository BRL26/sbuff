package dev.brl.sbuff

import org.junit.Assert.assertEquals
import org.junit.Test

class TextTest {
    @Test
    fun splitsPlainWords() {
        assertEquals(listOf("alpine", "whoami"), ShellWords.split("alpine whoami"))
        assertEquals(listOf("android", "su", "-c", "id"), ShellWords.split("  android   su -c id "))
    }

    @Test
    fun keepsQuotedParts() {
        assertEquals(listOf("android", "su", "-c", "id -u"), ShellWords.split("android su -c \"id -u\""))
        assertEquals(listOf("echo", "a b"), ShellWords.split("echo 'a b'"))
        assertEquals(listOf("echo", ""), ShellWords.split("echo ''"))
        assertEquals(listOf("echo", "a b"), ShellWords.split("echo a\\ b"))
        assertEquals(emptyList<String>(), ShellWords.split("   "))
    }

    @Test
    fun quotesForShell() {
        assertEquals("whoami", ShellWords.shellQuote("whoami"))
        assertEquals("'id -u'", ShellWords.shellQuote("id -u"))
        assertEquals("'it'\\''s'", ShellWords.shellQuote("it's"))
        assertEquals("''", ShellWords.shellQuote(""))
    }

    @Test
    fun stripsAnsi() {
        assertEquals("hello", Ansi.strip("\u001B[1;32mhello\u001B[0m"))
        assertEquals("x", Ansi.strip("\u001B]0;title\u0007x"))
        assertEquals("plain", Ansi.strip("plain\r"))
    }
}
