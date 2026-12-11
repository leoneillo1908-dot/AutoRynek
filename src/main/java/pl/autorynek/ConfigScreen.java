package pl.autorynek;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public class ConfigScreen extends Screen {
    private static final int PER_PAGE = 6;
    private final Screen parent;
    private int page = 0;

    public ConfigScreen(Screen parent) {
        super(Text.literal("AutoRynek"));
        this.parent = parent;
    }

    private static Text toggle(String name, boolean on) {
        return Text.literal(name + ": " + (on ? "TAK" : "NIE"));
    }

    private static Text masterLabel() {
        return Text.literal(Bot.enabled
                ? "§aMOD WŁĄCZONY§f (start: /autorynek start) - kliknij, aby wyłączyć"
                : "§cMOD WYŁĄCZONY§f - kliknij, aby włączyć");
    }

    @Override
    protected void init() {
        Config cfg = AutoRynek.config;
        int cx = width / 2;

        addDrawableChild(ButtonWidget.builder(masterLabel(), b -> {
            Bot.enabled = !Bot.enabled;
            b.setMessage(masterLabel());
        }).dimensions(cx - 155, 4, 310, 20).build());

        addDrawableChild(ButtonWidget.builder(toggle("Auto-kupno", cfg.autoBuy), b -> {
            cfg.autoBuy = !cfg.autoBuy;
            b.setMessage(toggle("Auto-kupno", cfg.autoBuy));
        }).dimensions(cx - 155, 28, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(toggle("Auto-sprzedaż", cfg.autoSell), b -> {
            cfg.autoSell = !cfg.autoSell;
            b.setMessage(toggle("Auto-sprzedaż", cfg.autoSell));
        }).dimensions(cx - 50, 28, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(toggle("Po zakupie", cfg.sellAfterBuy), b -> {
            cfg.sellAfterBuy = !cfg.sellAfterBuy;
            b.setMessage(toggle("Po zakupie", cfg.sellAfterBuy));
        }).dimensions(cx + 55, 28, 100, 20).build());

        int top = 66;
        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < cfg.entries.size(); i++) {
            Config.Entry e = cfg.entries.get(start + i);
            int y = top + i * 26;

            TextFieldWidget buy = new TextFieldWidget(textRenderer, cx, y, 55, 20, Text.literal("kupno"));
            buy.setText(Util.fmt(e.buy));
            buy.setChangedListener(s -> e.buy = Math.max(0, Util.parseInput(s)));
            addDrawableChild(buy);

            TextFieldWidget sell = new TextFieldWidget(textRenderer, cx + 60, y, 55, 20, Text.literal("sprzedaż"));
            sell.setText(Util.fmt(e.sell));
            sell.setChangedListener(s -> e.sell = Math.max(0, Util.parseInput(s)));
            addDrawableChild(sell);

            addDrawableChild(ButtonWidget.builder(Text.literal("X"), b -> {
                cfg.entries.remove(e);
                if (page > 0 && page * PER_PAGE >= cfg.entries.size()) page--;
                clearAndInit();
            }).dimensions(cx + 120, y, 20, 20).build());
        }

        int bottom = top + PER_PAGE * 26 + 4;
        addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> { page--; clearAndInit(); })
                .dimensions(cx - 155, bottom, 20, 20).build()).active = page > 0;
        addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> { page++; clearAndInit(); })
                .dimensions(cx - 130, bottom, 20, 20).build()).active = (page + 1) * PER_PAGE < cfg.entries.size();

        addDrawableChild(ButtonWidget.builder(Text.literal("Sprzedaj teraz"), b -> {
            Config.save();
            Bot.startSellRun(5);
            close();
        }).dimensions(cx - 100, bottom, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Zamknij"), b -> close())
                .dimensions(cx + 5, bottom, 100, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        Config cfg = AutoRynek.config;
        int cx = width / 2;
        ctx.drawTextWithShadow(textRenderer, "Kup/szt.", cx, 52, 0xFFAAAAAA);
        ctx.drawTextWithShadow(textRenderer, "Wyst./szt.", cx + 60, 52, 0xFFAAAAAA);

        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < cfg.entries.size(); i++) {
            Config.Entry e = cfg.entries.get(start + i);
            ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(e.name, 150),
                    cx - 155, 66 + i * 26 + 6, 0xFFFFFFFF);
        }
        if (cfg.entries.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer,
                    Text.literal("Pusto. Najedź na item w ekwipunku i wciśnij Ctrl+A."), cx, 100, 0xFFAAAAAA);
        }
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
