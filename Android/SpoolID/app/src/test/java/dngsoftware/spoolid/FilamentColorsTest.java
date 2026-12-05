package dngsoftware.spoolid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** Runs against the real assets/filament_colors.json that ships in the app. */
public class FilamentColorsTest {

    static FilamentColors lib;

    @BeforeClass
    public static void load() throws Exception {
        String json = new String(Files.readAllBytes(Paths.get("src/main/assets/filament_colors.json")), StandardCharsets.UTF_8);
        lib = new FilamentColors(json, "Basic colours", "All manufacturers");
    }

    @Test
    public void groupsStartWithBasicThenAll() {
        List<String> g = lib.groupNames();
        assertEquals("Basic colours", g.get(FilamentColors.GROUP_BASIC));
        assertEquals("All manufacturers", g.get(FilamentColors.GROUP_ALL));
        assertTrue("expected many manufacturers", g.size() > 50);
    }

    @Test
    public void findsJayoMintGreen() {
        int jayo = lib.groupForBrand("Jayo");                 // case-insensitive
        assertEquals("JAYO", lib.groupNames().get(jayo));
        List<FilamentColors.Entry> hits = lib.search(jayo, "mint");
        assertFalse(hits.isEmpty());
        assertEquals("Mint Green", hits.get(0).name);
        assertEquals("7FFFD4", hits.get(0).hex);
    }

    @Test
    public void searchAcrossAllManufacturersWithSeveralWords() {
        List<FilamentColors.Entry> hits = lib.search(FilamentColors.GROUP_ALL, "jayo mint");
        assertEquals(1, hits.size());
        assertEquals("JAYO", hits.get(0).brand);
    }

    @Test
    public void searchByHexCode() {
        assertFalse(lib.search(FilamentColors.GROUP_ALL, "#7FFFD4").isEmpty());
    }

    @Test
    public void brandMatchingIgnoresSpacesAndPunctuation() {
        assertEquals("Bambu Lab", lib.groupNames().get(lib.groupForBrand("bambu lab")));
        assertEquals("add:north", lib.groupNames().get(lib.groupForBrand("Addnorth")));
        assertEquals(FilamentColors.GROUP_BASIC, lib.groupForBrand("Generic"));
        assertEquals(FilamentColors.GROUP_BASIC, lib.groupForBrand(null));
    }

    @Test
    public void namesAColourReadFromATag() {
        assertEquals("Mint Green", lib.nameFor("7fffd4", "Jayo"));
        assertEquals("White", lib.nameFor("FFFFFF", "Generic"));    // falls back to basic colours
        assertNull(lib.nameFor("123457", "Generic"));
    }

    @Test
    public void everyHexIsValid() {
        for (FilamentColors.Entry e : lib.search(FilamentColors.GROUP_ALL, "")) {
            assertTrue(e.brand + " " + e.name + " " + e.hex, e.hex.matches("[0-9A-F]{6}"));
        }
    }
}
