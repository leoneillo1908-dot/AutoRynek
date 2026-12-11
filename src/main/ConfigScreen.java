package pl.autorynek;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class ConfigScreen extends Screen {
    private static final int W = 330;
    private static final int ROW = 28;
    private final Screen parent;
    private int page = 0;
    private int perPage = 6;
    private int px, py, ph;

    public ConfigScreen(Screen parent) {
        super(Text.literal("AutoRynek"));
        this.parent = parent;
    }

    private static Text toggle(String name, boolean on) {
        return Text.literal((on ? "§a" : "§c") + name + ": " + (on ? "TAK" : "NIE"));
    }

    private static Text masterLabel() {
        return Text.literal(Bot.enabled ? "§c§lSTOP§r§f  (zatrzymaj kupowanie)" : "§a§lSTART§r§f  (otwórz rynek i kupuj)");
    }

    @Override
    protected void init() {
        Config cfg = AutoRynek.config;
        perPage = Math.max(2, Math.min(8, (height - 150) / ROW));
        ph = 84 + perPage * ROW + 34;
        px = width / 2 - W / 2;
        py = Math.max(4, (height - ph) / 2);
        int maxPage = Math.max(0, (cfg.entries.size() - 1) / perPage);
        if (page > maxPage) page = maxPage;

        addDrawableChild(ButtonWidget.builder(masterLabel(), b -> {
            Config.save();
            if (Bot.enabled) Bot.stopRequested = true;
            else Bot.startRequested = true;
            close();
        }).dimensions(px + 10, py + 22, W - 20, 20).build());

        addDrawableChild(ButtonWidget.builder(toggle("Auto-kupno", cfg.autoBuy), b -> {
            cfg.autoBuy = !cfg.autoBuy;
            b.setMessage(toggle("Auto-kupno", cfg.autoBuy));
        }).dimensions(px + 10, py + 46, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(toggle("Auto-sprzedaż", cfg.autoSell), b -> {
            cfg.autoSell = !cfg.autoSell;
            b.setMessage(toggle("Auto-sprzedaż", cfg.autoSell));
        }).dimensions(px + 115, py + 46, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(toggle("Po zakupie", cfg.sellAfterBuy), b -> {
            cfg.sellAfterBuy = !cfg.sellAfterBuy;
            b.setMessage(toggle("Po zakupie", cfg.sellAfterBuy));
        }).dimensions(px + 220, py + 46, 100, 20).build());

        int top = py + 84;
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < cfg.entries.size(); i++) {
            Config.Entry e = cfg.entries.get(start + i);
            int y = top + i * ROW + 4;

            TextFieldWidget buy = new TextFieldWidget(textRenderer, px + 175, y, 52, 20, Text.literal("kupno"));
            buy.setText(Util.fmt(e.buy));
            buy.setChangedListener(s -> { double v = Util.parseInput(s); if (v >= 0) e.buy = v; });
            addDrawableChild(buy);

            TextFieldWidget sell = new TextFieldWidget(textRenderer, px + 232, y, 52, 20, Text.literal("sprzedaż"));
            sell.setText(Util.fmt(e.sell));
            sell.setChangedListener(s -> { double v = Util.parseInput(s); if (v >= 0) e.sell = v; });
            addDrawableChild(sell);

            addDrawableChild(ButtonWidget.builder(Text.literal("§cX"), b -> {
                cfg.entries.remove(e);
                clearAndInit();
            }).dimensions(px + 292, y, 24, 20).build());
        }

        int bottom = top + perPage * ROW + 6;
        addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> { page--; clearAndInit(); })
                .dimensions(px + 10, bottom, 20, 20).build()).active = page > 0;
        addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> { page++; clearAndInit(); })
                .dimensions(px + 34, bottom, 20, 20).build()).active = (page + 1) * perPage < cfg.entries.size();

        addDrawableChild(ButtonWidget.builder(Text.literal("Sprzedaj teraz"), b -> {
            Config.save();
            Bot.startSellRun(5);
            close();
        }).dimensions(px + 150, bottom, 90, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Zamknij"), b -> close())
                .dimensions(px + 246, bottom, 74, 20).build());
    }

    @Override
    public void renderBackground(DrawContext ctx, int mx, int my, float delta) {
        super.renderBackground(ctx, mx, my, delta);
        Config cfg = AutoRynek.config;
        // ramka i tło okna
        ctx.fill(px - 1, py - 1, px + W + 1, py + ph + 1, 0xFFE0A030);
        ctx.fill(px, py, px + W, py + ph, 0xF0101018);
        // pasek tytułu
        ctx.fill(px, py, px + W, py + 18, 0xFF1E1E2A);
        // tło listy
        ctx.fill(px + 6, py + 82, px + W - 6, py + 84 + perPage * ROW, 0x40000000);
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < cfg.entries.size(); i++) {
            if (i % 2 == 0) ctx.fill(px + 6, py + 84 + i * ROW, px + W - 6, py + 84 + (i + 1) * ROW, 0x30FFFFFF);
        }
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        Config cfg = AutoRynek.config;
        int cx = width / 2;

        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("§6§lAutoRynek"), cx, py + 5, 0xFFFFFFFF);

        int top = py + 84;
        ctx.drawTextWithShadow(textRenderer, "Przedmiot", px + 30, py + 71, 0xFFAAAAAA);
        ctx.drawTextWithShadow(textRenderer, "Kup/szt.", px + 175, py + 71, 0xFFAAAAAA);
        ctx.drawTextWithShadow(textRenderer, "Wyst./szt.", px + 232, py + 71, 0xFFAAAAAA);

        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < cfg.entries.size(); i++) {
            Config.Entry e = cfg.entries.get(start + i);
            int y = top + i * ROW;
            Identifier id = Identifier.tryParse(e.itemId);
            if (id != null) ctx.drawItem(new ItemStack(Registries.ITEM.get(id)), px + 10, y + 6);
            ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(e.name, 135), px + 30, y + 10, 0xFFFFFFFF);
        }
        if (cfg.entries.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer,
                    Text.literal("Pusto. Najedź na przedmiot i wciśnij Ctrl+A."), cx, top + 20, 0xFFAAAAAA);
        }

        int bottom = top + perPage * ROW + 6;
        int pages = Math.max(1, (cfg.entries.size() + perPage - 1) / perPage);
        ctx.drawTextWithShadow(textRenderer, (page + 1) + "/" + pages, px + 60, bottom + 6, 0xFFAAAAAA);
    }

    @Override
    public void removed() {
        Config.save();
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }
}
