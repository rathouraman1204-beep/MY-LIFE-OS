package life.os.mobile

import kotlinx.coroutines.runBlocking
import life.os.mobile.jarvis.DisconnectedJarvisGateway
import life.os.mobile.jarvis.JarvisConnection
import life.os.mobile.jarvis.PreviewJarvisGateway
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisGatewayTest {
    @Test
    fun disconnectedGatewayDoesNotPretendToAnswer() = runBlocking {
        val reply = DisconnectedJarvisGateway().reply("How much did I spend?")
        assertEquals(JarvisConnection.Disconnected, reply.connection)
        assertFalse(reply.preview)
        assertTrue(reply.content.contains("No model was called"))
        assertFalse(reply.content.contains("spent"))
    }

    @Test
    fun previewGatewayLabelsTheResponse() = runBlocking {
        val reply = PreviewJarvisGateway().reply("Show a code plan")
        assertEquals(JarvisConnection.Preview, reply.connection)
        assertTrue(reply.preview)
        assertTrue(reply.content.startsWith("Preview only"))
    }
}
