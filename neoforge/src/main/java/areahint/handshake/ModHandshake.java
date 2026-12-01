package areahint.handshake;

import areahint.Areashint;
import areahint.platform.ModPlatform;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 配置阶段的协议与版本号采用与 1.20.4 基线相同的字段顺序。 */
public final class ModHandshake {
    public static final String DOWNLOAD_URL = "https://modrinth.com/mod/area-hints";
    public static final int PROTOCOL_VERSION = 1;
    public static final int MAX_VERSION_LENGTH = 128;
    public static final Identifier CHANNEL = Identifier.tryParse(Areashint.MOD_ID + ":required_mod_handshake");
    private static final Pattern VERSION = Pattern.compile(
            "([0-9]+(?:\\.[0-9]+)*)(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?");

    private ModHandshake() {}

    public static String localVersion() {
        return ModPlatform.modVersion(Areashint.MOD_ID).orElseThrow();
    }

    public static boolean isCompatible(String clientVersion, String serverVersion) {
        if (clientVersion == null || serverVersion == null || clientVersion.length() > MAX_VERSION_LENGTH
                || serverVersion.length() > MAX_VERSION_LENGTH) {
            return false;
        }
        Matcher client = VERSION.matcher(clientVersion);
        Matcher server = VERSION.matcher(serverVersion);
        if (!client.matches() || !server.matches()) {
            return false;
        }
        // 发行号按数字分段比较，缺失的尾段视作零，构建元数据不参与比较。
        try {
            int[] left = Arrays.stream(client.group(1).split("\\.")).mapToInt(Integer::parseInt).toArray();
            int[] right = Arrays.stream(server.group(1).split("\\.")).mapToInt(Integer::parseInt).toArray();
            for (int i = 0; i < Math.max(left.length, right.length); i++) {
                int a = i < left.length ? left[i] : 0;
                int b = i < right.length ? right[i] : 0;
                if (a != b) {
                    return a > b;
                }
            }
        } catch (NumberFormatException overflow) {
            return false;
        }
        if (client.group(2) == null || server.group(2) == null) {
            return client.group(2) == null;
        }
        // 预发布数字标识低于文本标识；前缀相同时，较长的预发布序列更新。
        String[] left = client.group(2).split("\\.");
        String[] right = server.group(2).split("\\.");
        for (int i = 0; i < Math.min(left.length, right.length); i++) {
            boolean a = left[i].matches("[0-9]+");
            boolean b = right[i].matches("[0-9]+");
            if (a != b) {
                return b;
            }
            int order = a ? new BigInteger(left[i]).compareTo(new BigInteger(right[i])) : left[i].compareTo(right[i]);
            if (order != 0) {
                return order > 0;
            }
        }
        return left.length >= right.length;
    }

    record VersionPayload(CustomPayload.Id<VersionPayload> payloadId, int protocol, String version) implements CustomPayload {
        static final CustomPayload.Id<VersionPayload> TYPE = new CustomPayload.Id<>(CHANNEL);
        static final CustomPayload.Id<VersionPayload> REPLY = new CustomPayload.Id<>(
                Identifier.tryParse(Areashint.MOD_ID + ":required_mod_handshake_reply"));

        VersionPayload(int protocol, String version) {
            this(TYPE, protocol, version);
        }
        boolean acceptedBy(String serverVersion) {
            return protocol == PROTOCOL_VERSION && isCompatible(version, serverVersion);
        }

        static VersionPayload read(PacketByteBuf buf) {
            return read(TYPE, buf);
        }

        static VersionPayload read(CustomPayload.Id<VersionPayload> type, PacketByteBuf buf) {
            VersionPayload payload = new VersionPayload(type, buf.readVarInt(), buf.readString(MAX_VERSION_LENGTH));
            if (buf.isReadable()) {
                throw new IllegalArgumentException("域名模组版本信息包含多余数据");
            }
            return payload;
        }

        @Override
        public CustomPayload.Id<VersionPayload> getId() {
            return payloadId;
        }

        public void write(PacketByteBuf buf) {
            buf.writeVarInt(protocol);
            buf.writeString(version, MAX_VERSION_LENGTH);
        }
    }
}
