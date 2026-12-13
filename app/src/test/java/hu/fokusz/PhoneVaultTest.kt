package hu.fokusz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class PhoneVaultTest {
    private fun frame(width: Int, height: Int, pixel: (Int, Int) -> Int): ByteBuffer {
        val bytes = ByteArray(width * height) { i -> pixel(i % width, i / width).coerceIn(0, 255).toByte() }
        return ByteBuffer.wrap(bytes)
    }

    private fun sig(width: Int = 160, height: Int = 120, pixel: (Int, Int) -> Int) =
        PhoneVaultStore.signature(frame(width, height, pixel), width, height, width, 1)

    private val ceiling: (Int, Int) -> Int = { x, y -> if ((x / 20 + y / 20) % 2 == 0) 200 else 60 }

    @Test fun sameViewMatches() {
        val a = sig(pixel = ceiling)
        val b = sig(pixel = ceiling)
        assertEquals(0.0, PhoneVaultStore.difference(a, b), 1e-9)
    }

    @Test fun slightlyDarkerViewStillMatches() {
        val a = sig(pixel = ceiling)
        val b = sig { x, y -> ceiling(x, y) - 15 }
        assertTrue(PhoneVaultStore.difference(a, b) < PhoneVaultStore.Sensitivity.HIGH.camera)
    }

    @Test fun differentViewDoesNotMatch() {
        val a = sig(pixel = ceiling)
        val b = sig { x, _ -> x * 255 / 160 }
        assertTrue(PhoneVaultStore.difference(a, b) > PhoneVaultStore.Sensitivity.LOW.camera)
    }

    @Test fun uniformDarkPlaceDetectsLight() {
        val drawer = sig { _, _ -> 10 }
        assertEquals(0.0, PhoneVaultStore.difference(drawer, sig { _, _ -> 12 }), .05)
        assertTrue(PhoneVaultStore.difference(drawer, sig { _, _ -> 150 }) > PhoneVaultStore.Sensitivity.LOW.camera)
        assertTrue(PhoneVaultStore.difference(drawer, sig(pixel = ceiling)) > PhoneVaultStore.Sensitivity.LOW.camera)
    }

    @Test fun signatureHasFixedSize() {
        assertEquals(PhoneVaultStore.COLS * PhoneVaultStore.ROWS, sig(640, 480, ceiling).size)
    }

    @Test fun tiltAngle() {
        val flat = floatArrayOf(0f, 0f, 9.81f)
        assertEquals(0.0, PhoneVaultStore.angle(flat, flat), 1e-6)
        assertEquals(90.0, PhoneVaultStore.angle(flat, floatArrayOf(0f, 9.81f, 0f)), 1e-6)
        assertEquals(180.0, PhoneVaultStore.angle(flat, floatArrayOf(0f, 0f, -9.81f)), 1e-6)
        val slightly = floatArrayOf(0f, 9.81f * Math.sin(Math.toRadians(10.0)).toFloat(), 9.81f * Math.cos(Math.toRadians(10.0)).toFloat())
        assertEquals(10.0, PhoneVaultStore.angle(flat, slightly), .01)
    }
}
