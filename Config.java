package pl.autorynek;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("autorynek.json");

    public boolean autoBuy = true;
    public boolean autoSell = true;
    public boolean sellAfterBuy = true;

    /** Opóźnienia w tickach (20 ticków = 1 s). */
    public int clickDelay = 2;
    public int openDelay = 4;
    /** Czekanie na okno potwierdzenia przed kliknięciem POTWIERDŹ (bez zmian, żeby zakup był bezpieczny). */
    public int confirmDelay = 10;
    /** Wersja ustawień; starsze pliki dostają szybsze opóźnienia przy pierwszym uruchomieniu. */
    public int version = 0;
    public int afterConfirmDelay = 15;
    public int sellDelay = 10;

    /** Opóźnienie (ticki) od wykrycia okazji do kliknięcia w nią: 10 = 0,5 s. */
    public int dealDelay = 2;
    /** Przerwa po kliknięciu strzałki zmieniającej stronę (odświeżanie). */
    public int refreshDelay = 4;
    /** Ile ticków bez okna rynku, zanim mod sam wpisze /ah open. */
    public int reopenDelay = 10;
    /** Do której strony (licząc od 1) odświeżanie ma chodzić tam i z powrotem. */
    public int maxPages = 3;
    /** Ile razy można kliknąć to samo ogłoszenie (zabezpieczenie przed pętlą, np. gdy brak pieniędzy). */
    public int maxAttempts = 2;
    /** Ile razy z rzędu mod może sam wpisać /ah open, gdy rynek się nie otwiera. 0 = bez limitu. */
    public int maxReopens = 0;

    /** true = ceny w modzie są za 1 sztukę (stack 2 szt. za 1M przy limicie 500k/szt. zostanie kupiony). */
    public boolean sellPerUnit = true;
    /** Przed kliknięciem POTWIERDŹ sprawdza, czy w oknie potwierdzenia jest dokładnie ten przedmiot i ta cena. */
    public boolean verifyConfirmItem = true;

    public String ahOpenCommand = "ah open";
    public String sellCommand = "ah sell";

    /** Ręczne wskazanie slotów (-1 = szukaj po nazwie). Numery slotów z Ctrl+D. */
    public int confirmSlot = -1;
    public int nextPageSlot = -1;
    public int prevPageSlot = -1;

    /** Awaryjny regex ceny; grupa 1 = liczba, grupa 2 = sufiks k/m. Główny odczyt bierze "($700,000)". */
    public String priceRegex = "(?i)cena\\D{0,12}?([0-9][0-9 .,_]*)(?:([km])(?!\\p{L}))?";

    /** Linie lore, które są pomijane przy porównywaniu przedmiotów (to, co dokłada rynek). */
    public List<String> loreIgnore = new ArrayList<>(List.of(
            "(?i)^[^\\p{L}\\p{N}]*sprzedaj\\p{L}*\\s*:.*",
            "(?i)^[^\\p{L}\\p{N}]*cena\\s*:.*",
            "(?i)^kliknij,? aby kupi.*"));
    /** Fragmenty zamieniane na "#" przed porównaniem (np. daty wygaśnięcia, które są różne dla każdego itemu). */
    public List<String> loreMask = new ArrayList<>(List.of(
            "\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}(?:,?\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)?"));

    public List<String> confirmWords = new ArrayList<>(List.of("potwierd", "confirm", "akceptuj", "zatwierd"));
    public List<String> confirmItems = new ArrayList<>(List.of("lime_stained_glass_pane", "green_stained_glass_pane",
            "emerald_block", "lime_concrete", "green_concrete", "lime_wool", "green_wool"));
    public List<String> nextPageWords = new ArrayList<>(List.of("następna", "nastepna", "next", "dalej"));
    public List<String> prevPageWords = new ArrayList<>(List.of("poprzed", "previous", "prev", "wstecz", "cofnij"));

    public List<Entry> entries = new ArrayList<>();

    public static class Entry {
        public String itemId = "";
        public String name = "";
        /** Lore zapisane z itemu (surowe, bez kolorów). */
        public List<String> lore = new ArrayList<>();
        /** Cena maksymalna ZA 1 SZTUKĘ przy kupnie. */
        public double buy = 0;
        /** Cena wystawienia ZA 1 SZTUKĘ. */
        public double sell = 0;
        /** Dodatkowe regexy linii lore do zignorowania dla tego wpisu (zaawansowane). */
        public List<String> ignore = new ArrayList<>();
    }

    /** Dopasowanie: ten sam przedmiot, ta sama nazwa i identyczne lore (po pominięciu linii rynku i masce dat). */
    public Entry find(ItemStack st) {
        if (st.isEmpty()) return null;
        String id = Registries.ITEM.getId(st.getItem()).toString();
        String name = st.getName().getString();
        List<String> raw = Util.rawLore(st);
        for (Entry e : entries) {
            if (!e.itemId.equals(id) || !e.name.equals(name)) continue;
            if (Util.baseLore(raw, e.ignore).equals(Util.baseLore(e.lore, e.ignore))) return e;
        }
        return null;
    }

    public static Config load() {
        try {
            if (Files.exists(PATH)) {
                Config c = GSON.fromJson(Files.readString(PATH), Config.class);
                if (c != null) {
                    if (c.version < 3) {
                        if (c.version < 2) {
                            c.clickDelay = 2; c.openDelay = 4; c.sellDelay = 10;
                            c.dealDelay = 2; c.refreshDelay = 4; c.reopenDelay = 10;
                        }
                        c.maxReopens = 0;
                        c.version = 3;
                        AutoRynek.config = c;
                        save();
                    }
                    return c;
                }
            }
        } catch (Exception ignored) {}
        Config c = new Config();
        c.version = 3;
        AutoRynek.config = c;
        save();
        return c;
    }

    public static void save() {
        try {
            Files.writeString(PATH, GSON.toJson(AutoRynek.config));
        } catch (IOException ignored) {}
    }
}
