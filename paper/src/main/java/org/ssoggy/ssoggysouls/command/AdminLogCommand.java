package org.ssoggy.ssoggysouls.command;

import java.io.File;
import java.util.Deque;
import java.util.logging.Level;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.util.CommandUtil;
import org.ssoggy.ssoggysouls.util.MessageUtil;

public class AdminLogCommand implements CommandExecutor {

    private final SSoggySouls plugin;

    public AdminLogCommand(SSoggySouls plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("java:S3516") // onCommand always returns true by design (Bukkit CommandExecutor convention)
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!isAllowed(sender)) {
            sender.sendMessage(MessageUtil.get("adminlog-no-permission"));
            return true;
        }

        int linesToRead = parseLineCount(sender, label, args);
        if (linesToRead < 0) return true; // error already sent

        File logFile = new File(plugin.getDataFolder(), org.ssoggy.ssoggysouls.util.AdminLogger.LOG_FILE_NAME);
        if (!logFile.exists()) {
            sender.sendMessage(MessageUtil.get("adminlog-empty"));
            return true;
        }

        readAndDisplayLogAsync(sender, logFile, linesToRead);
        return true;
    }

    private boolean isAllowed(CommandSender sender) {
        if (plugin.isAdminLogAllowAll() || sender.isOp() || sender.hasPermission("ssoggysouls.adminlog")) {
            return true;
        }
        if (sender instanceof org.bukkit.entity.Player player) {
            String uuid = player.getUniqueId().toString();
            String nameLower = player.getName().toLowerCase();
            return plugin.getAdminLogTrustedViewers().contains(uuid)
                    || plugin.getAdminLogTrustedViewers().contains(nameLower);
        }
        // Console (and anything with real permissions) is allowed; command blocks and
        // other non-player senders only via the checks above.
        return sender.getName().equalsIgnoreCase("CONSOLE");
    }

    /**
     * Parses the optional line count argument. Returns -1 if invalid (error message already sent).
     */
    private int parseLineCount(CommandSender sender, String label, String[] args) {
        if (args.length == 0) return 15;
        try {
            int count = Integer.parseInt(args[0]);
            if (count <= 0 || count > 100) {
                CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("error-lines-range"), "/" + label + " ");
                return -1;
            }
            return count;
        } catch (NumberFormatException e) {
            CommandUtil.sendInteractiveUsage(sender, MessageUtil.getRaw("error-invalid-number", "input", args[0]), "/" + label + " ");
            return -1;
        }
    }

    private void readAndDisplayLogAsync(CommandSender sender, File logFile, int linesToRead) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            org.ssoggy.ssoggysouls.command.action.AdminLogAction.AdminLogResult result =
                org.ssoggy.ssoggysouls.command.action.AdminLogAction.execute(logFile, linesToRead);

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                switch (result.type) {
                    case FILE_NOT_FOUND -> sender.sendMessage(MessageUtil.get("adminlog-empty"));
                    case READ_ERROR -> {
                        plugin.getLogger().log(Level.SEVERE, "Failed to read admin log");
                        sender.sendMessage(MessageUtil.get("admin-log-read-error"));
                    }
                    case SUCCESS -> displayLogEntries(sender, result.lines);
                }
            });
        });
    }

    private void displayLogEntries(CommandSender sender, Deque<String> lastLines) {
        sender.sendMessage(MessageUtil.get("adminlog-header"));
        if (lastLines.isEmpty()) {
            sender.sendMessage(MessageUtil.get("adminlog-empty-log"));
        } else {
            for (String line : lastLines) {
                String rawFormatted = formatLogLine(line);
                if (sender instanceof org.bukkit.entity.Player player) {
                    net.kyori.adventure.text.Component interactiveLine = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(rawFormatted)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.copyToClipboard(line))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(MessageUtil.getRaw("adminlog-copy-hint"))));
                    player.sendMessage(interactiveLine);
                } else {
                    sender.sendMessage(MessageUtil.colorize(rawFormatted));
                }
            }
        }
        sender.sendMessage(MessageUtil.get("adminlog-footer"));
    }

    private static String formatLogLine(String line) {
        if (!line.contains("ADMIN ACTION - ")) {
            return "&7" + line;
        }
        String[] parts = line.split("ADMIN ACTION - ", 2);
        String timestamp = parts[0].replace("[", "&8[").replace("]", "&8]");
        String[] detailParts = parts[1].split(":", 2);
        if (detailParts.length == 2) {
            return timestamp + " &c" + detailParts[0].trim() + " &7- &e" + detailParts[1].trim();
        }
        return "&7" + line;
    }

}
