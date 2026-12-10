package areahint.world;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PersonalWorldFolderTest {
    @TempDir Path root;
    private final UUID player = UUID.randomUUID();

    @Test void reconnectsToTheSameAddressAndAccount() {
        assertEquals(PersonalWorldFolder.resolve(root, "Play.Example.Org:25565", player),
            PersonalWorldFolder.resolve(root, "play.example.org", player));
        assertEquals(PersonalWorldFolder.resolve(root, "[::1]:25565", player),
            PersonalWorldFolder.resolve(root, "::1", player));
    }

    @Test void separatesPortsAccountsAndServerCaches() {
        Path original = PersonalWorldFolder.resolve(root, "localhost", player);
        assertTrue(original.startsWith(root.resolve("personal")));
        assertNotEquals(original, PersonalWorldFolder.resolve(root, "localhost:25566", player));
        assertNotEquals(original, PersonalWorldFolder.resolve(root, "localhost", UUID.randomUUID()));
        assertNotEquals(PersonalWorldFolder.resolve(root, "[::1]:25566", player),
            PersonalWorldFolder.resolve(root, "::1", player));
    }

    @Test void importsOnlyDomainDataAndKeepsLaterEdits() throws Exception {
        Path old = java.nio.file.Files.createDirectory(root.resolve("example_TempWorld"));
        var book = java.nio.file.Files.createDirectories(old.resolve("database/overworld")).resolve("West.json");
        java.nio.file.Files.writeString(book, "{}");
        java.nio.file.Files.writeString(old.resolve("overworld.json"), "[]");
        java.nio.file.Files.writeString(old.resolve("approval-replies.json"), "{}");
        Path folder = PersonalWorldFolder.resolve(root, "example", player);
        PersonalWorldFolder.initialize(folder, old);
        assertEquals("{}", java.nio.file.Files.readString(folder.resolve("database/overworld/West.json")));
        assertFalse(java.nio.file.Files.exists(folder.resolve("approval-replies.json")));
        java.nio.file.Files.writeString(folder.resolve("overworld.json"), "[{}]");
        PersonalWorldFolder.initialize(folder, old);
        assertEquals("[{}]", java.nio.file.Files.readString(folder.resolve("overworld.json")));
        assertEquals("[]", java.nio.file.Files.readString(old.resolve("overworld.json")));
    }

    @Test void requiresAnIdentifiableServer() {
        assertThrows(IllegalArgumentException.class, () -> PersonalWorldFolder.resolve(root, " ", player));
        assertThrows(IllegalArgumentException.class, () -> PersonalWorldFolder.resolve(root, null, player));
    }
}
