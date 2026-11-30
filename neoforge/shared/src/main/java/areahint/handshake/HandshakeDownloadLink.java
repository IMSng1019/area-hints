package areahint.handshake;

import net.minecraft.text.ClickEvent;

final class HandshakeDownloadLink {
    static ClickEvent clickEvent() {
        return new ClickEvent(ClickEvent.Action.OPEN_URL, ModHandshake.DOWNLOAD_URL);
    }
}
