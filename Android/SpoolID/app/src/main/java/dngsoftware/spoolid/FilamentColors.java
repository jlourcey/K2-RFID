package dngsoftware.spoolid;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Named filament colours from the major manufacturers.
 *
 * The list lives in assets/filament_colors.json, built from SpoolmanDB
 * (https://github.com/Donkie/SpoolmanDB, MIT licence) by tools/build_filament_colors.py.
 */
public final class FilamentColors {

    /** One named colour, e.g. JAYO "Mint Green" #7FFFD4 (PETG). */
    public static final class Entry {
        public final String brand;      // "" for the basic colours
        public final String name;
        public final String hex;        // 6 hex digits, no '#'
        public final String materials;  // e.g. "PLA, PETG" (may be empty)

        Entry(String brand, String name, String hex, String materials) {
            this.brand = brand;
            this.name = name;
            this.hex = hex;
            this.materials = materials;
        }
    }

    /** Index 0 of {@link #groupNames()} is the basic colours, index 1 is every manufacturer. */
    public static final int GROUP_BASIC = 0;
    public static final int GROUP_ALL = 1;

    private static FilamentColors instance;

    private final List<String> groupNames = new ArrayList<>();
    private final List<List<Entry>> groups = new ArrayList<>();
    private final List<Entry> all = new ArrayList<>();
    private String source = "";

    /** Loads the list once and keeps it in memory. Call from a background thread the first time. */
    public static synchronized FilamentColors get(Context context) {
        if (instance == null) {
            instance = new FilamentColors(context.getApplicationContext());
        }
        return instance;
    }

    private FilamentColors(Context context) {
        try (InputStream is = context.getAssets().open("filament_colors.json")) {
            load(readAll(is), context.getString(R.string.basic_colors), context.getString(R.string.all_manufacturers));
        } catch (Exception ignored) {
            // Leave the lists empty; the dialog still offers the custom colour picker.
        }
    }

    /** Package-private so unit tests can feed JSON directly. */
    FilamentColors(String json, String basicLabel, String allLabel) throws Exception {
        load(json, basicLabel, allLabel);
    }

    private void load(String json, String basicLabel, String allLabel) throws Exception {
        JSONObject root = new JSONObject(json);
        source = root.optString("source", "");

        List<Entry> basic = new ArrayList<>();
        JSONArray b = root.getJSONArray("basic");
        for (int i = 0; i < b.length(); i++) {
            JSONArray c = b.getJSONArray(i);
            basic.add(new Entry("", c.getString(0), c.getString(1), ""));
        }
        groupNames.add(basicLabel);
        groups.add(basic);
        groupNames.add(allLabel);
        groups.add(all);

        JSONArray brands = root.getJSONArray("brands");
        for (int i = 0; i < brands.length(); i++) {
            JSONObject br = brands.getJSONObject(i);
            String brand = br.getString("name");
            JSONArray cols = br.getJSONArray("colors");
            List<Entry> list = new ArrayList<>(cols.length());
            for (int j = 0; j < cols.length(); j++) {
                JSONArray c = cols.getJSONArray(j);
                list.add(new Entry(brand, c.getString(0), c.getString(1), c.optString(2, "")));
            }
            groupNames.add(brand);
            groups.add(list);
            all.addAll(list);
        }
    }

    public List<String> groupNames() {
        return Collections.unmodifiableList(groupNames);
    }

    public String source() {
        return source;
    }

    /**
     * Colours in a group, filtered by a search text. The search matches the colour name,
     * the brand, the material or the hex code, and every word must match ("jayo mint").
     */
    public List<Entry> search(int group, String query) {
        List<Entry> src = (group >= 0 && group < groups.size()) ? groups.get(group) : all;
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT).replace("#", "");
        if (q.isEmpty()) return src;
        String[] words = q.split("\\s+");
        List<Entry> out = new ArrayList<>();
        for (Entry e : src) {
            String hay = (e.name + " " + e.brand + " " + e.materials + " " + e.hex).toLowerCase(Locale.ROOT);
            boolean ok = true;
            for (String w : words) {
                if (!hay.contains(w)) {
                    ok = false;
                    break;
                }
            }
            if (ok) out.add(e);
        }
        return out;
    }

    /**
     * Find the group for a brand name from the printer's filament list, ignoring case,
     * spaces and punctuation (so "Jayo" matches "JAYO" and "Bambu" matches "Bambu Lab").
     *
     * @return the group index, or GROUP_BASIC if no manufacturer matches.
     */
    public int groupForBrand(String brand) {
        String want = squash(brand);
        if (want.isEmpty()) return GROUP_BASIC;
        for (int i = 2; i < groupNames.size(); i++) {
            if (squash(groupNames.get(i)).equals(want)) return i;
        }
        for (int i = 2; i < groupNames.size(); i++) {
            String g = squash(groupNames.get(i));
            if (g.startsWith(want) || want.startsWith(g)) return i;
        }
        return GROUP_BASIC;
    }

    /**
     * The name for an exact hex code, preferring the given brand, e.g. ("7FFFD4", "Jayo") →
     * "Mint Green". Returns null if no listed colour has exactly that code.
     */
    public String nameFor(String hex, String brand) {
        if (hex == null) return null;
        String h = hex.replace("#", "").toUpperCase(Locale.ROOT);
        int g = groupForBrand(brand);
        if (g > GROUP_ALL) {
            for (Entry e : groups.get(g)) {
                if (e.hex.equalsIgnoreCase(h)) return e.name;
            }
        }
        for (Entry e : groups.get(GROUP_BASIC)) {
            if (e.hex.equalsIgnoreCase(h)) return e.name;
        }
        return null;
    }

    static String squash(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String readAll(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toString(StandardCharsets.UTF_8.name());
    }
}
