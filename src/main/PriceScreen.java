package pl.autorynek;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class PriceScreen extends Screen {
    private final Screen parent;
    private final ItemStack stack;
    private TextFieldWidget buyField;
    private TextFieldWidget sellField;

    public PriceScreen(Screen parent, ItemStack stack) {
        super(Text.literal("AutoRynek"));
        this.parent = parent;
        this.stack = stack;
    }

    @Override
    protected void init() {
        int cx = width / 2, cy = height / 2;
        Config.Entry existing = AutoRynek.config.find(stack);

        buyField = new TextFieldWidget(textRenderer, cx - 100, cy - 22, 200, 20, Text.literal("kupno"));
        sellField = new TextFieldWidget(textRenderer, cx - 100, cy + 16, 200, 20, Text.literal("sprzedaż"));
        if (existing != null) {
            buyField.setText(Util.fmt(existing.buy));
            sellField.setText(Util.fmt(existing.sell));
        }
        addDrawableChild(buyField);
        addDrawableChild(sellField);
        setInitialFocus(buyField);

        addDrawableChild(ButtonWidget.builder(Text.literal("Zapisz"), b -> save())
                .dimensions(cx - 100, cy + 46, 98, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Anuluj"), b -> close())
                .dimensions(cx + 2, cy + 46, 98, 20).build());
    }

    private void save() {
        double buy = Util.parseInput(buyField.getText());
        double sell = Util.parseInput(sellField.getText());
        if (buy < 0 || sell < 0) return; // błędny zapis liczby
        Config cfg = AutoRynek.config;
        Config.Entry e = cfg.find(stack);
        if (e == null) {
            e = new Config.Entry();
            e.itemId = Registries.ITEM.getId(stack.getItem()).toString();
            e.name = stack.getName().getString();
            e.lore = new java.util.ArrayList<>(Util.rawLore(stack));
            cfg.entries.add(e);
        }
        e.buy = buy;
        e.sell = sell;
        Config.save();
        Bot.msg(client, "Zapisano: " + e.name + " | kupno do " + Util.fmt(buy) + " | sprzedaż za " + Util.fmt(sell));
        close();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mx, int my, float delta) {
        super.renderBackground(ctx, mx, my, delta);
        int cx = width / 2, cy = height / 2;
        int x1 = cx - 112, y1 = cy - 94, x2 = cx + 112, y2 = cy + 76;
        ctx.fill(x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0xFFE0A030);
        ctx.fill(x1, y1, x2, y2, 0xF0101018);
        ctx.fill(x1, y1, x2, y1 + 18, 0xFF1E1E2A);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        int cx = width / 2, cy = height / 2;
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("Dodaj przedmiot do AutoRynku"), cx, cy - 84, 0xFFFFFFFF);
        ctx.drawItem(stack, cx - 100, cy - 66);
        ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(stack.getName().getString(), 170),
                cx - 78, cy - 62, 0xFFFFFFFF);
        ctx.drawTextWithShadow(textRenderer, "Kupuj, jeśli cena za 1 szt. ≤  (puste = nie kupuj)", cx - 100, cy - 34, 0xFFAAAAAA);
        ctx.drawTextWithShadow(textRenderer, "Wystaw za 1 szt.  (puste = nie wystawiaj)", cx - 100, cy + 4, 0xFFAAAAAA);
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }
}
