package areahint.handshake;

import net.minecraft.text.ClickEvent;

final class HandshakeDownloadLink {
    static ClickEvent clickEvent() {
        return new ClickEvent.OpenUrl(java.net.URI.create(ModHandshake.DOWNLOAD_URL));
    }
}
