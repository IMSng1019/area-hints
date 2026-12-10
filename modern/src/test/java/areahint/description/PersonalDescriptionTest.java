package areahint.description;

import areahint.data.AreaData;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class PersonalDescriptionTest {
    @TempDir Path folders;

    @Test void areaUsesTheCurrentWorldDimensionAndSharedSurfaceName() {
        Path database = folders.resolve("personal/database");
        write(database.resolve("overworld/Harbor.json"), "A", "Shared quay");
        write(database.resolve("the_nether/Harbor.json"), "B", "Another dimension");
        write(folders.resolve("other/database/overworld/Harbor.json"), "C", "Another server");
        AreaData area = new AreaData();
        area.setName("Pier");
        area.setSurfacename("Harbor");
        assertEquals(new DescriptionFileManager.Book("Harbor", "A", "Shared quay"),
            DescriptionFileManager.readCurrentBook(database, "overworld", area, "Mainland"));
    }

    @Test void aMissingAreaDescriptionNeverFallsBackToTheDimensionBook() {
        Path database = folders.resolve("database");
        write(database.resolve("Mainland.json"), "B", "Dimension text");
        AreaData area = new AreaData();
        area.setName("Old village");
        area.setSurfacename(" ");
        assertEquals(new DescriptionFileManager.Book("Old village", null, null),
            DescriptionFileManager.readCurrentBook(database, "overworld", area, "Mainland"));
        write(database.resolve("overworld/Old village.json"), "A", "Village text");
        assertEquals(new DescriptionFileManager.Book("Old village", "A", "Village text"),
            DescriptionFileManager.readCurrentBook(database, "overworld", area, "Mainland"));
        assertEquals(new DescriptionFileManager.Book("Mainland", "B", "Dimension text"),
            DescriptionFileManager.readCurrentBook(database, "overworld", null, "Mainland"));
    }

    private static void write(Path file, String author, String text) {
        DescriptionData data = new DescriptionData();
        data.setAuthor(author);
        data.setDescription(text);
        assertTrue(DescriptionFileManager.writeDescription(file, data));
    }
}
