package pl.autorynek;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Util {
    private static final Map<String, Pattern> CACHE = new HashMap<>();
    private static final Pattern EXACT =
            Pattern.compile("(?i)cena.*?\\(\\$?\\s*([0-9][0-9.,\\u00a0 ]*)\\)");

    private static Pattern pat(String src) {
        if (CACHE.containsKey(src)) return CACHE.get(src);
        Pattern p;
        try { p = Pattern.compile(src); } catch (Exception e) { p = null; }
        CACHE.put(src, p);
        return p;
    }

    /** Surowe lore: zwykły tekst, bez kolorów, bez pustych linii. */
    public static List<String> rawLore(ItemStack st) {
        LoreComponent lc = st.get(DataComponentTypes.LORE);
        if (lc == null) return List.of();
        return lc.lines().stream().map(t -> t.getString().trim()).filter(s -> !s.isEmpty()).toList();
    }

    /**
     * Lore do porównywania: bez separatorów, bez linii dokładanych przez rynek
     * (Sprzedający / Cena / Kliknij...), z datami zamienionymi na "#".
     * Linie typu "Pozostałe użycia: 10" zostają, więc 10/10 i brak użyć to różne przedmioty.
     */
    public static List<String> baseLore(List<String> raw, List<String> extraIgnore) {
        List<Pattern> ignore = new ArrayList<>();
        for (String s : AutoRynek.config.loreIgnore) { Pattern p = pat(s); if (p != null) ignore.add(p); }
        if (extraIgnore != null) for (String s : extraIgnore) { Pattern p = pat(s); if (p != null) ignore.add(p); }
        List<Pattern> mask = new ArrayList<>();
        for (String s : AutoRynek.config.loreMask) { Pattern p = pat(s); if (p != null) mask.add(p); }

        List<String> out = new ArrayList<>();
        for (String line : raw) {
            if (!pat(".*[\\p{L}\\p{N}].*").matcher(line).matches()) continue; // linie-separatory
            boolean drop = false;
            for (Pattern p : ignore) if (p.matcher(line).find()) { drop = true; break; }
            if (drop) continue;
            for (Pattern p : mask) line = p.matcher(line).replaceAll("#");
            out.add(line);
        }
        return out;
    }

    /** Łączna cena ogłoszenia (za cały stack) z lore, -1 jeśli nie znaleziono. */
    public static double priceOf(ItemStack st) {
        List<String> lines = rawLore(st);
        for (String line : lines) {
            Matcher m = EXACT.matcher(line);
            if (m.find()) {
                double v = parseNumber(m.group(1), null);
                if (v >= 0) return v;
            }
        }
        Pattern fallback = pat(AutoRynek.config.priceRegex);
        if (fallback != null) {
            for (String line : lines) {
                Matcher m = fallback.matcher(line);
                if (m.find()) {
                    double v = parseNumber(m.group(1), m.groupCount() >= 2 ? m.group(2) : null);
                    if (v >= 0) return v;
                }
            }
        }
        return -1;
    }

    public static double parseNumber(String num, String suffix) {
        String s = num.replace("\u00a0", "").replace(" ", "").replace("_", "");
        s = s.replaceAll("[.,]+$", "");
        if (s.isEmpty()) return -1;
        double mult = 1;
        if (suffix != null) {
            if (suffix.equalsIgnoreCase("k")) mult = 1_000;
            else if (suffix.equalsIgnoreCase("m")) mult = 1_000_000;
        }
        if (s.matches("\\d{1,3}([.,]\\d{3})+")) s = s.replaceAll("[.,]", "");
        else s = s.replace(',', '.');
        try {
            return Double.parseDouble(s) * mult;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Parsuje to, co wpisał gracz: "5000", "1,5k", "2m". Puste = 0, błąd = -1. */
    public static double parseInput(String s) {
        if (s == null || s.isBlank()) return 0;
        Matcher m = Pattern.compile("^\\s*([0-9][0-9 .,_]*?)([kKmM]?)\\s*$").matcher(s);
        if (!m.matches()) return -1;
        return parseNumber(m.group(1), m.group(2));
    }

    public static String fmt(double v) {
        if (v <= 0) return "";
        if (v == Math.floor(v)) return String.valueOf((long) v);
        return String.valueOf(v);
    }
}
