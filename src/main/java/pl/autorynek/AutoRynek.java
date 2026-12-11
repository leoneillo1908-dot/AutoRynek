package pl.autorynek;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import pl.autorynek.mixin.HandledScreenAccessor;

public class AutoRynek implements ClientModInitializer {
    public static Config config;
    private static KeyBinding openKey;

    @Override
    public void onInitializeClient() {
        config = Config.load();

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autorynek.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, "category.autorynek"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) Bot.openGuiRequested = true;
            Bot.tick(client);
        });

        // Ctrl+A na itemie = dodaj do listy, Ctrl+D w oknie = zrzut zawartości do pliku
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof HandledScreen<?>)) return;
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, key, scancode, mods) -> {
                boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
                if (s instanceof HandledScreen<?> hs0 && hs0.getScreenHandler().syncId != 0) {
                    // ręczne zamknięcie okna rynku = zatrzymanie kupowania
                    if (key == GLFW.GLFW_KEY_ESCAPE || client.options.inventoryKey.matchesKey(key, scancode)) {
                        Bot.manualStop(client);
                    }
                    // Ctrl+N / Ctrl+P / Ctrl+K na przycisku: zapamiętaj slot (następna / poprzednia strona / potwierdź)
                    if (ctrl && (key == GLFW.GLFW_KEY_N || key == GLFW.GLFW_KEY_P || key == GLFW.GLFW_KEY_K)) {
                        int which = key == GLFW.GLFW_KEY_N ? 1 : key == GLFW.GLFW_KEY_P ? 2 : 3;
                        Bot.setSlot(client, hs0, ((HandledScreenAccessor) s).getFocusedSlot(), which);
                        return false;
                    }
                }
                if (ctrl && key == GLFW.GLFW_KEY_A) {
                    Slot slot = ((HandledScreenAccessor) s).getFocusedSlot();
                    if (slot != null && slot.hasStack()) {
                        client.setScreen(new PriceScreen(s, slot.getStack().copy()));
                        return false;
                    }
                }
                if (ctrl && key == GLFW.GLFW_KEY_D && s instanceof HandledScreen<?> hs) {
                    Bot.dump(client, hs);
                    return false;
                }
                return true;
            });
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Bot.welcome = true);

        ClientSendMessageEvents.COMMAND.register(Bot::onCommand);

        // /autorynek -> menu, /autorynek start -> rusza kupowanie, /autorynek stop -> zatrzymuje
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("autorynek")
                        .executes(ctx -> {
                            Bot.openGuiRequested = true;
                            ctx.getSource().sendFeedback(Text.literal("§6[AutoRynek] §fOtwieram menu..."));
                            return 1;
                        })
                        .then(ClientCommandManager.literal("start").executes(ctx -> {
                            Bot.startRequested = true;
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("stop").executes(ctx -> {
                            Bot.stopRequested = true;
                            return 1;
                        }))));
    }
}
