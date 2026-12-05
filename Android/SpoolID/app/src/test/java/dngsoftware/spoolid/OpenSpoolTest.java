package dngsoftware.spoolid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

/** Checks the OpenSpool JSON against the example in the OpenSpool spec (docs/rfid.md). */
public class OpenSpoolTest {

    @Test
    public void buildsSpecJson() throws Exception {
        OpenSpool.Data d = new OpenSpool.Data("PLA", "#ffaabb", "Generic", "220", "240");
        JSONObject o = new JSONObject(OpenSpool.toJson(d));
        assertEquals("openspool", o.getString("protocol"));
        assertEquals("1.0", o.getString("version"));
        assertEquals("PLA", o.getString("type"));
        assertEquals("FFAABB", o.getString("color_hex"));   // no '#', upper case
        assertEquals("Generic", o.getString("brand"));
        assertEquals("220", o.get("min_temp"));             // strings, as in the spec
        assertEquals("240", o.get("max_temp"));
        assertEquals(7, o.length());
    }

    @Test
    public void parsesSpecExample() {
        String spec = "{\"protocol\":\"openspool\",\"version\":\"1.0\",\"type\":\"PLA\",\"color_hex\":\"FFAABB\","
                + "\"brand\":\"Generic\",\"min_temp\":\"220\",\"max_temp\":\"240\"}";
        OpenSpool.Data d = OpenSpool.fromJson(spec);
        assertNotNull(d);
        assertEquals("PLA", d.type);
        assertEquals("FFAABB", d.colorHex);
        assertEquals("Generic", d.brand);
        assertEquals("220", d.minTemp);
        assertEquals("240", d.maxTemp);
    }

    @Test
    public void acceptsNumericTemps() {
        OpenSpool.Data d = OpenSpool.fromJson("{\"protocol\":\"openspool\",\"type\":\"PETG\",\"min_temp\":230,\"max_temp\":250}");
        assertNotNull(d);
        assertEquals("230", d.minTemp);
        assertEquals("250", d.maxTemp);
    }

    @Test
    public void rejectsOtherJson() {
        assertNull(OpenSpool.fromJson("{\"protocol\":\"something-else\"}"));
        assertNull(OpenSpool.fromJson("not json"));
    }

    @Test
    public void roundTrip() throws Exception {
        OpenSpool.Data a = new OpenSpool.Data("PETG", "00ff00", "Creality", "220", "270");
        OpenSpool.Data b = OpenSpool.fromJson(OpenSpool.toJson(a));
        assertNotNull(b);
        assertEquals("00FF00", b.colorHex);
        assertEquals(a.type, b.type);
        assertEquals(a.brand, b.brand);
    }

    @Test
    public void cleansColour() {
        assertEquals("C12E1F", OpenSpool.cleanHex(" #c12e1f "));
        assertEquals("FFFFFF", OpenSpool.cleanHex("zzz"));
        assertEquals("FFFFFF", OpenSpool.cleanHex(null));
        assertEquals("112233", OpenSpool.cleanHex("11223344"));
    }
}
