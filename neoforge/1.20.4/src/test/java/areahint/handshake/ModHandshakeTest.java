package areahint.handshake;

import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModHandshakeTest {
    @Test
    void acceptsSameOrNewerReleaseIncludingBuildMetadata() {
        assertTrue(ModHandshake.isCompatible("4.10", "4.9.15"));
        assertTrue(ModHandshake.isCompatible("4.9+client.2", "4.9.0+server.1"));
        assertFalse(ModHandshake.isCompatible("4.9.9", "4.10"));
    }

    @Test
    void appliesSemanticPrereleaseOrdering() {
        assertTrue(ModHandshake.isCompatible("5.0-rc.10", "5.0-rc.2"));
        assertTrue(ModHandshake.isCompatible("5.0.0", "5.0.0-rc.10"));
        assertFalse(ModHandshake.isCompatible("5.0.0-beta", "5.0.0"));
        assertFalse(ModHandshake.isCompatible("5.0-1", "5.0-alpha"));
        assertFalse(ModHandshake.isCompatible("5.0-alpha", "5.0-alpha.1"));
    }

    @Test
    void rejectsMalformedOrOverflowingVersionComponents() {
        assertFalse(ModHandshake.isCompatible("4..10", "4.9"));
        assertFalse(ModHandshake.isCompatible("next", "4.9"));
        assertFalse(ModHandshake.isCompatible("5.2147483648", "4.9"));
    }

    @Test
    void checksProtocolAndEveryHandshakeByte() {
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        try {
            ModHandshake.VersionPayload response = new ModHandshake.VersionPayload(ModHandshake.PROTOCOL_VERSION, "4.10");
            response.write(buf);
            assertEquals(response, ModHandshake.VersionPayload.read(buf));
            assertTrue(response.acceptedBy("4.9"));
            assertFalse(new ModHandshake.VersionPayload(0, "4.10").acceptedBy("4.9"));
            buf.clear();
            response.write(buf);
            buf.writeByte(1);
            assertThrows(IllegalArgumentException.class, () -> ModHandshake.VersionPayload.read(buf));
            buf.clear();
            buf.writeVarInt(1);
            buf.writeString("1".repeat(ModHandshake.MAX_VERSION_LENGTH + 1));
            assertThrows(RuntimeException.class, () -> ModHandshake.VersionPayload.read(buf));
        } finally {
            buf.release();
        }
    }
}
