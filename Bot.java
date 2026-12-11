package pl.autorynek;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Bot {
    private static final int NONE = 0, BUY = 1, SELL = 2;
    private static final List<String> PREV_WORDS = List.of("poprzed", "porzed", "prev", "wstecz", "back", "cofnij");

    /** Główny przełącznik. Po każdym starcie gry wyłączony; bez niego /ah open niczego nie kupuje. */
    public static boolean enabled = false;
    /** Ustawiane przez /autorynek; GUI otwiera się w następnym ticku (inaczej zamknąłby je czat). */
    public static boolean openGuiRequested = false;
    /** Ustawiane przez /autorynek start|stop; wykonywane w następnym ticku (po zamknięciu czatu). */
    public static boolean startRequested = false;
    public static boolean stopRequested = false;
    /** Komunikat powitalny po wejściu na serwer (dowód, że mod się załadował). */
    public static boolean welcome = false;

    private static int expectPage = -1, expectWait = 0;
    private static boolean warnedPrev = false;
    private static int cooldown = 0;
    private static int lastSync = -1;
    private static int expectConfirm = 0;
    private static int confirmFor = NONE;
    private static int listSync = -2;
    private static boolean selfCommand = false;

    // kupowanie (tryb ciągły)
    private static boolean buyRun = false;
    private static boolean buyPaused = false;
    private static boolean resumeAfterSell = false;
    private static boolean sellPending = false;
    private static int sellPendingDelay = 0;
    private static int pageIdx = 0, dir = 1, bought = 0, reopens = 0, noScreen = 0, runTicks = 0;
    private static String armedKey = null;
    private static final Map<String, Integer> attempts = new HashMap<>();
    private static String pendingName = "";
    private static double pendingTotal = 0;
    private static int pendingCount = 1;

    // sprzedawanie
    private static boolean sellRun = false;
    private static int sellRemaining = -1, sellStage = 0, sellBlocked = 0, sold = 0;
    private static int sellRetries = 0, sentSlot = -1, sameTries = 0;

    private static Config cfg() { return AutoRynek.config; }

    static void msg(MinecraftClient c, String s) {
        if (c != null && c.player != null) c.player.sendMessage(Text.literal("§6[AutoRynek] §f" + s), false);
    }

    // ---------- pomocnicze ----------

    private static boolean isContainer(Screen s) {
        return s instanceof HandledScreen<?> hs && hs.getScreenHandler().syncId != 0;
    }

    private static int containerSize(ScreenHandler h) {
        if (h instanceof GenericContainerScreenHandler g) return g.getRows() * 9;
        return Math.max(0, h.slots.size() - 36);
    }

    private static void sendCommand(ClientPlayerEntity p, String cmd) {
        selfCommand = true;
        try { p.networkHandler.sendChatCommand(cmd); } finally { selfCommand = false; }
    }

    private static void click(MinecraftClient c, ScreenHandler h, int slot) {
        c.interactionManager.clickSlot(h.syncId, slot, 0, SlotActionType.PICKUP, c.player);
    }

    /** Po otwarciu nowego okna czekamy chwilę, aż serwer wyśle jego zawartość. */
    private static boolean ready(ScreenHandler h) {
        return ready(h, cfg().openDelay);
    }

    private static boolean ready(ScreenHandler h, int delay) {
        if (h.syncId != lastSync) {
            lastSync = h.syncId;
            expectPage = -1;
            cooldown = delay;
            return false;
        }
        return true;
    }

    private static int findByName(ScreenHandler h, int size, List<String> words, List<String> exclude) {
        for (int i = 0; i < size; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            String n = st.getName().getString().toLowerCase();
            boolean bad = false;
            for (String x : exclude) if (n.contains(x)) { bad = true; break; }
            if (bad) continue;
            for (String w : words) if (n.contains(w.toLowerCase())) return i;
        }
        return -1;
    }

    private static int findByItem(ScreenHandler h, int size, List<String> ids) {
        for (int i = 0; i < size; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            if (ids.contains(Registries.ITEM.getId(st.getItem()).getPath())) return i;
        }
        return -1;
    }

    /** Slot przycisku: ręcznie ustawiony (jeśli nie jest pusty) albo znaleziony po nazwie. */
    private static int buttonSlot(ScreenHandler h, int size, int fixed, List<String> words, List<String> exclude) {
        if (fixed >= 0) return (fixed < size && !h.getSlot(fixed).getStack().isEmpty()) ? fixed : -1;
        return findByName(h, size, words, exclude);
    }

    private static boolean hasSellable(ClientPlayerEntity p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < 36; i++) {
            Config.Entry e = cfg().find(inv.getStack(i));
            if (e != null && e.sell > 0) return true;
        }
        return false;
    }

    // ---------- start / stop ----------

    public static void onCommand(String cmd) {
        if (selfCommand) return;
        String c = cfg().ahOpenCommand;
        if (cmd.equals(c) || cmd.startsWith(c + " ")) startBuyRun();
    }

    public static void startBuyRun() {
        if (!enabled || !cfg().autoBuy) return;
        buyRun = true;
        buyPaused = false;
        resumeAfterSell = false;
        sellPending = false;
        pageIdx = 0;
        dir = 1;
        bought = 0;
        reopens = 0;
        noScreen = 0;
        runTicks = 0;
        armedKey = null;
        lastSync = -1;
        expectConfirm = 0;
        confirmFor = NONE;
        cooldown = 0;
        attempts.clear();
    }

    /** /autorynek start: włącza mod, sam wpisuje /ah open i zaczyna szukać zapisanych przedmiotów. */
    public static void start(MinecraftClient c) {
        if (c.player == null) return;
        boolean any = false;
        for (Config.Entry e : cfg().entries) if (e.buy > 0) { any = true; break; }
        if (!any) {
            msg(c, "§cNie masz żadnych przedmiotów z ceną kupna. Najedź na item i wciśnij Ctrl+A.");
            return;
        }
        if (!cfg().autoBuy) {
            msg(c, "§cAuto-kupno jest wyłączone w menu (/autorynek).");
            return;
        }
        if (c.currentScreen != null) c.setScreen(null);
        enabled = true;
        startBuyRun();
        msg(c, "§aStart! Otwieram rynek i szukam zapisanych przedmiotów. Zatrzymanie: /autorynek stop albo ESC.");
        sendCommand(c.player, cfg().ahOpenCommand);
    }

    /** /autorynek stop: wyłącza mod i przerywa kupowanie/wystawianie. */
    public static void stop(MinecraftClient c) {
        enabled = false;
        sellRun = false;
        stopBuy(c, "Zatrzymano.");
        if (c.player != null && isContainer(c.currentScreen)) c.player.closeHandledScreen();
    }

    private static void stopBuy(MinecraftClient c, String why) {
        boolean was = buyRun;
        buyRun = false;
        buyPaused = false;
        resumeAfterSell = false;
        sellPending = false;
        expectConfirm = 0;
        confirmFor = NONE;
        armedKey = null;
        if (was) msg(c, why + " Zakupów: " + bought);
    }

    /** Gracz sam zamknął okno rynku (ESC / E) -> koniec pracy. */
    public static void manualStop(MinecraftClient c) {
        if (buyRun) stopBuy(c, "Zatrzymano (zamknięto okno). Wpisz /ah open, aby ruszyć ponownie.");
    }

    public static void startSellRun(int delay) {
        sellRun = true;
        sellRemaining = -1;
        sellStage = 0;
        sellBlocked = 0;
        sellRetries = 0;
        sentSlot = -1;
        sameTries = 0;
        sold = 0;
        cooldown = delay;
    }

    // ---------- główna pętla ----------

    public static void tick(MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.interactionManager == null) return;

        if (welcome) {
            welcome = false;
            msg(c, "Mod załadowany (wersja 1.7, strony 1-2). Menu: /autorynek albo klawisz ] (zmienisz go w Sterowanie > AutoRynek).");
        }
        if (openGuiRequested) {
            openGuiRequested = false;
            try {
                c.setScreen(new ConfigScreen(null));
            } catch (Throwable t) {
                msg(c, "§cBłąd przy otwieraniu menu: " + t);
                t.printStackTrace();
            }
            return;
        }
        if (stopRequested) {
            stopRequested = false;
            stop(c);
            return;
        }
        if (startRequested) {
            startRequested = false;
            start(c);
            return;
        }
        if (!enabled && buyRun) stopBuy(c, "Mod wyłączony.");
        if (cooldown > 0) { cooldown--; return; }

        if (expectConfirm > 0) {
            expectConfirm--;
            if (isContainer(c.currentScreen)) {
                ScreenHandler h = ((HandledScreen<?>) c.currentScreen).getScreenHandler();
                if (!ready(h, cfg().confirmDelay)) return;
                handleConfirm(c, h);
            }
            return;
        }
        if (buyRun && !buyPaused) tickBuy(c, p);
        else if (sellRun) tickSell(c, p);
    }

    // ---------- POTWIERDZENIE ----------

    private static void handleConfirm(MinecraftClient c, ScreenHandler h) {
        int size = containerSize(h);
        boolean isNew = h.syncId != listSync;
        int idx = -1;
        if (isNew && cfg().confirmSlot >= 0 && cfg().confirmSlot < size) idx = cfg().confirmSlot;
        if (idx < 0) idx = findByName(h, size, cfg().confirmWords, List.of());
        if (idx < 0 && isNew) idx = findByItem(h, size, cfg().confirmItems);
        if (idx < 0) return; // jeszcze nie ma przycisku, czekamy dalej

        if (confirmFor == BUY && cfg().verifyConfirmItem && !verifyPending(h, size)) {
            msg(c, "Anulowano zakup: w oknie potwierdzenia nie ma oczekiwanego przedmiotu/ceny "
                    + "(jeśli to błąd, zrób Ctrl+D i ustaw verifyConfirmItem=false).");
            c.player.closeHandledScreen();
            expectConfirm = 0;
            confirmFor = NONE;
            cooldown = cfg().clickDelay;
            return;
        }
        click(c, h, idx);
        expectConfirm = 0;
        cooldown = cfg().afterConfirmDelay;
        if (confirmFor == BUY) {
            bought++;
            sellPending = true;
            sellPendingDelay = 30;
        }
        confirmFor = NONE;
    }

    private static boolean verifyPending(ScreenHandler h, int size) {
        for (int i = 0; i < size; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty() || !st.getName().getString().equals(pendingName)) continue;
            if (st.getCount() != pendingCount) return false;
            double price = Util.priceOf(st);
            if (price >= 0 && Math.abs(price - pendingTotal) > 0.5) return false;
            return true;
        }
        return false;
    }

    // ---------- KUPOWANIE (ciągłe) ----------

    private static void tickBuy(MinecraftClient c, ClientPlayerEntity p) {
        runTicks++;
        if (runTicks % 2400 == 0) attempts.clear();

        // po zakupie: zrób przerwę na wystawienie kupionych przedmiotów
        if (sellPending && --sellPendingDelay <= 0) {
            sellPending = false;
            if (cfg().autoSell && cfg().sellAfterBuy && hasSellable(p)) {
                if (isContainer(c.currentScreen)) p.closeHandledScreen();
                buyPaused = true;
                resumeAfterSell = true;
                startSellRun(10);
                return;
            }
        }

        if (!isContainer(c.currentScreen)) {
            if (c.currentScreen != null) return; // gracz w czacie/ekwipunku, czekamy
            if (++noScreen > cfg().reopenDelay) {
                if (cfg().maxReopens > 0 && reopens >= cfg().maxReopens) {
                    stopBuy(c, "Nie udało się ponownie otworzyć rynku.");
                    return;
                }
                reopens++;
                noScreen = 0;
                lastSync = -1;
                pageIdx = 0;
                dir = 1;
                armedKey = null;
                sendCommand(p, cfg().ahOpenCommand);
            }
            return;
        }
        noScreen = 0;
        ScreenHandler h = ((HandledScreen<?>) c.currentScreen).getScreenHandler();
        if (!ready(h)) return;
        int size = containerSize(h);

        // okno potwierdzenia, na które nic nie czeka -> zamknij (po chwili rynek otworzy się ponownie)
        if (findByName(h, size, cfg().confirmWords, List.of()) >= 0) {
            p.closeHandledScreen();
            cooldown = cfg().clickDelay;
            return;
        }
        reopens = 0;

        for (int i = 0; i < size; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            Config.Entry e = cfg().find(st);
            if (e == null || e.buy <= 0) continue;
            double total = Util.priceOf(st);
            if (total < 0) continue;
            int count = Math.max(1, st.getCount());
            double unit = total / count;
            if (unit > e.buy + 0.0001) continue;

            String key = i + "|" + total + "|" + String.join("/", Util.rawLore(st));
            if (attempts.getOrDefault(key, 0) >= cfg().maxAttempts) continue;

            // pierwsze zobaczenie okazji: odczekaj dealDelay i sprawdź, czy nadal tam jest
            if (!key.equals(armedKey)) {
                armedKey = key;
                msg(c, "Okazja: " + st.getName().getString() + " x" + count + " za " + Util.fmt(total)
                        + " (" + Util.fmt(Math.round(unit)) + "/szt.)");
                cooldown = cfg().dealDelay;
                return;
            }
            armedKey = null;
            attempts.merge(key, 1, Integer::sum);

            pendingName = st.getName().getString();
            pendingTotal = total;
            pendingCount = count;
            confirmFor = BUY;
            listSync = h.syncId;
            click(c, h, i);
            expectConfirm = 30;
            cooldown = cfg().clickDelay;
            return;
        }
        armedKey = null;

        // brak okazji -> odśwież rynek strzałkami
        if (!refreshPage(c, h, size)) {
            p.closeHandledScreen(); // brak strzałek: odśwież ponownym otwarciem
            cooldown = cfg().refreshDelay;
        }
    }

    private static String norm(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** Czy w danym slocie stoi przycisk, którego nazwa zawiera jedno z podanych słów (bez polskich znaków). */
    private static boolean looksLikeButton(ScreenHandler h, int idx, List<String> words) {
        ItemStack st = h.getSlot(idx).getStack();
        if (st.isEmpty()) return false;
        String n = norm(st.getName().getString());
        for (String w : words) if (n.contains(norm(w))) return true;
        return false;
    }

    /**
     * Odświeżanie rynku między stroną 1 i 2. Numer aktualnej strony czytamy z liczb na strzałkach
     * (prawa = strona+1, lewa = strona-1), a po kliknięciu czekamy, aż strona faktycznie się zmieni.
     * Dzięki temu mod nigdy nie ucieka na strony 3, 4, ...
     */
    private static boolean refreshPage(MinecraftClient c, ScreenHandler h, int size) {
        // strzałki na tym rynku stoją w prawym dolnym rogu: lewa = slot 52, prawa = slot 53
        List<String> prevWords = new java.util.ArrayList<>(PREV_WORDS);
        prevWords.addAll(cfg().prevPageWords);
        int next = size > 53 && looksLikeButton(h, 53, cfg().nextPageWords) ? 53 : -1;
        int prev = size > 52 && looksLikeButton(h, 52, prevWords) ? 52 : -1;
        if (next < 0) next = buttonSlot(h, size, cfg().nextPageSlot, cfg().nextPageWords, PREV_WORDS);
        if (prev < 0) prev = buttonSlot(h, size, cfg().prevPageSlot, cfg().prevPageWords, List.of());
        if (prev < 0 && cfg().prevPageSlot < 0) prev = findByName(h, size, PREV_WORDS, List.of());
        // awaryjnie: lewa strzałka stoi tuż obok prawej (na 1. stronie to miejsce jest puste)
        if (prev < 0 && cfg().prevPageSlot < 0 && next > 0 && next % 9 > 0
                && !h.getSlot(next - 1).getStack().isEmpty()) prev = next - 1;

        int cur = -1;
        if (prev >= 0) {
            cur = Math.max(1, h.getSlot(prev).getStack().getCount()) + 1;
        } else if (next >= 0) {
            int n = h.getSlot(next).getStack().getCount();
            cur = n > 1 ? n - 1 : 1;
        }

        // poprzednie kliknięcie jeszcze się nie odbiło na ekranie -> czekamy
        if (expectPage > 0 && cur != expectPage && ++expectWait <= 30) {
            cooldown = 1;
            return true;
        }
        expectPage = -1;

        // jesteśmy na 2. lub dalszej stronie, ale nie widzimy lewej strzałki -> NIE idziemy dalej,
        // zamykamy okno (wtedy wpisze się /ah open i rynek wróci na 1. stronę)
        if (cur >= 2 && prev < 0) {
            if (!warnedPrev) {
                warnedPrev = true;
                msg(c, "§eNie widzę strzałki w lewo. Najedź na nią i wciśnij Ctrl+P (a prawą: Ctrl+N).");
            }
            return false;
        }

        int target;
        if (cur >= 2 && prev >= 0) {          // jesteśmy na 2. lub dalszej stronie -> wracamy
            target = prev;
            expectPage = cur - 1;
        } else if (next >= 0) {               // 1. strona -> idziemy na 2.
            target = next;
            expectPage = cur > 0 ? cur + 1 : -1;
        } else if (prev >= 0) {
            target = prev;
            expectPage = cur > 1 ? cur - 1 : -1;
        } else {
            return false;
        }
        click(c, h, target);
        expectWait = 0;
        cooldown = cfg().refreshDelay;
        return true;
    }

    // ---------- SPRZEDAWANIE ----------

    private static void endSell(MinecraftClient c) {
        sellRun = false;
        if (sold > 0) msg(c, "Wystawiono: " + sold);
        if (resumeAfterSell) {
            resumeAfterSell = false;
            buyPaused = false;
            if (buyRun && enabled && c.player != null) {
                reopens = 0;
                noScreen = 0;
                lastSync = -1;
                pageIdx = 0;
                dir = 1;
                sendCommand(c.player, cfg().ahOpenCommand);
            }
        }
    }

    private static void tickSell(MinecraftClient c, ClientPlayerEntity p) {
        if (c.currentScreen != null) {
            if (isContainer(c.currentScreen) && ++sellBlocked > 60) {
                p.closeHandledScreen();
                sellBlocked = 0;
            }
            return;
        }
        sellBlocked = 0;
        PlayerInventory inv = p.getInventory();

        if (sellRemaining < 0) {
            int n = 0;
            for (int i = 0; i < 36; i++) {
                Config.Entry e = cfg().find(inv.getStack(i));
                if (e != null && e.sell > 0) n++;
            }
            sellRemaining = n;
        }
        if (sellRemaining <= 0) { endSell(c); return; }

        if (sellStage == 0) {
            int idx = -1;
            for (int i = 0; i < 36; i++) {
                Config.Entry e = cfg().find(inv.getStack(i));
                if (e != null && e.sell > 0) { idx = i; break; }
            }
            if (idx < 0) { endSell(c); return; }

            // ten sam przedmiot nadal leży w slocie, z którego już próbowaliśmy wystawić -> coś nie działa
            if (idx == sentSlot) {
                if (++sameTries >= 3) {
                    msg(c, "Przerwano wystawianie: przedmiot nie schodzi z ekwipunku (sprawdź komendę/limit aukcji).");
                    endSell(c);
                    return;
                }
            } else {
                sameTries = 0;
            }

            if (idx < 9) {
                inv.selectedSlot = idx;
            } else {
                c.interactionManager.clickSlot(p.playerScreenHandler.syncId, idx, inv.selectedSlot,
                        SlotActionType.SWAP, p);
            }
            sellStage = 1;
            cooldown = 4;
        } else {
            ItemStack held = p.getMainHandStack();
            Config.Entry e = cfg().find(held);
            if (e == null || e.sell <= 0) {
                if (++sellRetries > 5) {
                    msg(c, "Przerwano wystawianie: nie udało się wziąć przedmiotu do ręki.");
                    endSell(c);
                    return;
                }
                sellStage = 0;
                cooldown = 4;
                return;
            }
            sellRetries = 0;
            int count = Math.max(1, held.getCount());
            long price = Math.round(e.sell * (cfg().sellPerUnit ? count : 1));
            sendCommand(p, cfg().sellCommand + " " + price);
            msg(c, "Wystawiam: " + e.name + " x" + count + " za " + price);
            sold++;
            sellRemaining--;
            sentSlot = inv.selectedSlot;
            sellStage = 0;
            confirmFor = SELL;
            listSync = -2;
            expectConfirm = 20;
            cooldown = cfg().sellDelay;
        }
    }

    // ---------- ZAPAMIĘTYWANIE SLOTÓW (Ctrl+N / Ctrl+P / Ctrl+K) ----------

    public static void setSlot(MinecraftClient c, HandledScreen<?> hs, Slot slot, int which) {
        ScreenHandler h = hs.getScreenHandler();
        int idx = slot == null ? -1 : h.slots.indexOf(slot);
        if (idx < 0 || idx >= containerSize(h)) {
            msg(c, "Najedź kursorem na przycisk w oknie rynku i dopiero wciśnij skrót.");
            return;
        }
        String what;
        if (which == 1) { cfg().nextPageSlot = idx; what = "następna strona"; }
        else if (which == 2) { cfg().prevPageSlot = idx; what = "poprzednia strona"; }
        else { cfg().confirmSlot = idx; what = "potwierdź"; }
        Config.save();
        msg(c, "Zapisano slot " + idx + " jako: " + what);
    }

    // ---------- DEBUG (Ctrl+D) ----------

    public static void dump(MinecraftClient c, HandledScreen<?> g) {
        ScreenHandler h = g.getScreenHandler();
        int size = containerSize(h);
        StringBuilder sb = new StringBuilder();
        sb.append("TITLE: ").append(g.getTitle().getString()).append("\n");
        sb.append("HANDLER: ").append(h.getClass().getSimpleName()).append(" | syncId=").append(h.syncId)
          .append(" | slots w oknie: ").append(size).append("\n");
        for (int i = 0; i < size; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            double price = Util.priceOf(st);
            sb.append(i).append(" | ").append(Registries.ITEM.getId(st.getItem()).getPath())
              .append(" | ").append(st.getName().getString())
              .append(" | x").append(st.getCount())
              .append(" | lore: ").append(String.join(" / ", Util.rawLore(st)))
              .append(" | cena=").append(price)
              .append(price >= 0 ? " | za szt.=" + (price / Math.max(1, st.getCount())) : "")
              .append(" | dopasowany=").append(cfg().find(st) != null)
              .append("\n");
        }
        try {
            Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("autorynek-dump.txt"), sb.toString());
            msg(c, "Zapisano zrzut okna do config/autorynek-dump.txt");
        } catch (IOException ex) {
            msg(c, "Nie udało się zapisać zrzutu");
        }
    }
}
