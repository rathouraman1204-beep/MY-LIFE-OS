package life.os.mobile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GlassReadabilityTest {
    @Test
    fun glassSurfacesDoNotBlurTheirOwnText() {
        val source = File("src/main/java/life/os/mobile/core/designsystem/ChromiumChrome.kt").readText()
        val glass = source.substringAfter("fun Modifier.chromiumGlass").substringBefore("fun ChromiumNavigationBar")
        assertFalse(glass.contains(".blur("))
        assertFalse(glass.contains("hazeChild"))
        assertTrue(glass.contains("!colors.dark"))
    }
}
