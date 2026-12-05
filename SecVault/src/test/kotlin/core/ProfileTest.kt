package core

import core.models.Result
import core.service.ProfileImages
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import repository.user.UserProfile
import repository.user.impl.UserProfileRepositoryImpl
import testutil.TestVault
import kotlin.test.*

class ProfileTest {

    private fun png(width: Int, height: Int): ByteArray {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.clear(0xFF6E3CF6.toInt())
        return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
    }

    @Test
    fun `profile is saved, updated and read back`() = runBlocking {
        val vault = TestVault()
        val userId = vault.createUser()
        val profiles = UserProfileRepositoryImpl(vault.db, org.slf4j.LoggerFactory.getLogger("test"))

        assertEquals(UserProfile(), (profiles.find(userId) as Result.Success).data, "no row yet means defaults")

        val avatar = ProfileImages.avatar(png(400, 300))
        profiles.save(userId, UserProfile(displayName = "  Shade  ", avatar = avatar, backgroundOpacity = 0.3f, backgroundBlur = 10))
        val first = (profiles.find(userId) as Result.Success).data
        assertEquals("Shade", first.displayName, "name is trimmed")
        assertContentEquals(avatar, first.avatar)
        assertEquals(0.3f, first.backgroundOpacity)
        assertEquals(10, first.backgroundBlur)

        profiles.save(userId, first.copy(displayName = "", avatar = null))
        val second = (profiles.find(userId) as Result.Success).data
        assertNull(second.displayName, "an empty name falls back to the account name")
        assertNull(second.avatar)
    }

    @Test
    fun `profile pictures are cropped square and backgrounds scaled down`() {
        val avatar = Image.makeFromEncoded(ProfileImages.avatar(png(400, 300)))
        assertEquals(256, avatar.width)
        assertEquals(256, avatar.height)

        val background = Image.makeFromEncoded(ProfileImages.background(png(4000, 1000)))
        assertEquals(2560, background.width)
        assertEquals(640, background.height)

        val small = Image.makeFromEncoded(ProfileImages.background(png(800, 600)))
        assertEquals(800, small.width, "small images aren't enlarged")
    }

    @Test
    fun `non-images are rejected with a clear message`() {
        val error = assertFailsWith<IllegalArgumentException> { ProfileImages.avatar("not an image".toByteArray()) }
        assertTrue(error.message!!.contains("isn't an image"))
    }
}
