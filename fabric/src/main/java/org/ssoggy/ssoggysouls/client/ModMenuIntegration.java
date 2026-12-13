package org.ssoggy.ssoggysouls.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.ssoggy.ssoggysouls.util.ConfigManager;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return SimpleConfigScreen::new;
    }

    public static class SimpleConfigScreen extends Screen {
        private final Screen parent;

        protected SimpleConfigScreen(Screen parent) {
            super(Component.literal("SSoggySouls Configuration"));
            this.parent = parent;
        }

        @Override
        protected void init() {
            ConfigManager.ModConfig cfg = ConfigManager.getConfig();
            int y = Math.max(10, this.height / 4 - 66);

            y = addToggle("HRM Enabled", cfg::isHrmEnabled, cfg::setHrmEnabled,
                    "Toggles Hardcore Revive Mode. When enabled, players drop heads and can be revived via rituals.", y);

            // Default Lives cycles 1-10
            this.addRenderableWidget(Button.builder(
                Component.literal("Default Lives: " + cfg.getDefaultLives()),
                button -> {
                    int nextLives = (cfg.getDefaultLives() % 10) + 1;
                    cfg.setDefaultLives(nextLives);
                    button.setMessage(Component.literal("Default Lives: " + cfg.getDefaultLives()));
                    ConfigManager.save();
                }
            ).bounds(this.width / 2 - 100, y, 200, 18)
            .tooltip(Tooltip.create(Component.literal("Sets the default number of lives a new player starts with (1-10).")))
            .build());
            y += 20;

            y = addToggle("Drop Heads", cfg::isDropHeads, cfg::setDropHeads,
                    "Dead players drop their head at the death location (used for revival rituals).", y);
            y = addToggle("Head Place As Block", cfg::isHeadPlaceAsBlock, cfg::setHeadPlaceAsBlock,
                    "Dropped heads are placed as skull blocks instead of item entities.", y);
            y = addToggle("Death Sound", cfg::isDeathSound, cfg::setDeathSound,
                    "Plays a dramatic sound on final death.", y);
            y = addToggle("Revive Sound", cfg::isReviveSound, cfg::setReviveSound,
                    "Plays a sound when a dead player is revived.", y);
            y = addToggle("Ghost Mode Particles", cfg::isGhostModeParticles, cfg::setGhostModeParticles,
                    "Shows particles around players in ghost (spectator) mode.", y);
            y = addToggle("Check For Updates", cfg::isCheckForUpdates, cfg::setCheckForUpdates,
                    "Checks for new SSoggySouls releases on startup and every 6 hours.", y);
            y = addToggle("Welcome Message", cfg::isWelcomeMessage, cfg::setWelcomeMessage,
                    "Greets first-time players with their starting lives and a /pstatus hint.", y);
            y = addToggle("Join Status Reminder", cfg::isJoinStatusMessage, cfg::setJoinStatusMessage,
                    "Reminds returning players of their lives/status on every join.", y);

            // Revive-reminder interval (Limbo + dead players on Main) cycles 0 (off) -> 5 -> 15 -> 30 -> 60 -> 0
            this.addRenderableWidget(Button.builder(
                Component.literal("Revive Reminder: " + reminderLabel(cfg.getLimboReminderIntervalSeconds())),
                button -> {
                    int[] steps = {0, 5, 15, 30, 60};
                    int cur = cfg.getLimboReminderIntervalSeconds();
                    int next = 0;
                    for (int i = 0; i < steps.length; i++) {
                        if (steps[i] == cur) { next = steps[(i + 1) % steps.length]; break; }
                    }
                    cfg.setLimboReminderIntervalSeconds(next);
                    button.setMessage(Component.literal("Revive Reminder: " + reminderLabel(next)));
                    ConfigManager.save();
                }
            ).bounds(this.width / 2 - 100, y, 200, 18)
            .tooltip(Tooltip.create(Component.literal("How often dead players (in Limbo and on Main) see the 'waiting for a revive' action-bar reminder, in seconds. OFF disables it.")))
            .build());
            y += 20;

            // Back button
            this.addRenderableWidget(Button.builder(Component.translatable("gui.back"), ignored -> this.minecraft.setScreenAndShow(this.parent))
                .bounds(this.width / 2 - 100, this.height - 30, 200, 20).build());
        }

        private static String reminderLabel(int seconds) {
            return seconds <= 0 ? "OFF" : seconds + "s";
        }

        private int addToggle(String label, Supplier<Boolean> getter, Consumer<Boolean> setter,
                              String tooltip, int y) {
            this.addRenderableWidget(Button.builder(
                Component.literal(label + ": " + (getter.get() ? "ON" : "OFF")),
                button -> {
                    setter.accept(!getter.get());
                    button.setMessage(Component.literal(label + ": " + (getter.get() ? "ON" : "OFF")));
                    ConfigManager.save();
                }
            ).bounds(this.width / 2 - 100, y, 200, 18)
            .tooltip(Tooltip.create(Component.literal(tooltip)))
            .build());
            return y + 20;
        }

        @Override
        public void onClose() {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }
}
