package dev.chifir4ik.overscreen.share;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.UUID;

/**
 * Сервер только пересылает кадры между игроками с Overscreen и следит, чтобы никто не спамил.
 * Сам картинку не трогает и не видит ничего, кроме того, что игроки и так показывают друг другу по кнопке.
 */
public final class OverscreenSharePlugin extends JavaPlugin implements Listener, PluginMessageListener {
    private ScreenRelay relay;

    @Override
    public void onEnable() {
        relay = new ScreenRelay();
        getServer().getMessenger().registerIncomingPluginChannel(this, ShareProto.CHANNEL, this);
        getServer().getMessenger().registerOutgoingPluginChannel(this, ShareProto.CHANNEL);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        getServer().getMessenger().unregisterIncomingPluginChannel(this);
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (ShareProto.CHANNEL.equals(channel)) relay.receive(new BukkitPeer(player), message);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        relay.quit(event.getPlayer().getUniqueId());
    }

    private final class BukkitPeer implements ScreenRelay.Peer {
        private final Player player;

        BukkitPeer(Player player) { this.player = player; }

        @Override public UUID id() { return player.getUniqueId(); }
        @Override public String name() { return player.getName(); }

        @Override
        public void send(byte[] data) {
            if (player.isOnline()) player.sendPluginMessage(OverscreenSharePlugin.this, ShareProto.CHANNEL, data);
        }
    }
}
