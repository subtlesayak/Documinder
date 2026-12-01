package org.documinder.android.security

import javax.crypto.AEADBadTagException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class PasswordBoxTest {
    private val password = "a long synthetic password".toCharArray()
    private val contents = "Synthetic document archive".encodeToByteArray()

    @Test fun portableAuthenticatedEncryption() {
        val first = PasswordBox.seal(password, contents)
        val second = PasswordBox.seal(password, contents)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(contents, PasswordBox.open(password, first))
        assertArrayEquals(contents, PasswordBox.open(password, second))
    }

    @Test fun rejectsWrongPasswordAndAlteredCiphertext() {
        val box = PasswordBox.seal(password, contents)
        assertThrows(AEADBadTagException::class.java) { PasswordBox.open("a different synthetic password".toCharArray(), box) }
        box[box.lastIndex] = (box.last().toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { PasswordBox.open(password, box) }
    }

    @Test fun rejectsTruncationAndUnknownFormat() {
        val box = PasswordBox.seal(password, contents)
        assertThrows(IllegalArgumentException::class.java) { PasswordBox.open(password, box.copyOf(8)) }
        box[4] = 42
        assertThrows(IllegalArgumentException::class.java) { PasswordBox.open(password, box) }
    }
}
