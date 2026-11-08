package me.yinight;

import net.kyori.adventure.audience.MessageType;
import net.kyori.adventure.identity.Identity;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.Plugin;

import java.util.Set;
import java.util.UUID;

/** 把指令回传给调用方的同时，仍然写到原控制台。 */
public final class CapturingSender implements CommandSender {
    private static final int MAX_CHARS = 32000;

    private final CommandSender delegate;
    private final StringBuilder buffer = new StringBuilder();

    public CapturingSender(CommandSender delegate) {
        this.delegate = delegate;
    }

    public String output() {
        return buffer.toString().trim();
    }

    private void capture(String message) {
        if (message == null || message.isEmpty() || buffer.length() >= MAX_CHARS) {
            return;
        }
        String plain = ChatColor.stripColor(message);
        if (plain.isEmpty()) {
            return;
        }
        if (buffer.length() > 0 && buffer.charAt(buffer.length() - 1) != '\n') {
            buffer.append('\n');
        }
        int room = MAX_CHARS - buffer.length();
        if (plain.length() > room) {
            plain = plain.substring(0, room);
        }
        buffer.append(plain);
    }

    @Override
    public void sendMessage(String message) {
        capture(message);
        delegate.sendMessage(message);
    }

    @Override
    public void sendMessage(String... messages) {
        if (messages != null) {
            for (String message : messages) {
                capture(message);
            }
        }
        delegate.sendMessage(messages);
    }

    @Override
    public void sendMessage(UUID sender, String message) {
        capture(message);
        delegate.sendMessage(sender, message);
    }

    @Override
    public void sendMessage(UUID sender, String... messages) {
        if (messages != null) {
            for (String message : messages) {
                capture(message);
            }
        }
        delegate.sendMessage(sender, messages);
    }

    @Override
    public void sendMessage(Identity source, Component message, MessageType type) {
        if (message != null) {
            capture(PlainTextComponentSerializer.plainText().serialize(message));
        }
        delegate.sendMessage(source, message, type);
    }

    @Override
    public Server getServer() {
        return delegate.getServer();
    }

    @Override
    public String getName() {
        return delegate.getName();
    }

    @Override
    public Component name() {
        return delegate.name();
    }

    @Override
    public Spigot spigot() {
        return delegate.spigot();
    }

    @Override
    public boolean isPermissionSet(String name) {
        return delegate.isPermissionSet(name);
    }

    @Override
    public boolean isPermissionSet(Permission perm) {
        return delegate.isPermissionSet(perm);
    }

    @Override
    public boolean hasPermission(String name) {
        return delegate.hasPermission(name);
    }

    @Override
    public boolean hasPermission(Permission perm) {
        return delegate.hasPermission(perm);
    }

    @Override
    public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value) {
        return delegate.addAttachment(plugin, name, value);
    }

    @Override
    public PermissionAttachment addAttachment(Plugin plugin) {
        return delegate.addAttachment(plugin);
    }

    @Override
    public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value, int ticks) {
        return delegate.addAttachment(plugin, name, value, ticks);
    }

    @Override
    public PermissionAttachment addAttachment(Plugin plugin, int ticks) {
        return delegate.addAttachment(plugin, ticks);
    }

    @Override
    public void removeAttachment(PermissionAttachment attachment) {
        delegate.removeAttachment(attachment);
    }

    @Override
    public void recalculatePermissions() {
        delegate.recalculatePermissions();
    }

    @Override
    public Set<PermissionAttachmentInfo> getEffectivePermissions() {
        return delegate.getEffectivePermissions();
    }

    @Override
    public boolean isOp() {
        return delegate.isOp();
    }

    @Override
    public void setOp(boolean value) {
        delegate.setOp(value);
    }
}
