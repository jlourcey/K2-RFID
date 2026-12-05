package dngsoftware.spoolid;

import android.nfc.FormatException;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;

import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * OpenSpool tag format (https://github.com/spuder/OpenSpool, docs/rfid.md).
 *
 * The tag is an NTAG215 or NTAG216 sticker holding one NDEF record whose MIME type is
 * "application/json". The JSON has seven fields and every value is a string:
 *
 * <pre>
 * {"protocol":"openspool","version":"1.0","type":"PLA","color_hex":"FFAABB",
 *  "brand":"Generic","min_temp":"220","max_temp":"240"}
 * </pre>
 *
 * color_hex is 6 hex digits with no leading '#'.
 */
public final class OpenSpool {

    public static final String MIME_TYPE = "application/json";
    public static final String PROTOCOL = "openspool";
    public static final String VERSION = "1.0";

    private OpenSpool() {
    }

    /** The data held by one OpenSpool tag. */
    public static final class Data {
        public String type = "PLA";
        public String colorHex = "FFFFFF";
        public String brand = "Generic";
        public String minTemp = "";
        public String maxTemp = "";

        public Data() {
        }

        public Data(String type, String colorHex, String brand, String minTemp, String maxTemp) {
            this.type = type;
            this.colorHex = colorHex;
            this.brand = brand;
            this.minTemp = minTemp;
            this.maxTemp = maxTemp;
        }

        /** Short one-line description for the status area, e.g. "Generic PLA  #FFAABB  220–240 °C". */
        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(brand).append(' ').append(type).append("  #").append(colorHex);
            if (!minTemp.isEmpty() || !maxTemp.isEmpty()) {
                sb.append("  ").append(minTemp).append('–').append(maxTemp).append(" °C");
            }
            return sb.toString();
        }
    }

    /** Build the JSON text that goes on the tag. */
    public static String toJson(Data d) throws Exception {
        JSONObject o = new JSONObject();
        o.put("protocol", PROTOCOL);
        o.put("version", VERSION);
        o.put("type", d.type);
        o.put("color_hex", cleanHex(d.colorHex));
        o.put("brand", d.brand);
        o.put("min_temp", d.minTemp);
        o.put("max_temp", d.maxTemp);
        return o.toString();
    }

    /** Parse JSON text from a tag. Returns null if it is not an OpenSpool record. */
    public static Data fromJson(String json) {
        try {
            JSONObject o = new JSONObject(json);
            if (!PROTOCOL.equalsIgnoreCase(o.optString("protocol", ""))) {
                return null;
            }
            Data d = new Data();
            d.type = o.optString("type", "");
            d.colorHex = cleanHex(o.optString("color_hex", "FFFFFF"));
            d.brand = o.optString("brand", "");
            // The spec uses strings, but accept numbers too in case another writer used them.
            d.minTemp = o.optString("min_temp", "");
            d.maxTemp = o.optString("max_temp", "");
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    /** Remove a leading '#', upper-case, and keep only the first 6 hex digits. */
    public static String cleanHex(String hex) {
        if (hex == null) return "FFFFFF";
        String h = hex.trim().replace("#", "").toUpperCase(Locale.ROOT);
        if (h.length() > 6) h = h.substring(0, 6);
        return h.matches("[0-9A-F]{6}") ? h : "FFFFFF";
    }

    public static NdefMessage toMessage(Data d) throws Exception {
        NdefRecord rec = NdefRecord.createMime(MIME_TYPE, toJson(d).getBytes(StandardCharsets.UTF_8));
        return new NdefMessage(new NdefRecord[]{rec});
    }

    /** True if this tag can hold NDEF data (already formatted, or blank and formattable). */
    public static boolean supports(Tag tag) {
        if (tag == null) return false;
        for (String tech : tag.getTechList()) {
            if (tech.equals(Ndef.class.getName()) || tech.equals(NdefFormatable.class.getName())) {
                return true;
            }
        }
        return false;
    }

    /** True if the tag already holds some NDEF data (uses the copy Android read when the tag was tapped). */
    public static boolean hasData(Tag tag) {
        Ndef ndef = Ndef.get(tag);
        if (ndef == null) return false;
        NdefMessage cached = ndef.getCachedNdefMessage();
        if (cached == null) return false;
        for (NdefRecord r : cached.getRecords()) {
            if (r.getTnf() != NdefRecord.TNF_EMPTY) return true;
        }
        return false;
    }

    /**
     * Read an OpenSpool record from the tag.
     *
     * @return the data, or null if the tag is empty or holds something else.
     */
    public static Data read(Tag tag) throws IOException, FormatException {
        Ndef ndef = Ndef.get(tag);
        if (ndef == null) return null;           // blank (unformatted) tag
        NdefMessage msg;
        try {
            ndef.connect();
            msg = ndef.getNdefMessage();
        } finally {
            try {
                ndef.close();
            } catch (IOException ignored) {
            }
        }
        if (msg == null) return null;
        for (NdefRecord r : msg.getRecords()) {
            if (r.getTnf() == NdefRecord.TNF_MIME_MEDIA
                    && MIME_TYPE.equalsIgnoreCase(new String(r.getType(), StandardCharsets.US_ASCII))) {
                Data d = fromJson(new String(r.getPayload(), StandardCharsets.UTF_8));
                if (d != null) return d;
            }
        }
        return null;
    }

    /** Result of a write, so the screen can show a helpful message. */
    public enum WriteResult { OK, NOT_NDEF, READ_ONLY, TOO_SMALL }

    /** Write an OpenSpool record, formatting a blank tag first if needed. */
    public static WriteResult write(Tag tag, Data d) throws Exception {
        NdefMessage msg = toMessage(d);
        int size = msg.toByteArray().length;

        Ndef ndef = Ndef.get(tag);
        if (ndef != null) {
            try {
                ndef.connect();
                if (!ndef.isWritable()) return WriteResult.READ_ONLY;
                if (ndef.getMaxSize() < size) return WriteResult.TOO_SMALL;
                ndef.writeNdefMessage(msg);
                return WriteResult.OK;
            } finally {
                try {
                    ndef.close();
                } catch (IOException ignored) {
                }
            }
        }

        NdefFormatable fmt = NdefFormatable.get(tag);
        if (fmt != null) {
            try {
                fmt.connect();
                fmt.format(msg);
                return WriteResult.OK;
            } finally {
                try {
                    fmt.close();
                } catch (IOException ignored) {
                }
            }
        }
        return WriteResult.NOT_NDEF;
    }
}
